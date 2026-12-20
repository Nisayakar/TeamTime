import { screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { renderWithRouter } from "../test/testUtils";
import Home from "./Home";

describe("Home page", () => {
    afterEach(() => {
        vi.unstubAllEnvs();
    });

    it("Formspree kimliği yokken ana sayfa çökmeden render edilir", () => {
        vi.stubEnv("VITE_FORMSPREE_FORM_ID", "");
        vi.stubEnv("VITE_CONTACT_EMAIL", "");

        renderWithRouter(<Home />);

        expect(screen.getByRole("heading", { name: "Birlikte planlayın, birlikte ilerleyin." })).toBeInTheDocument();
        expect(screen.getByText("İletişim formu şu anda kullanılamıyor.")).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: /Mesaj Gönder/ })).not.toBeInTheDocument();
    });

    it("Formspree kimliği yokken e-posta tanımlıysa mailto bağlantısı gösterilir", () => {
        vi.stubEnv("VITE_FORMSPREE_FORM_ID", "");
        vi.stubEnv("VITE_CONTACT_EMAIL", "iletisim@example.com");

        renderWithRouter(<Home />);

        const links = screen.getAllByRole("link", { name: "iletisim@example.com" });
        expect(links).toHaveLength(2);
        expect(links[0]).toHaveAttribute("href", "mailto:iletisim@example.com");
    });

    it("Formspree kimliği varken iletişim formu gösterilir", () => {
        vi.stubEnv("VITE_FORMSPREE_FORM_ID", "test-form");

        renderWithRouter(<Home />);

        expect(screen.getByRole("button", { name: /Mesaj Gönder/ })).toBeInTheDocument();
    });
});
