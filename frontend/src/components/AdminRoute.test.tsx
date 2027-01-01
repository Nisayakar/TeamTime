import { screen, waitFor } from "@testing-library/react";
import { Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import AdminRoute from "./AdminRoute";
import { mockJsonResponse, renderWithRouter, signIn, signOut } from "../test/testUtils";

function renderAdminRoute() {
    renderWithRouter(
        <Routes>
            <Route element={<AdminRoute />}>
                <Route path="/admin" element={<h1>Yönetim Sayfası</h1>} />
            </Route>
            <Route path="/login" element={<h1>Giriş Sayfası</h1>} />
            <Route path="/forbidden" element={<h1>Erişim Yok</h1>} />
        </Routes>,
        { routerProps: { initialEntries: ["/admin"] } }
    );
}

function storeUser(systemRole: "USER" | "ADMIN") {
    localStorage.setItem("user", JSON.stringify({ id: 1, name: "Ayşe", surname: "Demir", email: "ayse@example.com", systemRole }));
}

describe("AdminRoute", () => {
    it("giriş yapmamış kullanıcıyı giriş sayfasına yönlendirir", () => {
        signOut();

        renderAdminRoute();

        expect(screen.getByRole("heading", { name: "Giriş Sayfası" })).toBeInTheDocument();
    });

    it("USER rolündeki kullanıcıyı Forbidden sayfasına yönlendirir", () => {
        signIn("USER");

        renderAdminRoute();

        expect(screen.getByRole("heading", { name: "Erişim Yok" })).toBeInTheDocument();
        expect(screen.queryByRole("heading", { name: "Yönetim Sayfası" })).not.toBeInTheDocument();
    });

    it("ADMIN rolündeki kullanıcıya yönetim sayfasını gösterir", () => {
        signIn("ADMIN");

        renderAdminRoute();

        expect(screen.getByRole("heading", { name: "Yönetim Sayfası" })).toBeInTheDocument();
    });

    it("rol bilgisi kayıtlı değilse karar vermeden önce /profile'dan alır", async () => {
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(mockJsonResponse({ id: 1, systemRole: "ADMIN" }));
        vi.stubGlobal("fetch", fetchMock);

        renderAdminRoute();

        expect(await screen.findByRole("heading", { name: "Yönetim Sayfası" })).toBeInTheDocument();
        expect(String(fetchMock.mock.calls[0][0])).toContain("/profile");
        expect(JSON.parse(localStorage.getItem("user") ?? "{}").systemRole).toBe("ADMIN");
    });

    it("localStorage'da ADMIN yazsa da sunucu USER diyorsa Forbidden sayfasına gider", async () => {
        storeUser("ADMIN");
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(mockJsonResponse({ id: 1, systemRole: "USER" })));

        renderAdminRoute();

        await waitFor(() => expect(screen.getByRole("heading", { name: "Erişim Yok" })).toBeInTheDocument());
    });

    it("rol bilgisi yoksa ve /profile USER dönerse Forbidden sayfasına gider", async () => {
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(mockJsonResponse({ id: 1, systemRole: "USER" })));

        renderAdminRoute();

        await waitFor(() => expect(screen.getByRole("heading", { name: "Erişim Yok" })).toBeInTheDocument());
    });

    it("sunucuya ulaşılamazsa kayıtlı role güvenip yönetim sayfasını açmaz", async () => {
        storeUser("ADMIN");
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockRejectedValue(new TypeError("ağ hatası")));

        renderAdminRoute();

        await waitFor(() => expect(screen.getByRole("heading", { name: "Erişim Yok" })).toBeInTheDocument());
    });
});
