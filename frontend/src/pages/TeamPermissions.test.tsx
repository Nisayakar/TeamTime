import { cleanup, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { mockJsonResponse, renderWithProviders } from "../test/testUtils";
import TeamDetails from "./TeamDetails";
import Teams from "./Teams";

describe("team role permissions", () => {
    it("allows an owner to edit/delete teams, add admins or members, and remove non-owners", async () => {
        const user = userEvent.setup();
        setAuthenticatedUser(1);
        const fetchMock = teamFetchMock("OWNER");
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Teams />);

        expect(await screen.findByRole("button", { name: "Düzenle" })).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Sil" })).toBeInTheDocument();

        cleanup();
        renderTeamDetails();

        expect(await screen.findByRole("heading", { name: "Yeni Üye Ekle" })).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Takımı Sil" })).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Takımdan Ayrıl" })).toBeInTheDocument();
        // Sahip kendisi dışındaki herkesi çıkarır; devir yalnızca bir yöneticiye yapılabilir
        expect(memberButtons("Ayşe Owner")).toEqual([]);
        expect(memberButtons("Mehmet Admin")).toEqual(["Çıkar", "Üyeye Düşür", "Sahipliği Devret"]);
        expect(memberButtons("Can Member")).toEqual(["Çıkar", "Yönetici Yap"]);
        expect(screen.getByText("@canmember")).toBeInTheDocument();
        expect(screen.getByText("Rolünüz: Sahip")).toBeInTheDocument();
        expect(screen.getByText("Siz")).toBeInTheDocument();

        await inviteZeynep(user);

        await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
            expect.stringContaining("/team-invitations/team/1"),
            expect.objectContaining({ method: "POST", body: JSON.stringify({ invitedUserId: 9 }) })
        ));
        expect(await screen.findByText("Takım daveti gönderildi.")).toBeInTheDocument();
    });

    it("allows an admin to edit teams, add/remove members only, and hides delete", async () => {
        const user = userEvent.setup();
        setAuthenticatedUser(2);
        const fetchMock = teamFetchMock("ADMIN");
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Teams />);

        expect(await screen.findByRole("button", { name: "Düzenle" })).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Sil" })).not.toBeInTheDocument();

        cleanup();
        renderTeamDetails();

        expect(await screen.findByRole("heading", { name: "Yeni Üye Ekle" })).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Takımı Sil" })).not.toBeInTheDocument();
        expect(memberButtons("Ayşe Owner")).toEqual([]);
        expect(memberButtons("Mehmet Admin")).toEqual([]);
        expect(memberButtons("Can Member")).toEqual(["Çıkar"]);
        expect(screen.getByRole("button", { name: "Takımdan Ayrıl" })).toBeInTheDocument();

        await inviteZeynep(user);

        await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
            expect.stringContaining("/team-invitations/team/1"),
            expect.objectContaining({ method: "POST", body: JSON.stringify({ invitedUserId: 9 }) })
        ));
    });

    it("hides team mutation controls from members", async () => {
        setAuthenticatedUser(3);
        const fetchMock = teamFetchMock("MEMBER");
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Teams />);

        await screen.findByText("Üye");
        expect(screen.queryByRole("button", { name: "Düzenle" })).not.toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Sil" })).not.toBeInTheDocument();

        cleanup();
        renderTeamDetails();

        expect(await screen.findByRole("button", { name: "Takımdan Ayrıl" })).toBeInTheDocument();
        expect(screen.queryByRole("heading", { name: "Yeni Üye Ekle" })).not.toBeInTheDocument();
        expect(screen.queryByRole("heading", { name: "Bekleyen Davetler" })).not.toBeInTheDocument();
        for (const name of ["Takımı Sil", "Çıkar", "Yönetici Yap", "Üyeye Düşür", "Sahipliği Devret"]) {
            expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
        }
        expect(fetchMock.mock.calls.some(([input]) => String(input).includes("/team-invitations"))).toBe(false);
    });

    it("opens transfer confirmation and updates roles locally after owner transfer", async () => {
        const user = userEvent.setup();
        setAuthenticatedUser(1);
        const fetchMock = teamFetchMock("OWNER");
        vi.stubGlobal("fetch", fetchMock);

        renderTeamDetails();

        await screen.findByRole("button", { name: "Takımı Sil" });
        await user.click(screen.getByRole("button", { name: "Sahipliği Devret" }));

        const dialog = screen.getByRole("dialog", { name: "Sahipliği Devret" });
        expect(dialog).toHaveTextContent("Takım sahipliğini @mehmetadmin kullanıcısına devretmek istediğinize emin misiniz?");
        await user.click(within(dialog).getByRole("button", { name: "Devret" }));

        await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
            expect.stringContaining("/teams/1/members/2/owner"),
            expect.objectContaining({ method: "PUT" })
        ));
        expect(await screen.findByText("Takım sahipliği başarıyla devredildi.")).toBeInTheDocument();
        expect(memberCard("Mehmet Admin")).toHaveTextContent("Sahip");
        expect(memberCard("Ayşe Owner")).toHaveTextContent("Yönetici");
        // Eski sahip artık yönetici: silme ve rol değiştirme kontrolleri kalkar
        expect(screen.queryByRole("button", { name: "Takımı Sil" })).not.toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Sahipliği Devret" })).not.toBeInTheDocument();
    });

    it("lets members leave and navigates to teams", () => leaveAndExpectTeamList("MEMBER", 3));

    it("lets admins leave and navigates to teams", () => leaveAndExpectTeamList("ADMIN", 2));

    async function leaveAndExpectTeamList(role: "ADMIN" | "MEMBER", userId: number) {
        const user = userEvent.setup();
        setAuthenticatedUser(userId);
        const fetchMock = teamFetchMock(role);
        vi.stubGlobal("fetch", fetchMock);

        renderTeamDetails();

        await user.click(await screen.findByRole("button", { name: "Takımdan Ayrıl" }));
        const dialog = screen.getByRole("dialog", { name: "Takımdan ayrıl" });
        expect(dialog).toHaveTextContent("Bu takımdan ayrılmak istediğinizden emin misiniz?");
        await user.click(within(dialog).getByRole("button", { name: "Takımdan Ayrıl" }));

        await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
            expect.stringContaining("/teams/1/members/me"),
            expect.objectContaining({ method: "DELETE" })
        ));
        expect(await screen.findByRole("heading", { name: "Takımlarım" })).toBeInTheDocument();
        expect(screen.getByText("Takımdan ayrıldınız.")).toBeInTheDocument();
    }

    it("shows readable owner leave conflict inline", async () => {
        const user = userEvent.setup();
        setAuthenticatedUser(1);
        const fetchMock = teamFetchMock("OWNER", { ownerLeaveConflict: true });
        vi.stubGlobal("fetch", fetchMock);

        renderTeamDetails();

        await screen.findByRole("button", { name: "Takımı Sil" });
        await user.click(screen.getByRole("button", { name: "Takımdan Ayrıl" }));
        const dialog = screen.getByRole("dialog", { name: "Takımdan ayrıl" });
        expect(dialog).toHaveTextContent("önce takım sahipliğini başka bir üyeye devretmeniz gerekir");
        await user.click(within(dialog).getByRole("button", { name: "Takımdan Ayrıl" }));

        expect(await within(dialog).findByRole("alert")).toHaveTextContent(
            "Takımdan çıkmadan önce takım sahipliğini başka bir üyeye devretmelisiniz.");
        await user.click(within(dialog).getByRole("button", { name: "İptal" }));
        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
        expect(screen.queryByRole("heading", { name: "Takımlarım" })).not.toBeInTheDocument();
    });
});

function renderTeamDetails() {
    return renderWithProviders(
        <Routes>
            <Route path="/teams" element={<h1>Takımlarım</h1>} />
            <Route path="/teams/:id" element={<TeamDetails />} />
        </Routes>,
        { routerProps: { initialEntries: ["/teams/1"] } }
    );
}

function memberCard(name: string) {
    return screen.getByRole("heading", { level: 3, name: new RegExp(name) }).closest<HTMLElement>(".member-list-item")!;
}

function memberButtons(name: string) {
    return within(memberCard(name)).queryAllByRole("button").map(button => button.textContent?.trim());
}

async function inviteZeynep(user: ReturnType<typeof userEvent.setup>) {
    await user.type(screen.getByLabelText("Kullanıcı Ara"), "zeynep");
    await user.click(await screen.findByRole("button", { name: /Zeynep Admin/ }));
    await user.click(screen.getByRole("button", { name: "Davet Gönder" }));
}

function teamFetchMock(currentRole: "OWNER" | "ADMIN" | "MEMBER", options: { ownerLeaveConflict?: boolean } = {}) {
    return vi.fn<typeof fetch>((input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input);

        if (url.includes("/users/search")) {
            return Promise.resolve(mockJsonResponse([{ id: 9, name: "Zeynep", surname: "Admin", username: "zeynepadmin" }]));
        }

        if (url.includes("/teams/1/members/2/owner") && init?.method === "PUT") {
            return Promise.resolve(mockJsonResponse([
                member(1, "Ayşe Owner", "ADMIN"),
                member(2, "Mehmet Admin", "OWNER"),
                member(3, "Can Member", "MEMBER")
            ]));
        }

        if (url.includes("/teams/1/members/me") && init?.method === "DELETE") {
            if (options.ownerLeaveConflict) {
                return Promise.resolve(mockJsonResponse({
                    message: "Takımdan çıkmadan önce takım sahipliğini başka bir üyeye devretmelisiniz."
                }, { status: 409 }));
            }

            return Promise.resolve(new Response(null, { status: 204 }));
        }

        if (url.includes("/teams/1/members")) {
            return Promise.resolve(mockJsonResponse(membersForRole(currentRole)));
        }

        if (url.includes("/team-invitations/team/1")) {
            return Promise.resolve(init?.method === "POST" ? new Response(null, { status: 200 }) : mockJsonResponse([]));
        }

        return Promise.resolve(mockJsonResponse([
            { id: 1, name: "Platform", description: "Ürün ekibi", createdDate: "2026-08-03T10:00:00" }
        ]));
    });
}

function membersForRole(currentRole: "OWNER" | "ADMIN" | "MEMBER") {
    return [
        member(1, "Ayşe Owner", "OWNER"),
        member(2, "Mehmet Admin", "ADMIN"),
        member(3, "Can Member", "MEMBER")
    ].map(currentMember => currentMember.userId === currentUserIdForRole(currentRole)
        ? { ...currentMember, role: currentRole }
        : currentMember);
}

function currentUserIdForRole(role: "OWNER" | "ADMIN" | "MEMBER") {
    return role === "OWNER" ? 1 : role === "ADMIN" ? 2 : 3;
}

function member(userId: number, userName: string, role: "OWNER" | "ADMIN" | "MEMBER") {
    return {
        id: userId,
        userId,
        userName,
        username: userName.toLocaleLowerCase("en-US").replace(/[^a-z]/g, ""),
        teamId: 1,
        teamName: "Platform",
        role,
        joinedDate: "2026-08-03T10:00:00"
    };
}

function setAuthenticatedUser(id: number) {
    localStorage.setItem("token", "valid-token");
    localStorage.setItem("user", JSON.stringify({
        id,
        name: "Test",
        surname: "User",
        email: "test@example.com"
    }));
}
