import { render, type RenderOptions } from "@testing-library/react";
import type { ReactElement } from "react";
import { vi } from "vitest";
import { setSessionForTests } from "../api";
import { MemoryRouter, type MemoryRouterProps } from "react-router-dom";
import { ToastProvider } from "../components/ToastProvider";
import { ThemeProvider } from "../context/ThemeContext";

type RenderWithRouterOptions = RenderOptions & {
    routerProps?: MemoryRouterProps;
};

export function profile(
    name = "Ayşe",
    surname = "Demir",
    email = "ayse@example.com",
    username = "aysedemir",
    profileImageUrl?: string
) {
    return {
        id: 1,
        name,
        surname,
        email,
        username,
        profileImageUrl,
        role: "USER"
    };
}

/** Sunucunun oturumu doğruladığı durum (token HttpOnly çerezdedir, testte tutulacak bir şey yoktur). */
export function signIn(systemRole: "USER" | "ADMIN" = "USER") {
    setSessionForTests({ status: "authenticated", systemRole });
}

export function signOut() {
    setSessionForTests({ status: "anonymous" });
}

export function renderWithRouter(ui: ReactElement, options: RenderWithRouterOptions = {}) {
    const { routerProps, ...renderOptions } = options;

    return render(
        <MemoryRouter {...routerProps}>
            <ThemeProvider>
                {ui}
            </ThemeProvider>
        </MemoryRouter>,
        renderOptions
    );
}

export function renderWithProviders(ui: ReactElement, options: RenderWithRouterOptions = {}) {
    const { routerProps, ...renderOptions } = options;

    return render(
        <MemoryRouter {...routerProps}>
            <ThemeProvider>
                <ToastProvider>
                    {ui}
                </ToastProvider>
            </ThemeProvider>
        </MemoryRouter>,
        renderOptions
    );
}

export function mockJsonResponse(data: unknown, init: ResponseInit = {}) {
    return new Response(JSON.stringify(data), {
        status: init.status ?? 200,
        headers: {
            "Content-Type": "application/json",
            ...init.headers
        }
    });
}

export function mockTextResponse(text: string, init: ResponseInit = {}) {
    return new Response(text, {
        status: init.status ?? 200,
        headers: {
            "Content-Type": "text/plain",
            ...init.headers
        }
    });
}

export type FetchRoute = [
    method: string,
    path: string | RegExp,
    respond: (init?: RequestInit, url?: URL) => Response | Promise<Response>
];

/**
 * "METOT /yol" eşleşmesine göre yanıt veren fetch mock'u; istek sırasından bağımsızdır.
 * Yol, API tabanından sonraki kısımdır (ör. "/teams/1"). Tanımsız istek hata fırlatarak reddedilir.
 */
export function routeFetch(routes: FetchRoute[]) {
    return vi.fn<typeof fetch>(async (input, init) => {
        const url = new URL(String(input));
        const path = url.pathname.replace(/^\/api/, "");
        const method = init?.method ?? "GET";
        const route = routes.find(([routeMethod, routePath]) => routeMethod === method
            && (typeof routePath === "string" ? routePath === path : routePath.test(path)));

        if (!route) {
            throw new Error(`Tanımsız istek: ${method} ${path}`);
        }

        return route[2](init, url);
    });
}

/** Belirli bir metot ve yol için yapılan isteklerin gövdeleriyle birlikte listesi. */
export function requestsTo(fetchMock: ReturnType<typeof routeFetch>, method: string, path: string) {
    return fetchMock.mock.calls.filter(([input, init]) =>
        (init?.method ?? "GET") === method
        && new URL(String(input)).pathname.replace(/^\/api/, "") === path);
}
