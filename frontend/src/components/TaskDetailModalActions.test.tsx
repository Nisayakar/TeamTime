import { fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { mockJsonResponse, renderWithRouter, requestsTo, routeFetch, type FetchRoute } from "../test/testUtils";
import TaskDetailModal from "./TaskDetailModal";

const task = { id: 42, title: "Rapor", description: null };
const comment = (id: number, authorId: number, content: string) =>
    ({ id, taskId: 42, authorId, authorName: "Ahmet Yılmaz", authorUsername: "ahmet", content, createdAt: "2026-08-18T20:00:00" });
const file = { id: 301, fileName: "rapor.pdf", fileSize: 0, contentType: "application/pdf" };
const refuse = () => mockJsonResponse({}, { status: 500 });
const offline = () => Promise.reject(new Error("Bağlantı koptu"));

const defaults: FetchRoute[] = [
    ["GET", "/tasks/42/comments", () => mockJsonResponse([comment(1, 1, "Benim yorumum"), comment(2, 2, "Başkasının yorumu")])],
    ["GET", "/tasks/42/assignment-history", () => mockJsonResponse([])],
    ["GET", "/tasks/42/attachments", () => mockJsonResponse([file])]
];

function setup(...routes: FetchRoute[]) {
    const fetchMock = routeFetch([...routes, ...defaults]);
    vi.stubGlobal("fetch", fetchMock);
    const onClose = vi.fn();
    const view = renderWithRouter(<TaskDetailModal open task={task} onClose={onClose} />);
    return { fetchMock, onClose, ...view };
}

const confirmWith = (answer: boolean) => vi.spyOn(window, "confirm").mockReturnValue(answer);

async function openFiles(user: ReturnType<typeof userEvent.setup>) {
    await user.click(screen.getByRole("button", { name: /Dosyalar/ }));
}

const upload = (container: HTMLElement, upload?: File) => fireEvent.change(
    container.querySelector('input[type="file"]')!, { target: { files: upload ? [upload] : [] } });
const pdf = (size = 10, type = "application/pdf") => new File([new Uint8Array(size)], "ek.pdf", { type });

beforeEach(() => {
    localStorage.setItem("token", "token");
    localStorage.setItem("user", JSON.stringify({ id: 1 }));
});

describe("TaskDetailModal closing", () => {
    it("closes from the button and the backdrop but not from inside", async () => {
        const user = userEvent.setup();
        const { onClose } = setup();
        expect(screen.getByText("Açıklama belirtilmemiş.")).toBeInTheDocument();

        await user.click(screen.getByRole("dialog"));
        expect(onClose).not.toHaveBeenCalled();
        await user.click(screen.getByRole("button", { name: "Kapat" }));
        await user.click(screen.getByRole("dialog").parentElement!);
        expect(onClose).toHaveBeenCalledTimes(2);
    });
});

describe("TaskDetailModal comments", () => {
    it("offers deletion only for the user's own comment and deletes after confirmation", async () => {
        const user = userEvent.setup();
        const confirm = confirmWith(false);
        const { fetchMock } = setup(["DELETE", "/tasks/comments/1", () => new Response(null, { status: 204 })]);
        await screen.findByText("Benim yorumum");
        expect(screen.getAllByRole("button", { name: "Sil" })).toHaveLength(1);

        await user.click(screen.getByRole("button", { name: "Sil" }));
        expect(requestsTo(fetchMock, "DELETE", "/tasks/comments/1")).toHaveLength(0);

        confirm.mockReturnValue(true);
        await user.click(screen.getByRole("button", { name: "Sil" }));

        await waitFor(() => expect(screen.queryByText("Benim yorumum")).not.toBeInTheDocument());
        expect(screen.getByText("Başkasının yorumu")).toBeInTheDocument();
    });

    it("keeps the comment when deletion fails", async () => {
        const user = userEvent.setup();
        confirmWith(true);
        setup(["DELETE", "/tasks/comments/1", refuse]);

        await user.click(await screen.findByRole("button", { name: "Sil" }));

        expect(await screen.findByText("Yorum silinemedi")).toBeInTheDocument();
        expect(screen.getByText("Benim yorumum")).toBeInTheDocument();
    });

    it("keeps the typed text when sending fails", async () => {
        const user = userEvent.setup();
        setup(["POST", "/tasks/42/comments", refuse]);
        await screen.findByText("Benim yorumum");
        const input = screen.getByPlaceholderText("Bir yorum yazın...");

        await user.type(input, "Merhaba");
        await user.click(screen.getByRole("button", { name: "Gönder" }));

        expect(await screen.findByText("Yorum eklenemedi")).toBeInTheDocument();
        expect(input).toHaveValue("Merhaba");
    });

    it("does not send blank or overlong comments", async () => {
        const { fetchMock } = setup();
        await screen.findByText("Benim yorumum");
        const input = screen.getByPlaceholderText("Bir yorum yazın...");

        fireEvent.change(input, { target: { value: "   " } });
        fireEvent.submit(input.closest("form")!);
        fireEvent.change(input, { target: { value: "a".repeat(2001) } });
        fireEvent.submit(input.closest("form")!);

        expect(screen.getByText("Yorum en fazla 2000 karakter olabilir.")).toBeInTheDocument();
        expect(requestsTo(fetchMock, "POST", "/tasks/42/comments")).toHaveLength(0);
    });
});

describe("TaskDetailModal history", () => {
    it("describes every kind of assignment event", async () => {
        const user = userEvent.setup();
        const event = (id: number, eventType: string, extra: object = {}) => ({
            id, eventType, assignedByName: "Ali", assignedByUsername: null,
            assignedToName: "Veli", assignedToUsername: null, reason: null,
            createdAt: "2026-08-18T19:00:00", ...extra
        });
        setup(["GET", "/tasks/42/assignment-history", () => mockJsonResponse([
            event(1, "ACCEPTED"),
            event(2, "REJECTED", { reason: "İzindeyim" }),
            event(3, "UNASSIGNED", { reason: "Plan değişti" }),
            event(4, "REASSIGNED"),
            event(5, "OTHER")
        ])]);

        await user.click(screen.getByRole("button", { name: /Atama Geçmişi/ }));

        expect(await screen.findByText("Ali atamayı kabul etti.")).toBeInTheDocument();
        expect(screen.getByText('Ali atamayı reddetti. Mazeret: "İzindeyim"')).toBeInTheDocument();
        expect(screen.getByText("Ali atamayı kaldırdı. Neden: Plan değişti")).toBeInTheDocument();
        expect(screen.getByText("Ali görevi Veli kullanıcısına yeniden atadı.")).toBeInTheDocument();
        expect(screen.getByText("Ali işlem gerçekleştirdi.")).toBeInTheDocument();
    });

    it("shows an empty history when it cannot be loaded", async () => {
        const user = userEvent.setup();
        const log = vi.spyOn(console, "error").mockImplementation(() => {});
        setup(["GET", "/tasks/42/assignment-history", offline]);

        await user.click(screen.getByRole("button", { name: /Atama Geçmişi/ }));

        expect(await screen.findByText("Atama geçmişi bulunmuyor.")).toBeInTheDocument();
        expect(log).toHaveBeenCalled();
    });
});

describe("TaskDetailModal attachments", () => {
    it("reports a list that cannot be loaded", async () => {
        const user = userEvent.setup();
        setup(["GET", "/tasks/42/attachments", refuse]);
        await openFiles(user);

        expect(await screen.findByText("Dosyalar yüklenemedi")).toBeInTheDocument();
    });

    it("uploads an allowed file and adds it to the list", async () => {
        const user = userEvent.setup();
        const { container, fetchMock } = setup(["POST", "/tasks/42/attachments",
            () => mockJsonResponse({ id: 302, fileName: "ek.pdf", fileSize: 10, contentType: "application/pdf" })]);
        await openFiles(user);
        await screen.findByText("rapor.pdf");

        upload(container, pdf());

        expect(await screen.findByText("Dosya başarıyla yüklendi.")).toBeInTheDocument();
        expect(screen.getByText("ek.pdf")).toBeInTheDocument();
        expect(requestsTo(fetchMock, "POST", "/tasks/42/attachments")[0][1]?.body).toBeInstanceOf(FormData);
    });

    it.each([
        [pdf(10, "text/plain"), "Yalnızca PDF, JPEG, PNG ve WEBP formatları desteklenmektedir."],
        [pdf(5 * 1024 * 1024 + 1), "Dosya en fazla 5 MB olabilir."]
    ])("rejects an unsuitable file", async (chosen, message) => {
        const user = userEvent.setup();
        const { container, fetchMock } = setup();
        await openFiles(user);

        upload(container);
        upload(container, chosen);

        expect(screen.getByText(message)).toBeInTheDocument();
        expect(requestsTo(fetchMock, "POST", "/tasks/42/attachments")).toHaveLength(0);
    });

    it("reports a failed upload", async () => {
        const user = userEvent.setup();
        const { container } = setup(["POST", "/tasks/42/attachments", refuse]);
        await openFiles(user);

        upload(container, pdf());

        expect(await screen.findByText("Dosya yüklenemedi")).toBeInTheDocument();
    });

    it("deletes a file after confirmation", async () => {
        const user = userEvent.setup();
        const confirm = confirmWith(false);
        const { fetchMock } = setup(["DELETE", "/tasks/attachments/301", () => new Response(null, { status: 204 })]);
        await openFiles(user);
        await screen.findByText("rapor.pdf");

        await user.click(screen.getByRole("button", { name: "Sil" }));
        expect(requestsTo(fetchMock, "DELETE", "/tasks/attachments/301")).toHaveLength(0);
        confirm.mockReturnValue(true);
        await user.click(screen.getByRole("button", { name: "Sil" }));

        expect(await screen.findByText("Dosya başarıyla silindi.")).toBeInTheDocument();
        expect(screen.queryByText("rapor.pdf")).not.toBeInTheDocument();
    });

    it("keeps the file when deletion is refused", async () => {
        const user = userEvent.setup();
        confirmWith(true);
        setup(["DELETE", "/tasks/attachments/301", refuse]);
        await openFiles(user);

        await user.click(await screen.findByRole("button", { name: "Sil" }));

        expect(await screen.findByText("Dosya silinemedi")).toBeInTheDocument();
        expect(screen.getByText("rapor.pdf")).toBeInTheDocument();
    });

    it("downloads under the original file name", async () => {
        const user = userEvent.setup();
        let downloaded = "";
        vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) {
            downloaded = this.download;
        });
        const createUrl = vi.fn(() => "blob:test");
        const revokeUrl = vi.fn();
        Object.assign(window.URL, { createObjectURL: createUrl, revokeObjectURL: revokeUrl });
        setup(["GET", "/tasks/attachments/301/download", () => new Response("pdf")]);
        await openFiles(user);

        await user.click(await screen.findByRole("button", { name: "İndir" }));

        await waitFor(() => expect(revokeUrl).toHaveBeenCalledWith("blob:test"));
        expect(downloaded).toBe("rapor.pdf");
    });

    it("warns when a download fails", async () => {
        const user = userEvent.setup();
        const alert = vi.spyOn(window, "alert").mockImplementation(() => {});
        setup(["GET", "/tasks/attachments/301/download", refuse]);
        await openFiles(user);

        await user.click(await screen.findByRole("button", { name: "İndir" }));

        await waitFor(() => expect(alert).toHaveBeenCalledWith("Dosya indirilirken bir hata oluştu."));
    });
});
