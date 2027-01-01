import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import Login from "./Login";
import { isAuthenticated, saveAuth } from "../api";
import { mockJsonResponse, renderWithProviders } from "../test/testUtils";

describe("Login engelli hesap", () => {
    it("engelli kullanıcı giriş yapınca backend'in engel mesajını gösterir ve oturum açmaz", async () => {
        const user = userEvent.setup();
        const message = "Hesabınız engellenmiştir. Lütfen sistem yöneticisiyle iletişime geçin.";
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(
            mockJsonResponse({ status: 403, error: "Forbidden", message }, { status: 403 })
        ));

        renderWithProviders(<Login />);
        await user.type(screen.getByPlaceholderText("E-posta Adresi"), "ayse@example.com");
        await user.type(screen.getByPlaceholderText("Şifre"), "secret123");
        await user.click(screen.getByRole("button", { name: "Giriş Yap" }));

        expect(await screen.findByRole("alert")).toHaveTextContent(message);
        expect(localStorage.getItem("user")).toBeNull();
        expect(isAuthenticated()).toBe(false);
    });

    it("girişte gelen sistem rolü kayıtlı kullanıcı bilgisine yazılır", () => {
        saveAuth({ id: 1, name: "Ali", surname: "Yılmaz", email: "ali@example.com", systemRole: "ADMIN" });

        expect(JSON.parse(localStorage.getItem("user") ?? "{}").systemRole).toBe("ADMIN");
    });
});
