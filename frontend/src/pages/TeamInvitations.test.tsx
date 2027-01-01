import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { mockJsonResponse, renderWithRouter, requestsTo, routeFetch, type FetchRoute } from "../test/testUtils";
import { resetUnauthorizedRedirectHandlerForTests, setUnauthorizedRedirectHandlerForTests } from "../api";
import TeamInvitations from "./TeamInvitations";

const invitation = {
    invitationId: 7,
    teamId: 3,
    teamName: "Platform",
    inviterName: "Ayşe Demir",
    status: "PENDING",
    createdAt: "2026-08-04T10:00:00"
};
const list: FetchRoute = ["GET", "/team-invitations", () => mockJsonResponse([invitation])];
const emptyText = "Bekleyen takım davetiniz bulunmuyor.";

function setup(routes: FetchRoute[]) {
    const fetchMock = routeFetch(routes);
    vi.stubGlobal("fetch", fetchMock);
    renderWithRouter(
        <Routes>
            <Route path="/teams/invitations" element={<TeamInvitations />} />
            <Route path="/teams" element={<h1>Takımlarım</h1>} />
            <Route path="/login" element={<h1>Giriş ekranı</h1>} />
        </Routes>,
        { routerProps: { initialEntries: ["/teams/invitations"] } }
    );
    return fetchMock;
}

describe("TeamInvitations", () => {
    it("lists who invited the user to which team", async () => {
        setup([list]);

        expect(screen.getByText("Yükleniyor...")).toBeInTheDocument();
        expect(await screen.findByRole("heading", { name: "Platform" })).toBeInTheDocument();
        expect(screen.getByText("Ayşe Demir").parentElement).toHaveTextContent("Ayşe Demir sizi bu takıma davet etti.");
    });

    it("shows the empty state", async () => {
        setup([["GET", "/team-invitations", () => mockJsonResponse([])]]);

        expect(await screen.findByText(emptyText)).toBeInTheDocument();
    });

    it.each([
        ["Kabul Et", "accept"],
        ["Reddet", "reject"]
    ])("'%s' sends the answer and opens the teams page", async (button, action) => {
        const user = userEvent.setup();
        const fetchMock = setup([list, ["POST", `/team-invitations/7/${action}`, () => new Response(null)]]);

        await user.click(await screen.findByRole("button", { name: button }));

        expect(await screen.findByRole("heading", { name: "Takımlarım" })).toBeInTheDocument();
        expect(requestsTo(fetchMock, "POST", `/team-invitations/7/${action}`)).toHaveLength(1);
    });

    it.each([
        ["Kabul Et", "accept", "Davet kabul edilemedi."],
        ["Reddet", "reject", "Davet reddedilemedi."]
    ])("keeps the invitation when '%s' fails", async (button, action, message) => {
        const user = userEvent.setup();
        setup([list, ["POST", `/team-invitations/7/${action}`, () => mockJsonResponse({}, { status: 409 })]]);

        await user.click(await screen.findByRole("button", { name: button }));

        expect(await screen.findByText(message)).toBeInTheDocument();
        expect(screen.getByRole("heading", { name: "Platform" })).toBeInTheDocument();
    });

    it.each([
        ["a server error", () => mockJsonResponse({}, { status: 500 })],
        ["a network error", () => Promise.reject(new Error("offline"))]
    ])("reports %s without claiming there are no invitations", async (_label, respond) => {
        setup([["GET", "/team-invitations", respond]]);

        expect(await screen.findByText("Sunucu bağlantı hatası.")).toBeInTheDocument();
        expect(screen.queryByText(emptyText)).not.toBeInTheDocument();
    });

    it("sends an expired session to the login page", async () => {
        setUnauthorizedRedirectHandlerForTests(() => {});
        setup([["GET", "/team-invitations", () => mockJsonResponse({}, { status: 401 })]]);

        expect(await screen.findByRole("heading", { name: "Giriş ekranı" })).toBeInTheDocument();
        resetUnauthorizedRedirectHandlerForTests();
    });
});
