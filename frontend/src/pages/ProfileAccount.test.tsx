import { isAuthenticated } from "../api";
import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { testSimulateRemoteEvent } from "../sync";
import { mockJsonResponse, profile, renderWithProviders, requestsTo, routeFetch, type FetchRoute, signIn } from "../test/testUtils";
import Profile from "./Profile";

const avatarPath = "/api/media/profile-images/a.png";
const withAvatar = profile("Ayşe", "Demir", "ayse@example.com", "aysedemir", avatarPath);
const offline = () => Promise.reject(new Error("Bağlantı koptu"));
const refuse = (message: string) => () => mockJsonResponse({ message }, { status: 400 });
const load = (data = profile()): FetchRoute => ["GET", "/profile", () => mockJsonResponse(data)];

function setup(...routes: FetchRoute[]) {
    const fetchMock = routeFetch([...routes, load()]);
    vi.stubGlobal("fetch", fetchMock);
    const view = renderWithProviders(
        <Routes>
            <Route path="/profile" element={<Profile />} />
            <Route path="/forbidden" element={<h1>Yetkisiz</h1>} />
            <Route path="/login" element={<h1>Giriş ekranı</h1>} />
        </Routes>,
        { routerProps: { initialEntries: ["/profile"] } }
    );
    return { fetchMock, ...view };
}

const loaded = () => screen.findByDisplayValue("Ayşe");
const image = (type = "image/png", size = 10) => new File([new Uint8Array(size)], "foto", { type });
const chooseFile = (container: HTMLElement, file: File) =>
    fireEvent.change(container.querySelector('input[type="file"]')!, { target: { files: [file] } });

beforeEach(() => {
    signIn();
});

describe("Profile photo", () => {
    it("uploads a picture as multipart data and shows it", async () => {
        const { fetchMock, container } = setup(["POST", "/profile/avatar", () => mockJsonResponse(withAvatar)]);
        await loaded();
        expect(screen.queryByRole("img", { name: "Profil" })).not.toBeInTheDocument();

        chooseFile(container, image());

        expect(await screen.findByText("Profil fotoğrafı güncellendi.")).toBeInTheDocument();
        expect(screen.getByRole("img", { name: "Profil" })).toHaveAttribute("src", expect.stringContaining(avatarPath));
        const body = requestsTo(fetchMock, "POST", "/profile/avatar")[0][1]?.body as FormData;
        expect((body.get("file") as File).type).toBe("image/png");
        expect(localStorage.getItem("user")).toContain(avatarPath);
    });

    it("opens the file picker from the photo", async () => {
        const user = userEvent.setup();
        const { container } = setup();
        await loaded();
        const click = vi.spyOn(container.querySelector<HTMLInputElement>('input[type="file"]')!, "click");

        await user.click(container.querySelector(".avatar-overlay")!);

        expect(click).toHaveBeenCalled();
    });

    it.each([
        [image("image/png", 5 * 1024 * 1024 + 1), "Dosya boyutu 5MB'dan küçük olmalıdır."],
        [image("image/gif"), "Sadece JPEG, PNG ve WEBP formatları desteklenmektedir."]
    ])("rejects an unsuitable file without uploading it", async (file, message) => {
        const { fetchMock, container } = setup();
        await loaded();

        chooseFile(container, file);

        expect(screen.getByText(message)).toBeInTheDocument();
        expect(requestsTo(fetchMock, "POST", "/profile/avatar")).toHaveLength(0);
    });

    it("ignores a cancelled file selection", async () => {
        const { fetchMock, container } = setup();
        await loaded();

        fireEvent.change(container.querySelector('input[type="file"]')!, { target: { files: [] } });

        expect(fetchMock).toHaveBeenCalledTimes(1);
    });

    it("shows why an upload was refused", async () => {
        const { container } = setup(["POST", "/profile/avatar", refuse("Dosya içeriği resim değil")]);
        await loaded();

        chooseFile(container, image());

        expect(await screen.findByText("Dosya içeriği resim değil")).toBeInTheDocument();
    });

    it("removes the picture after confirmation", async () => {
        const user = userEvent.setup();
        setup(["DELETE", "/profile/avatar", () => mockJsonResponse(profile())], load(withAvatar));
        await loaded();

        await user.click(screen.getByRole("button", { name: "Fotoğrafı Kaldır" }));
        await user.click(screen.getByRole("button", { name: "Kaldır" }));

        expect(await screen.findByText("Profil fotoğrafı kaldırıldı.")).toBeInTheDocument();
        expect(screen.queryByRole("img", { name: "Profil" })).not.toBeInTheDocument();
        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    it("keeps the picture when removal fails or is cancelled", async () => {
        const user = userEvent.setup();
        const { fetchMock } = setup(["DELETE", "/profile/avatar", refuse("Şu anda kaldırılamıyor")], load(withAvatar));
        await loaded();

        await user.click(screen.getByRole("button", { name: "Fotoğrafı Kaldır" }));
        await user.click(screen.getByRole("button", { name: "İptal" }));
        expect(requestsTo(fetchMock, "DELETE", "/profile/avatar")).toHaveLength(0);

        await user.click(screen.getByRole("button", { name: "Fotoğrafı Kaldır" }));
        await user.click(screen.getByRole("button", { name: "Kaldır" }));

        expect(await screen.findByText("Şu anda kaldırılamıyor")).toBeInTheDocument();
        expect(screen.getByRole("img", { name: "Profil" })).toBeInTheDocument();
    });

    it("falls back to initials when the picture cannot be loaded", async () => {
        setup(load(withAvatar));
        await loaded();

        fireEvent.error(screen.getByRole("img", { name: "Profil" }));

        expect(screen.getByText("AD")).toBeInTheDocument();
    });
});

describe("Profile e-mail change", () => {
    const requestOk: FetchRoute = ["POST", "/profile/email/request-code", () => new Response("ok")];
    const newEmail = () => screen.getByPlaceholderText("yeni@email.com");
    const codeInput = () => screen.getByPlaceholderText("000000");
    const click = (name: string) => fireEvent.click(screen.getByRole("button", { name }));

    async function openPanel() {
        await loaded();
        click("E-posta Adresini Değiştir");
    }

    async function requestCode() {
        await openPanel();
        fireEvent.change(newEmail(), { target: { value: " yeni@example.com " } });
        click("Kod Gönder");
        await screen.findByText("Doğrulama kodu yeni e-posta adresinize gönderildi.");
    }

    async function passCooldown() {
        for (let i = 0; i < 60; i++) {
            await act(async () => {
                await vi.advanceTimersByTimeAsync(1000);
            });
        }
    }

    it.each([
        ["", "Yeni e-posta adresi boş bırakılamaz."],
        ["yanlis", "Email formatı doğru olmalı."],
        ["AYSE@example.com", "Mevcut e-posta adresinizden farklı bir e-posta girin."]
    ])("validates '%s' before asking for a code", async (value, message) => {
        const { fetchMock } = setup();
        await openPanel();

        fireEvent.change(newEmail(), { target: { value } });
        click("Kod Gönder");

        expect(screen.getByText(message)).toBeInTheDocument();
        expect(fetchMock).toHaveBeenCalledTimes(1);
    });

    it("sends a code and applies the new address once verified", async () => {
        const updated = profile("Ayşe", "Demir", "yeni@example.com");
        const { fetchMock } = setup(requestOk, ["POST", "/profile/email/verify", () => mockJsonResponse(updated)]);
        await requestCode();
        expect(codeInput()).toHaveFocus();

        click("Doğrula ve Değiştir");
        expect(screen.getByText("Lütfen 6 haneli doğrulama kodunu girin.")).toBeInTheDocument();

        fireEvent.change(codeInput(), { target: { value: "65 43-21x9" } });
        expect(codeInput()).toHaveValue("654321");
        click("Doğrula ve Değiştir");

        expect(await screen.findByText("E-posta adresiniz güncellendi.")).toBeInTheDocument();
        expect(screen.getByDisplayValue("yeni@example.com")).toBeInTheDocument();
        expect(JSON.parse(String(requestsTo(fetchMock, "POST", "/profile/email/verify")[0][1]?.body)))
            .toEqual({ email: "yeni@example.com", code: "654321" });
        expect(localStorage.getItem("user")).toContain("yeni@example.com");
    });

    it("keeps the old address when the code is refused", async () => {
        setup(requestOk, ["POST", "/profile/email/verify", refuse("Doğrulama kodu geçersiz")]);
        await requestCode();

        fireEvent.change(codeInput(), { target: { value: "000000" } });
        click("Doğrula ve Değiştir");

        expect(await screen.findByText("Doğrulama kodu geçersiz")).toBeInTheDocument();
        expect(screen.getByDisplayValue("ayse@example.com")).toBeInTheDocument();
        click("İptal");
        expect(screen.getByRole("button", { name: "E-posta Adresini Değiştir" })).toBeInTheDocument();
    });

    it("shows why a code could not be sent", async () => {
        setup(["POST", "/profile/email/request-code", refuse("Bu adres kullanımda")]);
        await openPanel();

        fireEvent.change(newEmail(), { target: { value: "dolu@example.com" } });
        click("Kod Gönder");

        expect(await screen.findByText("Bu adres kullanımda")).toBeInTheDocument();
        expect(newEmail()).toHaveValue("dolu@example.com");
    });

    it.each([
        ["succeeds", () => new Response("ok"), "Yeni doğrulama kodu gönderildi."],
        ["fails", refuse("Lütfen bekleyin"), "Lütfen bekleyin"]
    ])("allows a resend after the cooldown which %s", async (_label, respond, message) => {
        vi.useFakeTimers({ shouldAdvanceTime: true });
        setup(requestOk, ["POST", "/profile/email/resend-code", respond]);
        await requestCode();
        expect(screen.getByRole("button", { name: "Kodu Yeniden Gönder" })).toBeDisabled();

        await passCooldown();
        expect(screen.getByText("Yeni kod isteyin")).toBeInTheDocument();
        click("Kodu Yeniden Gönder");

        expect(await screen.findByText(message)).toBeInTheDocument();
    });
});

describe("Profile form, password and account", () => {
    it.each([
        ["Ad", " ", "Ad ve soyad alanları boş bırakılamaz."],
        ["Kullanıcı Adı", " ", "Kullanıcı adı boş bırakılamaz."]
    ])("does not save an empty %s", async (label, value, message) => {
        const { fetchMock } = setup(["GET", "/users/username-availability", () => mockJsonResponse({ available: true })]);
        await loaded();

        fireEvent.change(screen.getByLabelText(label), { target: { value } });
        fireEvent.click(screen.getByRole("button", { name: "Profili Güncelle" }));

        expect(screen.getByText(message)).toBeInTheDocument();
        expect(requestsTo(fetchMock, "PUT", "/profile")).toHaveLength(0);
    });

    it("reports availability of a new username and blocks a taken one", async () => {
        const { fetchMock } = setup(["GET", "/users/username-availability", (_init, url) =>
            mockJsonResponse({ available: url!.searchParams.get("username") === "bos" })]);
        await loaded();
        const input = screen.getByLabelText("Kullanıcı Adı");

        fireEvent.change(input, { target: { value: "bos" } });
        expect(await screen.findByText("Bu kullanıcı adı kullanılabilir.")).toBeInTheDocument();

        fireEvent.change(input, { target: { value: "dolu" } });
        expect(await screen.findByText("Bu kullanıcı adı zaten kullanılıyor.")).toBeInTheDocument();
        fireEvent.click(screen.getByRole("button", { name: "Profili Güncelle" }));

        expect(screen.getAllByText("Bu kullanıcı adı zaten kullanılıyor.")).toHaveLength(2);
        expect(requestsTo(fetchMock, "PUT", "/profile")).toHaveLength(0);
    });

    it.each([
        [{}, "Eski şifre ve yeni şifre alanları boş bırakılamaz."],
        [{ "Eski Şifre": "a", "Yeni Şifre": "b" }, "Yeni şifre tekrar alanı zorunludur."]
    ])("requires all password fields (%o)", async (values, message) => {
        const { fetchMock } = setup();
        await loaded();
        fireEvent.click(screen.getByRole("button", { name: /Şifre Değiştir/ }));

        for (const [label, value] of Object.entries(values)) {
            fireEvent.change(screen.getByLabelText(label), { target: { value } });
        }
        fireEvent.click(screen.getByRole("button", { name: "Şifreyi Güncelle" }));

        expect(screen.getByText(message)).toBeInTheDocument();
        expect(fetchMock).toHaveBeenCalledTimes(1);
    });

    it("shows the server reason and stays signed in when account deletion is refused", async () => {
        const user = userEvent.setup();
        const reason = "Sistemdeki son yönetici hesabını silemez. Önce başka bir kullanıcıyı yönetici yapın.";
        setup(["DELETE", "/profile", () => mockJsonResponse({ message: reason }, { status: 409 })]);
        await loaded();

        await user.click(screen.getByRole("button", { name: /Hesabı Sil/ }));
        await user.click(screen.getAllByRole("button", { name: /Hesabı Sil/ })[1]);
        await user.click(screen.getByRole("button", { name: "Hesabımı Kalıcı Olarak Sil" }));

        expect(await within(screen.getByRole("dialog")).findByRole("alert")).toHaveTextContent(reason);
        expect(isAuthenticated()).toBe(true);
        expect(screen.queryByRole("heading", { name: "Giriş ekranı" })).not.toBeInTheDocument();
    });

    it("switches the theme, including following the system", async () => {
        const user = userEvent.setup();
        vi.stubGlobal("matchMedia", vi.fn(() => ({
            matches: true, addEventListener: vi.fn(), removeEventListener: vi.fn()
        })));
        setup();
        await loaded();
        await user.click(screen.getByRole("button", { name: /Tema Ayarları/ }));
        const theme = () => document.documentElement.getAttribute("data-theme");

        await user.click(screen.getByRole("button", { name: /Koyu Tema/ }));
        expect(theme()).toBe("dark");
        await user.click(screen.getByRole("button", { name: /Açık Tema/ }));
        expect(theme()).toBe("light");
        await user.click(screen.getByText("Sistem Teması"));
        expect(localStorage.getItem("theme")).toBe("system");
        expect(theme()).toBe("dark");
        await user.click(screen.getByText("Sistem Teması"));
        expect(localStorage.getItem("theme")).toBe("dark");
    });

    it("takes over changes from another tab without overwriting what is being typed", async () => {
        let current = profile();
        setup(["GET", "/profile", () => mockJsonResponse(current)]);
        await loaded();
        fireEvent.change(screen.getByLabelText("Soyad"), { target: { value: "Yazılıyor" } });

        current = profile("Fatma", "Kaya", "fatma@example.com", "fatma", avatarPath);
        act(() => testSimulateRemoteEvent({ type: "USER_UPDATED" }));

        expect(await screen.findByDisplayValue("Fatma")).toBeInTheDocument();
        expect(screen.getByLabelText("Soyad")).toHaveValue("Yazılıyor");
        expect(screen.getByDisplayValue("fatma@example.com")).toBeInTheDocument();
        expect(screen.getByRole("img", { name: "Profil" })).toBeInTheDocument();
    });

    it("redirects when the profile is forbidden", async () => {
        setup(["GET", "/profile", () => mockJsonResponse({}, { status: 403 })]);

        expect(await screen.findByRole("heading", { name: "Yetkisiz" })).toBeInTheDocument();
    });

    it("reports a profile that cannot be loaded", async () => {
        setup(["GET", "/profile", offline]);

        await waitFor(() => expect(screen.getByText("Bağlantı koptu")).toBeInTheDocument());
    });
});
