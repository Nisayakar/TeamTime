import { act, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { testSimulateRemoteEvent } from "../sync";
import { mockJsonResponse, renderWithProviders, requestsTo, routeFetch, type FetchRoute } from "../test/testUtils";
import TeamDetails from "./TeamDetails";

const team = { id: 1, name: "Platform", description: "Ürün ekibi" };

function member(userId: number, userName: string, role: string, username?: string) {
    return { id: userId, userId, userName, username, teamId: 1, teamName: "Platform", role, joinedDate: "2026-08-03T10:00:00" };
}

const members = [
    member(1, "Ayşe Owner", "OWNER", "ayse"),
    member(2, "Mehmet Admin", "ADMIN", "mehmet"),
    member(3, "Can Member", "MEMBER")
];

const invitation = { invitationId: 101, teamId: 1, invitedUserFullName: "Ali Veli", createdAt: "2026-08-04T10:00:00" };

const defaults: FetchRoute[] = [
    ["GET", "/teams", () => mockJsonResponse([team])],
    ["GET", "/teams/1/members", () => mockJsonResponse(members)],
    ["GET", "/team-invitations/team/1", () => mockJsonResponse([invitation])]
];

/** Aynı metot ve yol için verilen rota varsayılanın önüne geçer. */
function setup(...routes: FetchRoute[]) {
    const fetchMock = routeFetch([...routes, ...defaults]);
    vi.stubGlobal("fetch", fetchMock);
    renderWithProviders(
        <Routes>
            <Route path="/teams/:id" element={<TeamDetails />} />
            <Route path="/teams" element={<h1>Takımlarım</h1>} />
            <Route path="/not-found" element={<h1>Bulunamadı</h1>} />
            <Route path="/forbidden" element={<h1>Yetkisiz</h1>} />
        </Routes>,
        { routerProps: { initialEntries: ["/teams/1"] } }
    );
    return fetchMock;
}

const fail = (message: string): (() => Response) => () => mockJsonResponse({ message }, { status: 409 });
const offline = () => Promise.reject(new Error("Bağlantı koptu"));
const card = (name: string) => screen.getByRole("heading", { level: 3, name: new RegExp(name) })
    .closest<HTMLElement>(".member-list-item")!;

async function openDialog(user: ReturnType<typeof userEvent.setup>, trigger: string, title: string) {
    await user.click(await screen.findByRole("button", { name: trigger }));
    return screen.getByRole("dialog", { name: title });
}

beforeEach(() => {
    localStorage.setItem("token", "token");
    localStorage.setItem("user", JSON.stringify({ id: 1 }));
});

describe("TeamDetails member management", () => {
    const actions = [
        {
            label: "promote", method: "PUT", path: "/teams/1/members/3/admin", who: "Can Member",
            button: "Yönetici Yap", title: "Yönetici Yap", confirm: "Yönetici Yap",
            ok: () => mockJsonResponse(member(3, "Can Member", "ADMIN")),
            success: "Üye başarıyla yönetici yapıldı.",
            check: () => expect(card("Can Member")).toHaveTextContent("Yönetici")
        },
        {
            label: "demote", method: "PUT", path: "/teams/1/members/2/member", who: "Mehmet Admin",
            button: "Üyeye Düşür", title: "Üyeliğe Düşür", confirm: "Üyeye Düşür",
            ok: () => mockJsonResponse(member(2, "Mehmet Admin", "MEMBER", "mehmet")),
            success: "Üye başarıyla üyeliğe düşürüldü.",
            check: () => expect(within(card("Mehmet Admin")).getByRole("button", { name: "Yönetici Yap" })).toBeInTheDocument()
        },
        {
            label: "remove", method: "DELETE", path: "/teams/1/members/3", who: "Can Member",
            button: "Çıkar", title: "Üyeyi çıkar", confirm: "Çıkar",
            ok: () => new Response(null, { status: 204 }),
            success: "Üye takımdan çıkarıldı.",
            check: () => expect(screen.queryByText("Can Member")).not.toBeInTheDocument()
        },
        {
            label: "transfer", method: "PUT", path: "/teams/1/members/2/owner", who: "Mehmet Admin",
            button: "Sahipliği Devret", title: "Sahipliği Devret", confirm: "Devret",
            ok: () => mockJsonResponse([member(2, "Mehmet Admin", "OWNER", "mehmet")]),
            success: "Takım sahipliği başarıyla devredildi.",
            check: () => expect(card("Mehmet Admin")).toHaveTextContent("Sahip")
        }
    ] as const;

    async function confirmAction(user: ReturnType<typeof userEvent.setup>, action: typeof actions[number]) {
        await screen.findByText(action.who);
        await user.click(within(card(action.who)).getByRole("button", { name: action.button }));
        const dialog = screen.getByRole("dialog", { name: action.title });
        await user.click(within(dialog).getByRole("button", { name: action.confirm }));
    }

    it.each(actions)("can $label a member after confirmation", async action => {
        const user = userEvent.setup();
        const fetchMock = setup([action.method, action.path, action.ok]);

        await confirmAction(user, action);

        expect(await screen.findByText(action.success)).toBeInTheDocument();
        expect(requestsTo(fetchMock, action.method, action.path)).toHaveLength(1);
        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
        action.check();
    });

    it.each(actions)("shows the server reason when $label is refused", async action => {
        const user = userEvent.setup();
        setup([action.method, action.path, fail("Sunucu reddetti")]);

        await confirmAction(user, action);

        expect(await screen.findByText("Sunucu reddetti")).toBeInTheDocument();
        expect(screen.getByRole("dialog", { name: action.title })).toBeInTheDocument();
    });

    it.each(actions)("reports a lost connection during $label", async action => {
        const user = userEvent.setup();
        setup([action.method, action.path, offline]);

        await confirmAction(user, action);

        expect(await screen.findByText("Bağlantı koptu")).toBeInTheDocument();
    });

    it.each(actions)("cancelling $label sends nothing", async action => {
        const user = userEvent.setup();
        const fetchMock = setup();

        await screen.findByText(action.who);
        await user.click(within(card(action.who)).getByRole("button", { name: action.button }));
        await user.click(screen.getByRole("button", { name: "İptal" }));

        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
        expect(requestsTo(fetchMock, action.method, action.path)).toHaveLength(0);
    });
});

describe("TeamDetails invitations", () => {
    it("lists pending invitations and withdraws one", async () => {
        const user = userEvent.setup();
        const fetchMock = setup(["DELETE", "/team-invitations/101", () => new Response(null)]);

        const dialog = await openDialog(user, "Geri Çek", "Daveti Geri Çek");
        expect(dialog).toHaveTextContent("Ali Veli adlı kullanıcıya");
        await user.click(within(dialog).getByRole("button", { name: "Daveti Geri Çek" }));

        expect(await screen.findByText("Bekleyen davet yok")).toBeInTheDocument();
        expect(requestsTo(fetchMock, "DELETE", "/team-invitations/101")).toHaveLength(1);
    });

    it.each([
        ["refused", fail("Davet zaten yanıtlanmış"), "Davet zaten yanıtlanmış"],
        ["unreachable", offline, "Bağlantı koptu"]
    ])("keeps the invitation when withdrawal is %s", async (_label, respond, message) => {
        const user = userEvent.setup();
        setup(["DELETE", "/team-invitations/101", respond]);

        const dialog = await openDialog(user, "Geri Çek", "Daveti Geri Çek");
        await user.click(within(dialog).getByRole("button", { name: "Daveti Geri Çek" }));

        expect(await screen.findByText(message)).toBeInTheDocument();
        await user.click(screen.getByRole("button", { name: "İptal" }));
        expect(screen.getByRole("heading", { name: "Ali Veli" })).toBeInTheDocument();
    });

    it("requires picking a user from the search results", async () => {
        const user = userEvent.setup();
        const fetchMock = setup(["GET", "/users/search", () => mockJsonResponse({}, { status: 500 })]);

        await user.type(await screen.findByLabelText("Kullanıcı Ara"), "zey");
        await user.click(screen.getByRole("button", { name: "Davet Gönder" }));

        expect(await screen.findByText("Lütfen bir kullanıcı seçin")).toBeInTheDocument();
        expect(requestsTo(fetchMock, "POST", "/team-invitations/team/1")).toHaveLength(0);
    });

    it("shows why an invitation was refused", async () => {
        const user = userEvent.setup();
        setup(
            ["GET", "/users/search", () => mockJsonResponse([{ id: 9, name: "Zeynep", surname: "Ak", username: "zak" }])],
            ["POST", "/team-invitations/team/1", () => mockJsonResponse({ message: "Davet sınırına ulaştınız" }, { status: 429 })]
        );

        await user.type(await screen.findByLabelText("Kullanıcı Ara"), "zey");
        await user.click(await screen.findByRole("button", { name: /Zeynep Ak/ }));
        await user.click(screen.getByRole("button", { name: "Davet Gönder" }));

        expect(await screen.findByText("Davet sınırına ulaştınız")).toBeInTheDocument();
        expect(screen.getByLabelText("Kullanıcı Ara")).toHaveValue("Zeynep Ak (@zak)");
    });

    it.each([
        ["an error answer", () => mockJsonResponse({}, { status: 500 })],
        ["a network error", offline]
    ])("treats %s for the invitation list as empty", async (_label, respond) => {
        setup(["GET", "/team-invitations/team/1", respond]);

        expect(await screen.findByText("Bekleyen davet yok")).toBeInTheDocument();
    });
});

describe("TeamDetails team deletion and loading", () => {
    async function confirmDelete(user: ReturnType<typeof userEvent.setup>) {
        const dialog = await openDialog(user, "Takımı Sil", "Takımı Sil");
        await user.click(within(dialog).getByRole("button", { name: "Sil" }));
        return dialog;
    }

    it("deletes the team and returns to the list", async () => {
        const user = userEvent.setup();
        setup(["DELETE", "/teams/1", () => new Response(null, { status: 204 })]);

        await confirmDelete(user);

        expect(await screen.findByRole("heading", { name: "Takımlarım" })).toBeInTheDocument();
        expect(screen.getByText("Takım başarıyla silindi.")).toBeInTheDocument();
    });

    it.each([
        ["refused", fail("Bu takıma bağlı projeler bulunmaktadır."), "Bu takıma bağlı projeler bulunmaktadır."],
        ["unreachable", offline, "Bağlantı koptu"]
    ])("keeps the dialog open when deletion is %s", async (_label, respond, message) => {
        const user = userEvent.setup();
        setup(["DELETE", "/teams/1", respond]);

        const dialog = await confirmDelete(user);

        expect(await within(dialog).findByRole("alert")).toHaveTextContent(message);
        await user.click(within(dialog).getByRole("button", { name: "İptal" }));
        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    it("reports a lost connection while leaving", async () => {
        const user = userEvent.setup();
        setup(["DELETE", "/teams/1/members/me", offline]);

        await screen.findByRole("button", { name: "Takımı Sil" });
        const dialog = await openDialog(user, "Takımdan Ayrıl", "Takımdan ayrıl");
        await user.click(within(dialog).getByRole("button", { name: "Takımdan Ayrıl" }));

        expect(await within(dialog).findByRole("alert")).toHaveTextContent("Bağlantı koptu");
    });

    it.each([
        ["/teams", 403, "Yetkisiz"],
        ["/teams/1/members", 403, "Yetkisiz"],
        ["/teams/1/members", 404, "Bulunamadı"]
    ])("redirects when %s answers %i", async (path, status, page) => {
        setup(["GET", path, () => mockJsonResponse({}, { status })]);

        expect(await screen.findByRole("heading", { name: page })).toBeInTheDocument();
    });

    it("redirects when the team is not one of the user's teams", async () => {
        setup(["GET", "/teams", () => mockJsonResponse([])]);

        expect(await screen.findByRole("heading", { name: "Bulunamadı" })).toBeInTheDocument();
    });

    it("falls back to a neutral page when loading fails", async () => {
        setup(
            ["GET", "/teams", () => mockJsonResponse({}, { status: 500 })],
            ["GET", "/teams/1/members", offline]
        );

        expect(await screen.findByText("Bu takımda henüz üye yok")).toBeInTheDocument();
        expect(screen.getByRole("heading", { name: "Takım Detayları" })).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Takımdan Ayrıl" })).not.toBeInTheDocument();
    });

    it("reloads when another tab changes this team", async () => {
        const fetchMock = setup();
        await screen.findByRole("heading", { name: "Platform" });

        act(() => testSimulateRemoteEvent({ type: "TEAM_CHANGED", payload: { teamId: 2 } }));
        expect(requestsTo(fetchMock, "GET", "/teams")).toHaveLength(1);
        act(() => testSimulateRemoteEvent({ type: "TEAM_CHANGED", payload: { teamId: 1 } }));

        await waitFor(() => expect(requestsTo(fetchMock, "GET", "/teams")).toHaveLength(2));
        expect(requestsTo(fetchMock, "GET", "/teams/1/members")).toHaveLength(2);
    });
});
