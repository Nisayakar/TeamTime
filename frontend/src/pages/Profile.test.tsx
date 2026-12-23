import { fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { mockJsonResponse, mockTextResponse, renderWithProviders, profile } from "../test/testUtils";
import Profile from "./Profile";

describe("Profile", () => {
    it("loads profile data and updates localStorage after a successful profile update", async () => {
        const user = userEvent.setup();
        localStorage.setItem("token", "token");
        // Kullanıcı adı yazılınca 400 ms sonra username-availability isteği de gider; yavaş makinede
        // bu istek sıralı mock cevabını tüketmesin diye cevaplar istek türüne göre verilir.
        const fetchMock = vi.fn<typeof fetch>((input, init) => {
            if (String(input).includes("/users/username-availability")) {
                return Promise.resolve(mockJsonResponse({ available: true }));
            }
            if (init?.method === "PUT") {
                return Promise.resolve(mockJsonResponse(profile("Ayşe Nur", "Demir", "ayse@example.com", "aysenur123")));
            }
            return Promise.resolve(mockJsonResponse(profile("Ayşe", "Demir", "ayse@example.com", "aysedemir")));
        });
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        expect(await screen.findByDisplayValue("Ayşe")).toBeInTheDocument();
        await user.clear(screen.getByLabelText("Ad"));
        await user.type(screen.getByLabelText("Ad"), "Ayşe Nur");
        await user.clear(screen.getByLabelText("Kullanıcı Adı"));
        await user.type(screen.getByLabelText("Kullanıcı Adı"), "aysenur123");
        await user.click(screen.getByRole("button", { name: "Profili Güncelle" }));

        await waitFor(() => expect(fetchMock.mock.calls.filter(([, init]) => init?.method === "PUT")).toHaveLength(1));
        const [, requestInit] = fetchMock.mock.calls.find(([, init]) => init?.method === "PUT")!;
        expect(JSON.parse(String(requestInit?.body))).toEqual({
            name: "Ayşe Nur",
            surname: "Demir",
            username: "aysenur123"
        });
        expect(localStorage.getItem("user")).toBe(JSON.stringify(profile("Ayşe Nur", "Demir", "ayse@example.com", "aysenur123")));
    });

    it("shows duplicate email errors safely", async () => {
        const user = userEvent.setup();
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()))
            .mockResolvedValueOnce(mockJsonResponse({ message: "Bu email adresi ile kayıtlı bir kullanıcı zaten var" }, { status: 409 }));
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        await screen.findByDisplayValue("Ayşe");
        await user.clear(screen.getByLabelText("Ad"));
        await user.type(screen.getByLabelText("Ad"), "Ayşe Yeni");
        await user.click(screen.getByRole("button", { name: "Profili Güncelle" }));

        expect(await screen.findByText("Bu email adresi ile kayıtlı bir kullanıcı zaten var")).toBeInTheDocument();
        expect(screen.queryByText("[object Object]")).not.toBeInTheDocument();
    });

    it("sends old and new password, handles mismatch, wrong old password, and does not store raw passwords", async () => {
        const user = userEvent.setup();
        localStorage.setItem("user", JSON.stringify(profile()));
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()))
            .mockResolvedValueOnce(mockJsonResponse({ message: "Eski şifre hatalı" }, { status: 400 }))
            .mockResolvedValueOnce(mockTextResponse("Şifre başarıyla güncellendi"));
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        await screen.findByDisplayValue("Ayşe");
        await user.click(screen.getByRole("button", { name: /Şifre Değiştir/i }));
        
        // Mismatch check
        await user.type(screen.getByLabelText("Eski Şifre"), "wrong-old");
        await user.type(screen.getByLabelText("Yeni Şifre"), "new-secret");
        await user.type(screen.getByLabelText("Yeni Şifre Tekrar"), "mismatch-secret");
        await user.click(screen.getByRole("button", { name: "Şifreyi Güncelle" }));

        expect(await screen.findByText("Yeni şifreler eşleşmiyor.")).toBeInTheDocument();
        expect(fetchMock).toHaveBeenCalledTimes(1); // Profile GET only

        // Wrong old password check
        await user.clear(screen.getByLabelText("Yeni Şifre Tekrar"));
        await user.type(screen.getByLabelText("Yeni Şifre Tekrar"), "new-secret");
        await user.click(screen.getByRole("button", { name: "Şifreyi Güncelle" }));

        expect(await screen.findByText("Eski şifre hatalı")).toBeInTheDocument();
        expect(JSON.parse(String(fetchMock.mock.calls[1][1]?.body))).toEqual({
            oldPassword: "wrong-old",
            newPassword: "new-secret"
        });

        // Successful update
        await user.clear(screen.getByLabelText("Eski Şifre"));
        await user.clear(screen.getByLabelText("Yeni Şifre"));
        await user.clear(screen.getByLabelText("Yeni Şifre Tekrar"));
        await user.type(screen.getByLabelText("Eski Şifre"), "old-secret");
        await user.type(screen.getByLabelText("Yeni Şifre"), "new-secret");
        await user.type(screen.getByLabelText("Yeni Şifre Tekrar"), "new-secret");
        await user.click(screen.getByRole("button", { name: "Şifreyi Güncelle" }));

        await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3));
        expect(localStorage.getItem("user")).not.toContain("old-secret");
        expect(localStorage.getItem("user")).not.toContain("new-secret");
        expect(localStorage.getItem("token") ?? "").not.toContain("new-secret");
    });

    it("disables submit while profile update is saving", async () => {
        const user = userEvent.setup();
        let resolveUpdate: (response: Response) => void = () => undefined;
        const updatePromise = new Promise<Response>(resolve => {
            resolveUpdate = resolve;
        });
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()))
            .mockReturnValueOnce(updatePromise);
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        await screen.findByDisplayValue("Ayşe");
        await user.clear(screen.getByLabelText("Kullanıcı Adı"));
        await user.type(screen.getByLabelText("Kullanıcı Adı"), "aysenew");
        await user.click(screen.getByRole("button", { name: "Profili Güncelle" }));

        expect(screen.getByRole("button", { name: "Güncelleniyor..." })).toBeDisabled();

        resolveUpdate(mockJsonResponse(profile()));
        expect(await screen.findByRole("button", { name: "Profili Güncelle" })).toBeEnabled();
    });

    it("opens the account deletion modal without calling native confirm or delete immediately", async () => {
        const user = userEvent.setup();
        localStorage.setItem("token", "token");
        localStorage.setItem("user", JSON.stringify(profile()));
        const confirmSpy = vi.spyOn(window, "confirm");
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()));
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        expect(await screen.findByRole("heading", { name: "Kişisel Bilgiler" })).toBeInTheDocument();
        await user.click(screen.getByRole("button", { name: /Tema Ayarları/i }));
        expect(await screen.findByRole("button", { name: /Açık Tema/i })).toBeInTheDocument();
        
        const deleteTabButtons = screen.getAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(deleteTabButtons[0]);
        const contentDeleteBtns = await screen.findAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(contentDeleteBtns[1]);

        expect(screen.getByRole("dialog", { name: "Hesabınızı silmek istediğinizden emin misiniz?" })).toBeInTheDocument();
        expect(screen.getByText("Bu işlem geri alınamaz. Hesabınız ve hesabınıza bağlı veriler kalıcı olarak silinecektir.")).toBeInTheDocument();
        expect(fetchMock).toHaveBeenCalledTimes(1);
        expect(confirmSpy).not.toHaveBeenCalled();
    });

    it("closes the account deletion modal on cancel without sending a delete request", async () => {
        const user = userEvent.setup();
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()));
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        await screen.findByDisplayValue("Ayşe");
        const deleteTabButtons = screen.getAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(deleteTabButtons[0]);
        const contentDeleteBtns = await screen.findAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(contentDeleteBtns[1]);
        await user.click(screen.getByRole("button", { name: "İptal" }));

        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
        expect(fetchMock).toHaveBeenCalledTimes(1);
    });

    it("sends the existing delete request after modal confirmation and clears auth on success", async () => {
        const user = userEvent.setup();
        localStorage.setItem("token", "token");
        localStorage.setItem("user", JSON.stringify(profile()));
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()))
            .mockResolvedValueOnce(mockTextResponse("Hesap başarıyla silindi"));
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        await screen.findByDisplayValue("Ayşe");
        const deleteTabButtons = screen.getAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(deleteTabButtons[0]);
        const contentDeleteBtns = await screen.findAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(contentDeleteBtns[1]);
        await user.click(screen.getByRole("button", { name: "Hesabımı Kalıcı Olarak Sil" }));

        await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
        expect(fetchMock.mock.calls[1][0]).toContain("/profile");
        expect(fetchMock.mock.calls[1][1]?.method).toBe("DELETE");
        expect(localStorage.getItem("token")).toBeNull();
        expect(localStorage.getItem("user")).toBeNull();
        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    it("blocks duplicate account deletion confirmation while loading", async () => {
        const user = userEvent.setup();
        let resolveDelete: (response: Response) => void = () => undefined;
        const deletePromise = new Promise<Response>(resolve => {
            resolveDelete = resolve;
        });
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()))
            .mockReturnValueOnce(deletePromise);
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        await screen.findByDisplayValue("Ayşe");
        const deleteTabButtons = screen.getAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(deleteTabButtons[0]);
        const contentDeleteBtns = await screen.findAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(contentDeleteBtns[1]);
        await user.click(screen.getByRole("button", { name: "Hesabımı Kalıcı Olarak Sil" }));

        expect(screen.getByRole("button", { name: "Hesabımı Kalıcı Olarak Sil..." })).toBeDisabled();
        expect(screen.getByRole("button", { name: "İptal" })).toBeDisabled();

        await user.click(screen.getByRole("button", { name: "Hesabımı Kalıcı Olarak Sil..." }));
        fireEvent.keyDown(document, { key: "Escape" });
        fireEvent.mouseDown(screen.getByRole("dialog", { name: "Hesabınızı silmek istediğinizden emin misiniz?" }).parentElement as HTMLElement);

        expect(screen.getByRole("dialog", { name: "Hesabınızı silmek istediğinizden emin misiniz?" })).toBeInTheDocument();
        expect(fetchMock).toHaveBeenCalledTimes(2);

        resolveDelete(mockTextResponse("Hesap başarıyla silindi"));
        await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    });

    it("keeps the deletion modal open after an error and shows the parsed toast message", async () => {
        const user = userEvent.setup();
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(mockJsonResponse(profile()))
            .mockResolvedValueOnce(mockJsonResponse({ message: "Hesap silinemedi" }, { status: 400 }));
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);

        await screen.findByDisplayValue("Ayşe");
        const deleteTabButtons = screen.getAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(deleteTabButtons[0]);
        const contentDeleteBtns = await screen.findAllByRole("button", { name: /Hesabı Sil/i });
        await user.click(contentDeleteBtns[1]);
        await user.click(screen.getByRole("button", { name: "Hesabımı Kalıcı Olarak Sil" }));

        expect(await screen.findByText("Hesap silinemedi")).toBeInTheDocument();
        expect(screen.getByRole("dialog", { name: "Hesabınızı silmek istediğinizden emin misiniz?" })).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Hesabımı Kalıcı Olarak Sil" })).toBeEnabled();
        expect(screen.queryByText("[object Object]")).not.toBeInTheDocument();
    });

    it("does not send API request when profile is updated without any changes", async () => {
        const user = userEvent.setup();
        const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(mockJsonResponse(profile("Ayşe", "Demir", "ayse@example.com", "aysedemir")));
        vi.stubGlobal("fetch", fetchMock);

        renderWithProviders(<Profile />);
        await screen.findByDisplayValue("Ayşe");

        // Click update without changing anything
        await user.click(screen.getByRole("button", { name: "Profili Güncelle" }));

        // It should show info message
        expect(await screen.findByText("Değişiklik yapılmadı.")).toBeInTheDocument();

        // fetchMock should only have been called once for the initial load, NOT for the PUT request
        expect(fetchMock).toHaveBeenCalledTimes(1);
    });
});


