import { screen } from "@testing-library/react";
import { Route, Routes, useLocation } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import ProtectedRoute from "./ProtectedRoute";
import PublicOnlyRoute from "./PublicOnlyRoute";
import { mockJsonResponse, profile, renderWithRouter, signIn, signOut } from "../test/testUtils";

function LoginProbe() {
    const location = useLocation();
    const state = location.state as { from?: { pathname?: string; search?: string } } | null;

    return (
        <div>
            <h1>Login</h1>
            <span>{state?.from?.pathname}</span>
            <span>{state?.from?.search}</span>
        </div>
    );
}

describe("route guards", () => {
    it("redirects unauthenticated private routes to login and preserves requested location", () => {
        signOut();

        renderWithRouter(
            <Routes>
                <Route element={<ProtectedRoute />}>
                    <Route path="/project/:id" element={<h1>Private Project</h1>} />
                </Route>
                <Route path="/login" element={<LoginProbe />} />
            </Routes>,
            { routerProps: { initialEntries: ["/project/42?tab=tasks"] } }
        );

        expect(screen.getByRole("heading", { name: "Login" })).toBeInTheDocument();
        expect(screen.getByText("/project/42")).toBeInTheDocument();
        expect(screen.getByText("?tab=tasks")).toBeInTheDocument();
    });

    it("renders private content when the server session is open", () => {
        signIn();

        renderWithRouter(
            <Routes>
                <Route element={<ProtectedRoute />}>
                    <Route path="/dashboard" element={<h1>Private Dashboard</h1>} />
                </Route>
                <Route path="/login" element={<h1>Login</h1>} />
            </Routes>,
            { routerProps: { initialEntries: ["/dashboard"] } }
        );

        expect(screen.getByRole("heading", { name: "Private Dashboard" })).toBeInTheDocument();
    });

    it("redirects authenticated users away from public-only auth routes", () => {
        signIn();

        renderWithRouter(
            <Routes>
                <Route element={<PublicOnlyRoute />}>
                    <Route path="/login" element={<h1>Login</h1>} />
                </Route>
                <Route path="/dashboard" element={<h1>Dashboard</h1>} />
            </Routes>,
            { routerProps: { initialEntries: ["/login"] } }
        );

        expect(screen.getByRole("heading", { name: "Dashboard" })).toBeInTheDocument();
    });

    it("renders public-only content when there is no session", () => {
        signOut();

        renderWithRouter(
            <Routes>
                <Route element={<PublicOnlyRoute />}>
                    <Route path="/register" element={<h1>Register</h1>} />
                </Route>
                <Route path="/dashboard" element={<h1>Dashboard</h1>} />
            </Routes>,
            { routerProps: { initialEntries: ["/register"] } }
        );

        expect(screen.getByRole("heading", { name: "Register" })).toBeInTheDocument();
    });

    it("shows neither the form nor the dashboard while the public route session is being checked", () => {
        vi.stubGlobal("fetch", vi.fn<typeof fetch>(() => new Promise(() => {})));

        renderWithRouter(
            <Routes>
                <Route element={<PublicOnlyRoute />}>
                    <Route path="/login" element={<h1>Login</h1>} />
                </Route>
            </Routes>,
            { routerProps: { initialEntries: ["/login"] } }
        );

        expect(screen.getByText("Oturum kontrol ediliyor...")).toBeInTheDocument();
        expect(screen.queryByRole("heading", { name: "Login" })).not.toBeInTheDocument();
    });

    it("asks the server at startup and shows private content only after /profile answers 200", async () => {
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(mockJsonResponse(profile()));
        vi.stubGlobal("fetch", fetchMock);

        renderWithRouter(
            <Routes>
                <Route element={<ProtectedRoute />}>
                    <Route path="/dashboard" element={<h1>Private Dashboard</h1>} />
                </Route>
                <Route path="/login" element={<h1>Login</h1>} />
            </Routes>,
            { routerProps: { initialEntries: ["/dashboard"] } }
        );

        expect(screen.queryByRole("heading")).not.toBeInTheDocument();
        expect(await screen.findByRole("heading", { name: "Private Dashboard" })).toBeInTheDocument();
        expect(String(fetchMock.mock.calls[0][0])).toContain("/profile");
        expect(fetchMock.mock.calls[0][1]?.credentials).toBe("include");
    });

    it("redirects to login when /profile answers 401 even if user info is still stored", async () => {
        localStorage.setItem("user", JSON.stringify(profile()));
        vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(mockJsonResponse({}, { status: 401 })));

        renderWithRouter(
            <Routes>
                <Route element={<ProtectedRoute />}>
                    <Route path="/dashboard" element={<h1>Private Dashboard</h1>} />
                </Route>
                <Route path="/login" element={<h1>Login</h1>} />
            </Routes>,
            { routerProps: { initialEntries: ["/dashboard"] } }
        );

        expect(await screen.findByRole("heading", { name: "Login" })).toBeInTheDocument();
        expect(localStorage.getItem("user")).toBeNull();
    });
});
