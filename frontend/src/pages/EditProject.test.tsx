import { fireEvent, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { mockJsonResponse, mockTextResponse, renderWithRouter, requestsTo, routeFetch, type FetchRoute } from "../test/testUtils";
import EditProject from "./EditProject";

const personal = {
    id: 5, projectName: "Site", description: "Yenileme", startDate: "2026-08-01", endDate: "2026-09-01",
    teamProject: false, teamId: null, teamName: null
};
const teamProject = { ...personal, teamProject: true, teamId: 3, teamName: "Platform" };
const load = (project: object = personal): FetchRoute => ["GET", "/projects/5", () => mockJsonResponse(project)];
const offline = () => Promise.reject(new Error("Bağlantı koptu"));

function setup(...routes: FetchRoute[]) {
    const fetchMock = routeFetch([...routes, load()]);
    vi.stubGlobal("fetch", fetchMock);
    renderWithRouter(
        <Routes>
            <Route path="/projects/:id/edit" element={<EditProject />} />
            <Route path="/projects" element={<h1>Projeler</h1>} />
            <Route path="/not-found" element={<h1>Bulunamadı</h1>} />
        </Routes>,
        { routerProps: { initialEntries: ["/projects/5/edit"] } }
    );
    return fetchMock;
}

beforeEach(() => {
    localStorage.setItem("token", "token");
    localStorage.setItem("user", JSON.stringify({ id: 1 }));
});

describe("EditProject", () => {
    it("saves the edited fields and returns to the projects", async () => {
        const user = userEvent.setup();
        const fetchMock = setup(["PUT", "/projects/5", () => mockTextResponse("Proje güncellendi")]);

        await user.clear(await screen.findByLabelText("Proje Adı"));
        await user.type(screen.getByLabelText("Proje Adı"), "Yeni Site");
        await user.clear(screen.getByLabelText("Açıklama"));
        await user.type(screen.getByLabelText("Açıklama"), "Yeni açıklama");
        fireEvent.change(screen.getByLabelText("Başlangıç Tarihi"), { target: { value: "2026-10-01" } });
        fireEvent.change(screen.getByLabelText("Bitiş Tarihi"), { target: { value: "2026-11-01" } });
        await user.click(screen.getByRole("button", { name: "Güncelle" }));

        expect(await screen.findByRole("heading", { name: "Projeler" })).toBeInTheDocument();
        expect(JSON.parse(String(requestsTo(fetchMock, "PUT", "/projects/5")[0][1]?.body))).toEqual({
            projectName: "Yeni Site", description: "Yeni açıklama",
            startDate: "2026-10-01", endDate: "2026-11-01", teamId: null
        });
    });

    it.each([
        ["refused", () => mockJsonResponse({ message: "Bitiş tarihi hatalı" }, { status: 400 }), "Bitiş tarihi hatalı"],
        ["unreachable", offline, "Sunucuya bağlanılamadı"]
    ])("stays on the form when saving is %s", async (_label, respond, message) => {
        const user = userEvent.setup();
        setup(["PUT", "/projects/5", respond]);

        await user.click(await screen.findByRole("button", { name: "Güncelle" }));

        expect(await screen.findByText(message)).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Güncelle" })).toBeEnabled();
    });

    it.each([["OWNER", "Sahip"], ["ADMIN", "Yönetici"]])("lets a team %s edit a team project", async (role, label) => {
        setup(load(teamProject), ["GET", "/teams/3/members", () => mockJsonResponse([{ userId: 1, role }])]);

        expect(await screen.findByText(label)).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Güncelle" })).toBeInTheDocument();
        expect(screen.getByText("Platform")).toBeInTheDocument();
    });

    it.each([
        ["a plain member", () => mockJsonResponse([{ userId: 1, role: "MEMBER" }])],
        ["someone whose role cannot be read", () => mockJsonResponse({}, { status: 403 })]
    ])("does not let %s save a team project", async (_label, respond) => {
        setup(load(teamProject), ["GET", "/teams/3/members", respond]);

        expect(await screen.findByText("Bu takım projesini düzenleme yetkiniz yok.")).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Güncelle" })).not.toBeInTheDocument();
    });

    it("does not let an unknown user save a team project", async () => {
        localStorage.removeItem("user");
        setup(load(teamProject));

        expect(await screen.findByText("Bu takım projesini düzenleme yetkiniz yok.")).toBeInTheDocument();
    });

    it("redirects when the project does not exist", async () => {
        setup(["GET", "/projects/5", () => mockJsonResponse({}, { status: 404 })]);

        expect(await screen.findByRole("heading", { name: "Bulunamadı" })).toBeInTheDocument();
    });

    it.each([
        ["an error answer", () => mockJsonResponse({ message: "Sunucu hatası" }, { status: 500 }), "Sunucu hatası"],
        ["a network error", offline, "Bağlantı koptu"]
    ])("shows %s while loading", async (_label, respond, message) => {
        setup(["GET", "/projects/5", respond]);

        expect(await screen.findByText(message)).toBeInTheDocument();
        expect(screen.queryByRole("button", { name: "Güncelle" })).not.toBeInTheDocument();
    });

    it("goes back to the projects without saving", async () => {
        const user = userEvent.setup();
        setup();

        await user.click(screen.getByRole("button", { name: /Projelerim/ }));

        expect(screen.getByRole("heading", { name: "Projeler" })).toBeInTheDocument();
    });
});
