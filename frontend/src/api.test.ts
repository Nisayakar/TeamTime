import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
    apiFetch,
    clearAuth,
    getSession,
    logout,
    refreshSession,
    removeLegacyToken,
    resetUnauthorizedRedirectHandlerForTests,
    saveAuth,
    setSessionForTests,
    setUnauthorizedRedirectHandlerForTests
} from "./api";
import { mockJsonResponse, profile, signIn } from "./test/testUtils";
import { testSimulateRemoteEvent } from "./sync";

function stubFetch(...responses: Response[]) {
    const fetchMock = vi.fn<typeof fetch>();
    responses.forEach(response => fetchMock.mockResolvedValueOnce(response));
    vi.stubGlobal("fetch", fetchMock);
    return fetchMock;
}

function sentHeaders(fetchMock: ReturnType<typeof stubFetch>) {
    return fetchMock.mock.calls[0][1]?.headers as Headers;
}

function clearCsrfCookie() {
    document.cookie = "XSRF-TOKEN=; path=/; max-age=0";
}

describe("apiFetch", () => {
    afterEach(() => {
        clearCsrfCookie();
        resetUnauthorizedRedirectHandlerForTests();
    });

    it("sends cookies with every request and never an Authorization header", async () => {
        localStorage.setItem("token", "eski-token");
        const fetchMock = stubFetch(mockJsonResponse({ ok: true }));

        await apiFetch("/dashboard");

        expect(fetchMock.mock.calls[0][1]?.credentials).toBe("include");
        expect(sentHeaders(fetchMock).has("Authorization")).toBe(false);
    });

    it.each(["POST", "PUT", "DELETE", "PATCH"])("adds the CSRF header from the cookie to %s", async method => {
        document.cookie = "XSRF-TOKEN=csrf%3D1; path=/";
        const fetchMock = stubFetch(mockJsonResponse({ ok: true }));

        await apiFetch("/teams", { method });

        expect(sentHeaders(fetchMock).get("X-XSRF-TOKEN")).toBe("csrf=1");
        expect(fetchMock.mock.calls[0][1]?.credentials).toBe("include");
    });

    it("does not add the CSRF header to reads or when there is no cookie", async () => {
        document.cookie = "XSRF-TOKEN=csrf; path=/";
        const read = stubFetch(mockJsonResponse({}));
        await apiFetch("/teams");
        expect(sentHeaders(read).has("X-XSRF-TOKEN")).toBe(false);

        clearCsrfCookie();
        const write = stubFetch(mockJsonResponse({}));
        await apiFetch("/teams", { method: "POST" });
        expect(sentHeaders(write).has("X-XSRF-TOKEN")).toBe(false);
    });

    it("sets the JSON content type only for non-form bodies", async () => {
        const json = stubFetch(mockJsonResponse({}));
        await apiFetch("/teams", { method: "POST", body: "{}" });
        expect(sentHeaders(json).get("Content-Type")).toBe("application/json");

        const form = stubFetch(mockJsonResponse({}));
        await apiFetch("/profile/avatar", { method: "POST", body: new FormData() });
        expect(sentHeaders(form).has("Content-Type")).toBe(false);
    });

    it("clears auth and redirects on private 401 responses", async () => {
        signIn();
        localStorage.setItem("user", JSON.stringify({ id: 1 }));
        const redirect = vi.fn();
        setUnauthorizedRedirectHandlerForTests(redirect);
        stubFetch(mockJsonResponse({ message: "Unauthorized" }, { status: 401 }));

        await apiFetch("/dashboard");

        expect(getSession().status).toBe("anonymous");
        expect(localStorage.getItem("user")).toBeNull();
        expect(redirect).toHaveBeenCalledTimes(1);
    });

    it("does not redirect for public auth request 401 responses", async () => {
        const redirect = vi.fn();
        setUnauthorizedRedirectHandlerForTests(redirect);
        stubFetch(mockJsonResponse({ message: "Invalid login" }, { status: 401 }));

        await apiFetch("/login", { method: "POST" });

        expect(redirect).not.toHaveBeenCalled();
    });
});

describe("session", () => {
    it("keeps no token in localStorage after login", () => {
        saveAuth({ id: 1, name: "Ali", surname: "Veli", email: "ali@example.com", ...{ token: "gizli" } });

        expect(localStorage.getItem("token")).toBeNull();
        expect(localStorage.getItem("user")).not.toContain("gizli");
        expect(getSession()).toEqual({ status: "authenticated", systemRole: "USER" });
    });

    it("removes the token keys left by an older version", () => {
        localStorage.setItem("token", "eski");
        localStorage.setItem("user", JSON.stringify({ id: 1, token: "eski" }));

        removeLegacyToken();

        expect(localStorage.getItem("token")).toBeNull();
        expect(JSON.parse(localStorage.getItem("user") ?? "")).toEqual({ id: 1 });
    });

    it("drops unreadable stored user data", () => {
        localStorage.setItem("user", "{bozuk");

        removeLegacyToken();

        expect(localStorage.getItem("user")).toBeNull();
    });

    it("cleans up the old token as soon as the app loads", async () => {
        localStorage.setItem("token", "eski");
        vi.resetModules();

        await import("./api");

        expect(localStorage.getItem("token")).toBeNull();
    });

    it("learns the session and role from /profile", async () => {
        stubFetch(mockJsonResponse({ ...profile(), systemRole: "ADMIN" }));

        await refreshSession();

        expect(getSession()).toEqual({ status: "authenticated", systemRole: "ADMIN" });
        expect(JSON.parse(localStorage.getItem("user") ?? "{}").name).toBe("Ayşe");
    });

    it("stays signed out when a slower /profile answer arrives after logout", async () => {
        let answer: (response: Response) => void = () => {};
        vi.stubGlobal("fetch", vi.fn<typeof fetch>(() => new Promise(resolve => { answer = resolve; })));
        const check = refreshSession();

        clearAuth();
        answer(mockJsonResponse(profile()));
        await check;

        expect(getSession().status).toBe("anonymous");
        expect(localStorage.getItem("user")).toBeNull();
    });

    it("is anonymous when the server cannot be reached and nothing is known about the user", async () => {
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockRejectedValue(new TypeError("ağ hatası")));

        await refreshSession();

        expect(getSession().status).toBe("anonymous");
    });

    it("asks the server to clear the cookie on logout", async () => {
        signIn();
        const fetchMock = stubFetch(new Response(null, { status: 204 }));

        await expect(logout()).resolves.toBe(true);

        expect(String(fetchMock.mock.calls[0][0])).toMatch(/\/logout$/);
        expect(fetchMock.mock.calls[0][1]?.method).toBe("POST");
        expect(getSession().status).toBe("anonymous");
    });
});

describe("multi-tab sync via broadcast event", () => {
    let originalLocation: Location;

    beforeEach(() => {
        originalLocation = window.location;
        // Mock window.location
        const mockLocation = { ...originalLocation, assign: vi.fn(), pathname: "" } as unknown as Location;
        Object.defineProperty(window, "location", {
            configurable: true,
            value: mockLocation,
        });
    });

    afterEach(() => {
        resetUnauthorizedRedirectHandlerForTests();
        Object.defineProperty(window, "location", {
            configurable: true,
            value: originalLocation,
        });
        vi.restoreAllMocks();
    });

    it("redirects to login when another tab logged out and this one is on a private route", async () => {
        window.location.pathname = "/dashboard";
        signIn();
        const redirect = vi.fn();
        setUnauthorizedRedirectHandlerForTests(redirect);
        stubFetch(mockJsonResponse({}, { status: 401 }));
        const dispatchEventSpy = vi.spyOn(window, "dispatchEvent");

        testSimulateRemoteEvent({ type: "AUTH_CHANGED" });

        await vi.waitFor(() => expect(redirect).toHaveBeenCalledTimes(1));
        expect(getSession().status).toBe("anonymous");
        expect(dispatchEventSpy.mock.calls.some(call => call[0].type === "user-updated")).toBe(true);
    });

    it("redirects to dashboard when another tab logged in and this one is on a public auth route", async () => {
        window.location.pathname = "/login";
        setSessionForTests({ status: "anonymous" });
        stubFetch(mockJsonResponse(profile()));

        testSimulateRemoteEvent({ type: "AUTH_CHANGED" });

        await vi.waitFor(() => expect(window.location.assign).toHaveBeenCalledWith("/dashboard"));
    });

    it("does not redirect when signed out on a public auth route", async () => {
        window.location.pathname = "/login";
        signIn();
        const redirect = vi.fn();
        setUnauthorizedRedirectHandlerForTests(redirect);
        stubFetch(mockJsonResponse({}, { status: 401 }));

        testSimulateRemoteEvent({ type: "AUTH_CHANGED" });

        await vi.waitFor(() => expect(getSession().status).toBe("anonymous"));
        expect(redirect).not.toHaveBeenCalled();
        expect(window.location.assign).not.toHaveBeenCalled();
    });

    it("only refreshes the shown user data for user updates", () => {
        const fetchMock = stubFetch();
        const dispatchEventSpy = vi.spyOn(window, "dispatchEvent");

        testSimulateRemoteEvent({ type: "USER_UPDATED" });

        expect(dispatchEventSpy.mock.calls.some(call => call[0].type === "user-updated")).toBe(true);
        expect(fetchMock).not.toHaveBeenCalled();
    });
});
