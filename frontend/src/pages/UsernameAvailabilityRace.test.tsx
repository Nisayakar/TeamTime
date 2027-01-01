import { act, fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { mockJsonResponse, profile, renderWithProviders, routeFetch } from "../test/testUtils";
import Profile from "./Profile";
import Register from "./Register";

const FREE = "Bu kullanıcı adı kullanılabilir.";
const TAKEN = "Bu kullanıcı adı zaten kullanılıyor.";
const CHECKING = "Kontrol ediliyor...";

type Pending = { name: string; signal?: AbortSignal | null; answer: (available: boolean) => Promise<void> };

/**
 * Uygunluk yanıtlarını testin istediği sırada döndürür.
 * honorAbort kapalıyken iptal edilen istek yine de yanıtlanır (iptale yetişemeyen geç yanıt);
 * açıkken gerçek fetch gibi AbortError ile reddedilir.
 */
function stubAvailability({ honorAbort }: { honorAbort: boolean }) {
    const pending: Pending[] = [];
    vi.stubGlobal("fetch", routeFetch([
        ["GET", "/profile", () => mockJsonResponse(profile())],
        ["GET", "/users/username-availability", (init, url) => new Promise<Response>((resolve, reject) => {
            const signal = init?.signal;
            if (honorAbort) {
                signal?.addEventListener("abort", () => reject(new DOMException("aborted", "AbortError")));
            }
            pending.push({
                name: url!.searchParams.get("username")!,
                signal,
                answer: async available => {
                    await act(async () => {
                        resolve(mockJsonResponse({ available }));
                        // Yanıtın gövdesi okunup ekrana yansısın
                        await new Promise(done => setTimeout(done, 20));
                    });
                }
            });
        })]
    ]));
    return pending;
}

const pages = [
    { page: "Register", element: <Register />, ready: () => screen.findByLabelText("Kullanıcı Adı") },
    {
        page: "Profile",
        element: <Profile />,
        ready: async () => {
            await screen.findByDisplayValue("Ayşe");
            return screen.getByLabelText("Kullanıcı Adı");
        }
    }
];

describe.each(pages)("$page username availability race", ({ element, ready }) => {
    async function typeTwoNames(honorAbort: boolean) {
        const pending = stubAvailability({ honorAbort });
        renderWithProviders(element);
        const input = await ready();

        fireEvent.change(input, { target: { value: "eski_ad" } });
        await vi.waitFor(() => expect(pending).toHaveLength(1), { timeout: 3000 });
        fireEvent.change(input, { target: { value: "yeni_ad" } });
        await vi.waitFor(() => expect(pending).toHaveLength(2), { timeout: 3000 });

        const [older, newer] = pending;
        expect([older.name, newer.name]).toEqual(["eski_ad", "yeni_ad"]);
        return { input, older, newer };
    }

    it("cancels the previous request when the name changes", async () => {
        const { older, newer } = await typeTwoNames(false);

        expect(older.signal?.aborted).toBe(true);
        expect(newer.signal?.aborted).toBe(false);
    });

    it("keeps the new name's result when the old answer arrives afterwards", async () => {
        const { older, newer } = await typeTwoNames(false);

        await newer.answer(true);
        await older.answer(false);

        expect(screen.getByText(FREE)).toBeInTheDocument();
        expect(screen.queryByText(TAKEN)).not.toBeInTheDocument();
    });

    it("keeps checking when the old answer arrives before the new one", async () => {
        const { older, newer } = await typeTwoNames(false);

        await older.answer(false);

        expect(screen.getByText(CHECKING)).toBeInTheDocument();
        expect(screen.queryByText(TAKEN)).not.toBeInTheDocument();
        await newer.answer(true);
        expect(screen.getByText(FREE)).toBeInTheDocument();
    });

    it("shows no error for the cancelled request", async () => {
        const { newer } = await typeTwoNames(true);

        expect(screen.getByText(CHECKING)).toBeInTheDocument();
        expect(screen.queryByRole("alert")).not.toBeInTheDocument();
        await newer.answer(true);
        expect(screen.getByText(FREE)).toBeInTheDocument();
        expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    });

    it("drops the result once the name is too short to be checked", async () => {
        const { input, newer } = await typeTwoNames(false);

        fireEvent.change(input, { target: { value: "ye" } });
        await newer.answer(false);

        expect(newer.signal?.aborted).toBe(true);
        expect(screen.queryByText(TAKEN)).not.toBeInTheDocument();
        expect(screen.queryByText(CHECKING)).not.toBeInTheDocument();
    });
});
