import { screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import Navbar from "./Navbar";
import { mockJsonResponse, renderWithRouter } from "../test/testUtils";

function loginAs(systemRole: "USER" | "ADMIN") {
    localStorage.setItem("token", "jwt-token");
    localStorage.setItem("user", JSON.stringify({ id: 1, name: "Ayşe", surname: "Demir", email: "ayse@example.com", systemRole }));
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(mockJsonResponse({ unreadCount: 0 }));
    vi.stubGlobal("fetch", fetchMock);
    return fetchMock;
}

describe("Navbar Yönetim bağlantısı", () => {
    it("ADMIN kullanıcıya Yönetim bağlantısını /admin adresiyle gösterir", async () => {
        const fetchMock = loginAs("ADMIN");

        renderWithRouter(<Navbar />);
        await waitFor(() => expect(fetchMock).toHaveBeenCalled());

        const link = screen.getByRole("link", { name: /Yönetim/ });
        expect(link).toHaveAttribute("href", "/admin");
    });

    it("USER kullanıcıya Yönetim bağlantısını göstermez", async () => {
        const fetchMock = loginAs("USER");

        renderWithRouter(<Navbar />);
        await waitFor(() => expect(fetchMock).toHaveBeenCalled());

        expect(screen.queryByRole("link", { name: /Yönetim/ })).not.toBeInTheDocument();
        expect(screen.getByRole("link", { name: /Dashboard/ })).toBeInTheDocument();
    });

    it("giriş yapmamış ziyaretçiye Yönetim bağlantısını göstermez", () => {
        renderWithRouter(<Navbar />);

        expect(screen.queryByRole("link", { name: /Yönetim/ })).not.toBeInTheDocument();
    });
});
