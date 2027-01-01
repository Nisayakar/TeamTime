import { screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import App from "./App";
import { mockJsonResponse, profile, renderWithProviders, routeFetch, requestsTo } from "./test/testUtils";

describe("App", () => {
    it("açılışta oturumu sunucuya bir kez sorar ve eski token anahtarını kullanmaz", async () => {
        const fetchMock = routeFetch([
            ["GET", "/profile", () => mockJsonResponse(profile())],
            ["GET", "/notifications/unread-count", () => mockJsonResponse({ unreadCount: 0 })]
        ]);
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<App />, { routerProps: { initialEntries: ["/not-found"] } });

        expect(await screen.findByRole("link", { name: "Dashboard'a Dön" })).toBeInTheDocument();
        await waitFor(() => expect(requestsTo(fetchMock, "GET", "/profile")).toHaveLength(1));
        expect(localStorage.getItem("token")).toBeNull();
    });
});
