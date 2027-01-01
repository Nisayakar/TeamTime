import { act, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { testSimulateRemoteEvent } from "../sync";
import { mockJsonResponse, renderWithProviders, requestsTo, routeFetch, type FetchRoute } from "../test/testUtils";
import Teams from "./Teams";

const team = { id: 1, name: "Platform", description: "Ürün ekibi" };
const users = [
    { id: 1, name: "Ben", surname: "Kendim", username: "ben" },
    { id: 9, name: "Zeynep", surname: "Ak", username: "zak" },
    { id: 10, name: "", surname: "", username: "adsiz" }
];

const defaults: FetchRoute[] = [
    ["GET", "/teams", () => mockJsonResponse([team])],
    ["GET", "/teams/1/members", () => mockJsonResponse([{ userId: 1, role: "OWNER" }])],
    ["GET", "/users/search", () => mockJsonResponse(users)]
];

const offline = () => Promise.reject(new Error("Bağlantı koptu"));
const refuse = (message: string) => () => mockJsonResponse({ message }, { status: 409 });

function setup(...routes: FetchRoute[]) {
    const fetchMock = routeFetch([...routes, ...defaults]);
    vi.stubGlobal("fetch", fetchMock);
    renderWithProviders(
        <Routes>
            <Route path="/teams" element={<Teams />} />
            <Route path="/teams/:id" element={<h1>Takım sayfası</h1>} />
            <Route path="/forbidden" element={<h1>Yetkisiz</h1>} />
        </Routes>,
        { routerProps: { initialEntries: ["/teams"] } }
    );
    return fetchMock;
}

async function fillNewTeam(user: ReturnType<typeof userEvent.setup>) {
    const form = screen.getByRole("button", { name: "Takımı Oluştur" }).closest("form")!;
    const [name, description] = within(form).getAllByRole("textbox");
    await user.type(name, "Mobil");
    await user.type(description, "Uygulama ekibi");
    return { name, description };
}

beforeEach(() => {
    localStorage.setItem("token", "token");
    localStorage.setItem("user", JSON.stringify({ id: 1 }));
});

describe("Teams creation", () => {
    it("creates a team with the chosen members and shows it as owned", async () => {
        const user = userEvent.setup();
        const fetchMock = setup(
            ["POST", "/teams", () => mockJsonResponse({ id: 2, name: "Mobil", description: "Uygulama ekibi" })]);
        await screen.findByRole("heading", { name: "Platform" });
        const { name } = await fillNewTeam(user);

        await user.type(screen.getByLabelText("Üyeler"), "a");
        await user.click(await screen.findByRole("button", { name: /Zeynep Ak/ }));
        // Kendisi önerilmez; seçilen kişi tekrar önerilmez; adı olmayan kullanıcı adıyla gösterilir
        await user.type(screen.getByLabelText("Üyeler"), "a");
        const unnamed = await screen.findByRole("button", { name: /^adsiz/ });
        expect(screen.queryByRole("button", { name: /Ben Kendim/ })).not.toBeInTheDocument();
        expect(screen.queryByRole("button", { name: /Zeynep Ak/ })).not.toBeInTheDocument();
        await user.click(unnamed);
        await user.click(screen.getAllByRole("button", { name: "×" })[1]);

        await user.click(screen.getByRole("button", { name: "Takımı Oluştur" }));

        expect(await screen.findByText("Takım başarıyla oluşturuldu.")).toBeInTheDocument();
        expect(JSON.parse(String(requestsTo(fetchMock, "POST", "/teams")[0][1]?.body)))
            .toEqual({ name: "Mobil", description: "Uygulama ekibi", memberIds: [9] });
        expect(screen.getByRole("heading", { name: "Mobil" })).toBeInTheDocument();
        expect(screen.getAllByText("Takım Sahibi")).toHaveLength(2);
        expect(name).toHaveValue("");
        expect(screen.queryByText(/@zak/)).not.toBeInTheDocument();
    });

    it.each([
        ["refused", refuse("Davet sınırına ulaştınız"), "Davet sınırına ulaştınız"],
        ["unreachable", offline, "Sunucuya bağlanılamadı"]
    ])("keeps the form when creation is %s", async (_label, respond, message) => {
        const user = userEvent.setup();
        setup(["POST", "/teams", respond]);
        const { name } = await fillNewTeam(user);

        await user.click(screen.getByRole("button", { name: "Takımı Oluştur" }));

        expect(await screen.findByText(message)).toBeInTheDocument();
        expect(name).toHaveValue("Mobil");
    });

    it("shows no suggestions when the search fails", async () => {
        const user = userEvent.setup();
        const fetchMock = setup(["GET", "/users/search", () => mockJsonResponse({}, { status: 500 })]);

        await user.type(screen.getByLabelText("Üyeler"), "zey");

        await waitFor(() => expect(requestsTo(fetchMock, "GET", "/users/search")).toHaveLength(1));
        expect(screen.queryByRole("button", { name: /Zeynep/ })).not.toBeInTheDocument();
    });
});

describe("Teams editing and deletion", () => {
    async function startEditing(user: ReturnType<typeof userEvent.setup>) {
        await user.click(await screen.findByRole("button", { name: "Düzenle" }));
        await user.clear(screen.getByPlaceholderText("Takım Adı"));
        await user.type(screen.getByPlaceholderText("Takım Adı"), "Yeni Ad");
        await user.clear(screen.getByPlaceholderText("Açıklama"));
        await user.type(screen.getByPlaceholderText("Açıklama"), "Yeni açıklama");
    }

    it("saves edited name and description", async () => {
        const user = userEvent.setup();
        const fetchMock = setup(
            ["PUT", "/teams/1", () => mockJsonResponse({ id: 1, name: "Yeni Ad", description: "Yeni açıklama" })]);

        await startEditing(user);
        await user.click(screen.getByRole("button", { name: "Kaydet" }));

        expect(await screen.findByRole("heading", { name: "Yeni Ad" })).toBeInTheDocument();
        expect(screen.getByText("Takım başarıyla güncellendi.")).toBeInTheDocument();
        expect(JSON.parse(String(requestsTo(fetchMock, "PUT", "/teams/1")[0][1]?.body)))
            .toEqual({ name: "Yeni Ad", description: "Yeni açıklama" });
    });

    it.each([
        ["refused", refuse("Bu ad kullanılamaz"), "Bu ad kullanılamaz"],
        ["unreachable", offline, "Sunucuya bağlanılamadı"]
    ])("keeps the edit form when saving is %s", async (_label, respond, message) => {
        const user = userEvent.setup();
        setup(["PUT", "/teams/1", respond]);

        await startEditing(user);
        await user.click(screen.getByRole("button", { name: "Kaydet" }));

        expect(await screen.findByText(message)).toBeInTheDocument();
        expect(screen.getByPlaceholderText("Takım Adı")).toHaveValue("Yeni Ad");
    });

    it("discards edits on cancel", async () => {
        const user = userEvent.setup();
        setup();

        await startEditing(user);
        await user.click(screen.getByRole("button", { name: "Vazgeç" }));

        expect(screen.getByRole("heading", { name: "Platform" })).toBeInTheDocument();
    });

    async function confirmDelete(user: ReturnType<typeof userEvent.setup>) {
        await user.click(await screen.findByRole("button", { name: "Sil" }));
        const dialog = screen.getByRole("dialog", { name: "Takımı sil" });
        await user.click(within(dialog).getByRole("button", { name: "Sil" }));
    }

    it("removes a deleted team from the list", async () => {
        const user = userEvent.setup();
        setup(["DELETE", "/teams/1", () => new Response(null, { status: 204 })]);

        await confirmDelete(user);

        expect(await screen.findByText("Henüz takım yok")).toBeInTheDocument();
        expect(screen.getByText("Takım başarıyla silindi.")).toBeInTheDocument();
    });

    it.each([
        ["refused", refuse("Önce projeleri silin"), "Önce projeleri silin"],
        ["unreachable", offline, "Bağlantı koptu"]
    ])("keeps the team when deletion is %s", async (_label, respond, message) => {
        const user = userEvent.setup();
        setup(["DELETE", "/teams/1", respond]);

        await confirmDelete(user);

        expect(await screen.findByText(message)).toBeInTheDocument();
        await user.click(screen.getByRole("button", { name: "İptal" }));
        expect(screen.getByRole("heading", { name: "Platform" })).toBeInTheDocument();
    });
});

describe("Teams loading", () => {
    it("opens the team page", async () => {
        const user = userEvent.setup();
        setup();

        await user.click(await screen.findByRole("button", { name: "Üyeleri Gör" }));

        expect(screen.getByRole("heading", { name: "Takım sayfası" })).toBeInTheDocument();
    });

    it.each([
        ["an error answer", refuse("Liste alınamadı"), "Liste alınamadı"],
        ["a network error", offline, "Sunucuya bağlanılamadı"]
    ])("reports %s", async (_label, respond, message) => {
        setup(["GET", "/teams", respond]);

        expect(await screen.findByText(message)).toBeInTheDocument();
    });

    it("redirects when listing is forbidden", async () => {
        setup(["GET", "/teams", () => mockJsonResponse({}, { status: 403 })]);

        expect(await screen.findByRole("heading", { name: "Yetkisiz" })).toBeInTheDocument();
    });

    it.each([
        ["an error answer", () => mockJsonResponse({}, { status: 500 })],
        ["a network error", offline]
    ])("hides management buttons when roles fail with %s", async (_label, respond) => {
        setup(["GET", "/teams/1/members", respond]);

        expect(await screen.findByRole("heading", { name: "Platform" })).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Düzenle" })).not.toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Sil" })).not.toBeInTheDocument();
    });

    it("shows teams without role controls when no user is stored", async () => {
        localStorage.removeItem("user");
        setup();

        expect(await screen.findByRole("heading", { name: "Platform" })).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Düzenle" })).not.toBeInTheDocument();
    });

    it("reloads when another tab changes a team", async () => {
        const fetchMock = setup();
        await screen.findByRole("heading", { name: "Platform" });

        act(() => testSimulateRemoteEvent({ type: "TEAM_CHANGED" }));

        await waitFor(() => expect(requestsTo(fetchMock, "GET", "/teams")).toHaveLength(2));
    });
});
