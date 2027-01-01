import { act, fireEvent, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { renderWithRouter } from "../test/testUtils";
import Home from "./Home";

const total = "07";
const progress = (current: number) => screen.getByText(`0${current} / ${total}`);
const deck = () => screen.getByLabelText(/Özellik kartları/);
const card = (title: string) => screen.getByRole("heading", { name: title }).closest("article")!;

/** jsdom'da matchMedia yoktur; verilen sorgular eşleşmiş sayılır. */
function stubMedia(...matching: string[]) {
    vi.stubGlobal("matchMedia", vi.fn((query: string) => ({
        matches: matching.some(part => query.includes(part)),
        addEventListener: vi.fn(),
        removeEventListener: vi.fn()
    })));
}

const wait = (ms: number) => act(() => {
    vi.advanceTimersByTime(ms);
});

describe("Home navigation menu", () => {
    it("opens and closes the menu", async () => {
        const user = userEvent.setup();
        renderWithRouter(<Home />);
        const button = screen.getByRole("button", { name: "Menü" });

        await user.click(button);
        expect(button).toHaveAttribute("aria-expanded", "true");
        await user.click(button);
        expect(button).toHaveAttribute("aria-expanded", "false");
    });
});

describe("Home feature deck", () => {
    it("moves with the arrow keys and stops at both ends", () => {
        renderWithRouter(<Home />);

        fireEvent.keyDown(deck(), { key: "ArrowLeft" });
        expect(progress(1)).toBeInTheDocument();

        fireEvent.keyDown(deck(), { key: "ArrowRight" });
        expect(progress(2)).toBeInTheDocument();
        expect(card("Proje Takibi")).toHaveAttribute("data-deck-position", "0");
        expect(screen.getByText(/Yan kartların üzerine/)).toHaveClass("is-hidden");

        for (let i = 0; i < 10; i++) {
            fireEvent.keyDown(deck(), { key: "ArrowRight" });
        }
        expect(progress(7)).toBeInTheDocument();
        expect(card("Görev Yönetimi")).toHaveAttribute("data-deck-position", "hidden-left");

        fireEvent.keyDown(deck(), { key: "ArrowLeft" });
        expect(progress(6)).toBeInTheDocument();
    });

    it("moves one step when a neighbouring card is hovered", () => {
        vi.useFakeTimers();
        stubMedia();
        renderWithRouter(<Home />);
        expect(card("Ekip Koordinasyonu")).toHaveAttribute("data-deck-position", "2");

        fireEvent.pointerEnter(card("Proje Takibi"));
        wait(120);
        expect(progress(2)).toBeInTheDocument();

        // İmleç ayrılmadan ikinci kez kaymaz
        fireEvent.pointerEnter(card("Ekip Koordinasyonu"));
        wait(200);
        expect(progress(2)).toBeInTheDocument();

        fireEvent.pointerLeave(card("Ekip Koordinasyonu"));
        fireEvent.pointerEnter(card("Görev Yönetimi"));
        wait(120);
        expect(progress(1)).toBeInTheDocument();
    });

    it("cancels a pending hover move when the pointer moves on", () => {
        vi.useFakeTimers();
        stubMedia();
        renderWithRouter(<Home />);

        fireEvent.pointerEnter(card("Proje Takibi"));
        fireEvent.pointerEnter(card("Ekip Koordinasyonu"));
        wait(200);

        expect(progress(1)).toBeInTheDocument();
    });

    it.each(["reduced-motion", "coarse"])("ignores hover for %s users", preference => {
        vi.useFakeTimers();
        stubMedia(preference);
        renderWithRouter(<Home />);

        fireEvent.pointerEnter(card("Proje Takibi"));
        wait(200);

        expect(progress(1)).toBeInTheDocument();
    });

    it("follows swipes on touch screens", () => {
        stubMedia("coarse");
        renderWithRouter(<Home />);
        const swipe = (from: number, to: number) => {
            fireEvent.pointerDown(deck(), { clientX: from });
            fireEvent.pointerUp(deck(), { clientX: to });
        };

        swipe(200, 100);
        expect(progress(2)).toBeInTheDocument();
        swipe(200, 180);
        expect(progress(2)).toBeInTheDocument();
        swipe(100, 200);
        expect(progress(1)).toBeInTheDocument();

        fireEvent.pointerDown(deck(), { clientX: 200 });
        fireEvent.pointerCancel(deck());
        fireEvent.pointerUp(deck(), { clientX: 100 });
        expect(progress(1)).toBeInTheDocument();
    });

    it("does not treat a mouse drag as a swipe", () => {
        stubMedia();
        renderWithRouter(<Home />);

        fireEvent.pointerDown(deck(), { clientX: 200 });
        fireEvent.pointerUp(deck(), { clientX: 100 });

        expect(progress(1)).toBeInTheDocument();
    });
});
