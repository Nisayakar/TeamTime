import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { mockJsonResponse, mockTextResponse, renderWithProviders } from "../test/testUtils";
import ProjectDetails from "./ProjectDetails";

type AssignmentStatus = "UNASSIGNED" | "PENDING" | "ACCEPTED" | "REJECTED";

// İşlem başarılı olunca gösterilen mesaj, ardından gelen liste yenilemesiyle silinmemeli.
describe("ProjectDetails görev listesi başarı mesajları", () => {
    afterEach(() => {
        vi.unstubAllGlobals();
        localStorage.clear();
    });

    it("keeps the success message after deleting a task and refreshing the list", async () => {
        const user = userEvent.setup();
        setStoredUser(1);
        let tasks = [task(10, "Silinecek görev"), task(11, "Kalacak görev")];
        const fetchMock = vi.fn<typeof fetch>((input, init) => {
            const url = String(input);

            if (url.includes("/projects/1")) {
                return Promise.resolve(mockJsonResponse(project(false)));
            }

            if (url.includes("/tasks/10") && init?.method === "DELETE") {
                tasks = tasks.filter(item => item.id !== 10);
                return Promise.resolve(mockTextResponse("Görev silindi"));
            }

            return Promise.resolve(mockJsonResponse(tasks));
        });
        vi.stubGlobal("fetch", fetchMock);

        renderProjectDetails();

        const card = (await screen.findByText("Silinecek görev")).closest(".task-card") as HTMLElement;
        await user.click(within(card).getByRole("button", { name: "Sil" }));
        await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Sil" }));

        // Liste yenilendi (silinen görev kalktı) ...
        await waitFor(() => expect(screen.queryByText("Silinecek görev")).not.toBeInTheDocument());
        // ... ve mesaj hâlâ ekranda
        expect(screen.getByText("Görev silindi")).toBeInTheDocument();
        expect(screen.getByText("Kalacak görev")).toBeInTheDocument();
        expect(taskListFetchCount(fetchMock)).toBeGreaterThanOrEqual(2);
    });

    it("keeps the success message after accepting an assignment and refreshing the list", async () => {
        const user = userEvent.setup();
        setStoredUser(2);
        let assignmentStatus: AssignmentStatus = "PENDING";
        const fetchMock = vi.fn<typeof fetch>((input, init) => {
            const url = String(input);

            if (url.includes("/projects/1")) {
                return Promise.resolve(mockJsonResponse(project(true)));
            }

            if (url.includes("/teams/7/members")) {
                return Promise.resolve(mockJsonResponse([member(1, "Owner User", "OWNER"), member(2, "Nisa Yakar", "MEMBER")]));
            }

            if (url.includes("/tasks/10/assignment/accept") && init?.method === "POST") {
                assignmentStatus = "ACCEPTED";
                return Promise.resolve(mockJsonResponse(task(10, "Atanan görev", { assignmentStatus })));
            }

            return Promise.resolve(mockJsonResponse([task(10, "Atanan görev", { assignmentStatus })]));
        });
        vi.stubGlobal("fetch", fetchMock);

        renderProjectDetails();

        await user.click(await screen.findByRole("button", { name: "Kabul Et" }));

        // Liste yenilendi (durum Kabul Edildi oldu) ...
        expect(await screen.findByText("Kabul Edildi")).toBeInTheDocument();
        // ... ve mesaj hâlâ ekranda
        expect(screen.getByText("Görev ataması kabul edildi.")).toBeInTheDocument();
        expect(taskListFetchCount(fetchMock)).toBeGreaterThanOrEqual(2);
    });

    it("keeps the success message after rejecting an assignment and refreshing the list", async () => {
        const user = userEvent.setup();
        setStoredUser(2);
        let assignmentStatus: AssignmentStatus = "PENDING";
        const fetchMock = vi.fn<typeof fetch>((input, init) => {
            const url = String(input);

            if (url.includes("/projects/1")) {
                return Promise.resolve(mockJsonResponse(project(true)));
            }

            if (url.includes("/teams/7/members")) {
                return Promise.resolve(mockJsonResponse([member(1, "Owner User", "OWNER"), member(2, "Nisa Yakar", "MEMBER")]));
            }

            if (url.includes("/tasks/10/assignment/reject") && init?.method === "POST") {
                assignmentStatus = "REJECTED";
                return Promise.resolve(mockJsonResponse(task(10, "Atanan görev", { assignmentStatus })));
            }

            return Promise.resolve(mockJsonResponse([task(10, "Atanan görev", { assignmentStatus })]));
        });
        vi.stubGlobal("fetch", fetchMock);

        renderProjectDetails();

        await user.click(await screen.findByRole("button", { name: "Reddet" }));
        await user.type(screen.getByLabelText("Mazeret"), "Takvimim dolu.");
        await user.click(screen.getByRole("button", { name: "Görevi Reddet" }));

        // Liste yenilendi (durum Reddedildi oldu) ...
        expect(await screen.findByText("Reddedildi")).toBeInTheDocument();
        // ... ve mesaj hâlâ ekranda
        expect(screen.getByText("Görev ataması reddedildi.")).toBeInTheDocument();
        expect(taskListFetchCount(fetchMock)).toBeGreaterThanOrEqual(2);
    });
});

function renderProjectDetails() {
    renderWithProviders(
        <Routes>
            <Route path="/project/:id" element={<ProjectDetails />} />
        </Routes>,
        { routerProps: { initialEntries: ["/project/1"] } }
    );
}

function taskListFetchCount(fetchMock: ReturnType<typeof vi.fn<typeof fetch>>) {
    return fetchMock.mock.calls.filter(([input, init]) =>
        String(input).includes("/tasks/project/1") && (init?.method ?? "GET") === "GET").length;
}

function project(teamProject: boolean) {
    return {
        id: 1,
        projectName: "Feedback Project",
        description: null,
        startDate: null,
        endDate: null,
        teamId: teamProject ? 7 : null,
        teamName: teamProject ? "Ürün Takımı" : null,
        teamProject
    };
}

function member(userId: number, userName: string, role: "OWNER" | "ADMIN" | "MEMBER") {
    return {
        id: userId,
        userId,
        userName,
        teamId: 7,
        teamName: "Ürün Takımı",
        role,
        joinedDate: "2026-08-13T10:00:00"
    };
}

function task(id: number, title: string, overrides: Partial<{ assignmentStatus: AssignmentStatus }> = {}) {
    const assigned = overrides.assignmentStatus !== undefined;

    return {
        id,
        title,
        description: "Task details",
        status: "BEKLIYOR",
        priority: "MEDIUM",
        dueDate: null,
        createdAt: "2026-08-13T10:00:00",
        completedAt: null,
        overdue: false,
        projectId: 1,
        projectName: "Feedback Project",
        assignedUserId: assigned ? 2 : null,
        assignedUserName: assigned ? "Nisa Yakar" : null,
        assignmentStatus: "UNASSIGNED",
        rejectionReason: overrides.assignmentStatus === "REJECTED" ? "Takvimim dolu." : null,
        assignedAt: null,
        respondedAt: null,
        ...overrides
    };
}

function setStoredUser(id: number) {
    localStorage.setItem("token", "valid-token");
    localStorage.setItem("user", JSON.stringify({
        id,
        name: "Test",
        surname: "User",
        email: "test@example.com"
    }));
}
