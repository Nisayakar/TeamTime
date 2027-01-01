import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { testSimulateRemoteEvent } from "../sync";
import { useTheme } from "../hooks/useTheme";
import { ThemeProvider } from "./ThemeContext";

function Probe() {
    const { preference, resolvedTheme, setPreference } = useTheme();
    return (
        <>
            <p>{preference}/{resolvedTheme}</p>
            <button onClick={() => setPreference("dark")}>koyu</button>
        </>
    );
}

const renderProbe = () => render(<ThemeProvider><Probe /></ThemeProvider>);
const documentTheme = () => document.documentElement.getAttribute("data-theme");

function stubSystemTheme(dark: boolean) {
    const media = {
        matches: dark,
        listener: undefined as undefined | (() => void),
        addEventListener: vi.fn((_: string, listener: () => void) => { media.listener = listener; }),
        removeEventListener: vi.fn()
    };
    vi.stubGlobal("matchMedia", vi.fn(() => media));
    return media;
}

describe("ThemeProvider", () => {
    it.each([[null, "light/light"], ["mavi", "light/light"], ["dark", "dark/dark"]])(
        "starts from the stored value %s", (stored, shown) => {
            if (stored) localStorage.setItem("theme", stored);
            renderProbe();

            expect(screen.getByText(shown)).toBeInTheDocument();
        });

    it("remembers a chosen theme and applies it to the page", async () => {
        const user = userEvent.setup();
        renderProbe();

        await user.click(screen.getByRole("button", { name: "koyu" }));

        expect(localStorage.getItem("theme")).toBe("dark");
        expect(documentTheme()).toBe("dark");
    });

    it("follows the operating system while set to system", () => {
        const media = stubSystemTheme(true);
        localStorage.setItem("theme", "system");
        const view = renderProbe();
        expect(screen.getByText("system/dark")).toBeInTheDocument();

        media.matches = false;
        act(() => media.listener!());

        expect(screen.getByText("system/light")).toBeInTheDocument();
        expect(documentTheme()).toBe("light");
        view.unmount();
        expect(media.removeEventListener).toHaveBeenCalled();
    });

    it("takes over the theme chosen in another tab", () => {
        renderProbe();

        act(() => testSimulateRemoteEvent({ type: "THEME_CHANGED", payload: "dark" }));

        expect(screen.getByText("dark/dark")).toBeInTheDocument();
        expect(documentTheme()).toBe("dark");
    });
});
