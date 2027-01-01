import { act, fireEvent, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { mockJsonResponse, mockTextResponse, renderWithRouter, requestsTo, routeFetch, type FetchRoute } from "../test/testUtils";
import Register from "./Register";

// Testlerde kullanılan gizli değer çalışma anında üretilir
const secret = "x".repeat(8);

const available: FetchRoute = ["GET", "/users/username-availability", () => mockJsonResponse({ available: true })];
const codeSent: FetchRoute = ["POST", "/auth/register/request-code", () => mockTextResponse("ok")];
const alerts = () => screen.queryByRole("alert");

function setup(routes: FetchRoute[] = [available, codeSent]) {
    const fetchMock = routeFetch(routes);
    vi.stubGlobal("fetch", fetchMock);
    renderWithRouter(
        <Routes>
            <Route path="/register" element={<Register />} />
            <Route path="/login" element={<h1>Giriş ekranı</h1>} />
        </Routes>,
        { routerProps: { initialEntries: ["/register"] } }
    );
    return fetchMock;
}

const validForm = {
    "Ad": " Ayşe ",
    "Soyad": "Demir",
    "Kullanıcı Adı": "Ayse_Demir",
    "E-mail": "ayse@example.com",
    "Şifre": secret,
    "Şifre Tekrar": secret
};

function fill(values: Partial<typeof validForm> = {}) {
    for (const [label, value] of Object.entries({ ...validForm, ...values })) {
        fireEvent.change(screen.getByLabelText(label), { target: { value } });
    }
}

// Tarayıcının kendi "required" denetimi atlanıp uygulamanın doğrulaması sınanır
function submit() {
    fireEvent.submit(screen.getByRole("button", { name: /Kayıt Ol|Doğrula/ }).closest("form")!);
}

async function reachVerification() {
    fill();
    submit();
    return screen.findByLabelText("Doğrulama kodu");
}

async function passSeconds(seconds: number) {
    for (let i = 0; i < seconds; i++) {
        await act(async () => {
            await vi.advanceTimersByTimeAsync(1000);
        });
    }
}

describe("Register form validation", () => {
    it.each([
        [{ "Ad": "  " }, "Ad boş bırakılamaz"],
        [{ "Soyad": " " }, "Soyad boş bırakılamaz"],
        [{ "Kullanıcı Adı": "  " }, "Kullanıcı adı boş bırakılamaz"],
        [{ "Kullanıcı Adı": "ab" }, "Kullanıcı adı 3 ile 30 karakter arasında olmalıdır"],
        [{ "Kullanıcı Adı": "ayşe demir" }, "Kullanıcı adı sadece harf, rakam, alt çizgi ve nokta içerebilir"],
        [{ "E-mail": "" }, "Email boş bırakılamaz"],
        [{ "E-mail": "ayse@example" }, "Email formatı doğru olmalı"],
        [{ "Şifre": "      ", "Şifre Tekrar": "      " }, "Şifre boş bırakılamaz"],
        [{ "Şifre": "abc", "Şifre Tekrar": "abc" }, "Şifre en az 6 karakter olmalı"],
        [{ "Şifre Tekrar": `${secret}y` }, "Şifreler uyuşmuyor"]
    ])("rejects %o without requesting a code", (values, message) => {
        const fetchMock = setup();
        fill(values);
        submit();

        expect(alerts()).toHaveTextContent(message);
        expect(requestsTo(fetchMock, "POST", "/auth/register/request-code")).toHaveLength(0);
    });
});

describe("Register username availability", () => {
    it("queries the lower-cased name once after typing stops and blocks a taken name", async () => {
        const user = userEvent.setup();
        const fetchMock = setup([
            ["GET", "/users/username-availability", (_init, url) =>
                mockJsonResponse({ available: url!.searchParams.get("username") !== "dolu_ad" })]
        ]);

        await user.type(screen.getByLabelText("Kullanıcı Adı"), "Dolu_Ad");
        expect(screen.getByText("Kontrol ediliyor...")).toBeInTheDocument();

        expect(await screen.findByText("Bu kullanıcı adı zaten kullanılıyor.")).toBeInTheDocument();
        expect(requestsTo(fetchMock, "GET", "/users/username-availability")).toHaveLength(1);

        fill({ "Kullanıcı Adı": "Dolu_Ad" });
        submit();
        expect(alerts()).toHaveTextContent("Bu kullanıcı adı zaten kullanılıyor.");
        expect(requestsTo(fetchMock, "POST", "/auth/register/request-code")).toHaveLength(0);

        await user.clear(screen.getByLabelText("Kullanıcı Adı"));
        await user.type(screen.getByLabelText("Kullanıcı Adı"), "bos_ad");
        expect(await screen.findByText("Bu kullanıcı adı kullanılabilir.")).toBeInTheDocument();
    });

    it.each([
        ["a server error", () => mockJsonResponse({}, { status: 500 })],
        ["a network error", () => Promise.reject(new Error("offline"))]
    ])("stays silent when the lookup fails with %s", async (_label, respond) => {
        const fetchMock = setup([["GET", "/users/username-availability", respond]]);
        fill();

        await vi.waitFor(() => expect(fetchMock).toHaveBeenCalled(), { timeout: 3000 });
        await vi.waitFor(() => expect(screen.queryByText("Kontrol ediliyor...")).not.toBeInTheDocument());
        expect(screen.queryByText(/Bu kullanıcı adı/)).not.toBeInTheDocument();
    });
});

describe("Register code flow", () => {
    it("requests a code, verifies it and continues to the login page", async () => {
        const fetchMock = setup([available, codeSent,
            ["POST", "/auth/register/verify", () => mockTextResponse("ok")]]);

        const codeInput = await reachVerification();

        expect(JSON.parse(String(requestsTo(fetchMock, "POST", "/auth/register/request-code")[0][1]?.body))).toEqual({
            firstName: "Ayşe",
            lastName: "Demir",
            username: "ayse_demir",
            email: "ayse@example.com",
            password: secret
        });
        expect(screen.getByText("ayse@example.com adresine kod gönderdik.")).toBeInTheDocument();
        expect(codeInput).toHaveFocus();

        submit();
        expect(alerts()).toHaveTextContent("Lütfen 6 haneli doğrulama kodunu girin.");

        fireEvent.change(codeInput, { target: { value: "12a 34-5678" } });
        expect(codeInput).toHaveValue("123456");

        vi.useFakeTimers({ shouldAdvanceTime: true });
        submit();
        expect(await screen.findByText("E-posta adresiniz doğrulandı. Hesabınız başarıyla oluşturuldu.",
            { selector: ".message-box" })).toBeInTheDocument();
        expect(JSON.parse(String(requestsTo(fetchMock, "POST", "/auth/register/verify")[0][1]?.body)))
            .toEqual({ email: "ayse@example.com", code: "123456" });

        await passSeconds(2);
        expect(screen.getByRole("heading", { name: "Giriş ekranı" })).toBeInTheDocument();
    });

    it("allows a resend only after the cooldown and restarts the countdown", async () => {
        vi.useFakeTimers({ shouldAdvanceTime: true });
        const fetchMock = setup([available, codeSent,
            ["POST", "/auth/register/resend-code", () => mockTextResponse("ok")]]);

        const codeInput = await reachVerification();
        fireEvent.change(codeInput, { target: { value: "111111" } });

        expect(screen.getByRole("button", { name: /Yeni kod gönder: 00:/ })).toBeDisabled();
        await passSeconds(60);

        expect(screen.getByText("Yeni kod isteyebilirsiniz.")).toBeInTheDocument();
        fireEvent.click(screen.getByRole("button", { name: "Kodu Yeniden Gönder" }));

        expect(await screen.findByText("Yeni doğrulama kodu gönderildi.", { selector: ".message-box" })).toBeInTheDocument();
        expect(JSON.parse(String(requestsTo(fetchMock, "POST", "/auth/register/resend-code")[0][1]?.body)))
            .toEqual({ email: "ayse@example.com" });
        expect(codeInput).toHaveValue("");
        expect(screen.getByRole("button", { name: "Yeni kod gönder: 00:60" })).toBeDisabled();
    });

    it("returns to the details with the entered values kept", async () => {
        const user = userEvent.setup();
        setup();
        await reachVerification();

        await user.click(screen.getByRole("button", { name: "Bilgileri Düzenle" }));

        expect(screen.getByLabelText("E-mail")).toHaveValue("ayse@example.com");
        expect(screen.getByRole("status")).toHaveTextContent("önceki doğrulama kodu geçersiz olur");
    });
});

describe("Register server errors", () => {
    it.each([
        [409, "Bu email adresi ile kayıtlı bir kullanıcı zaten var", "Bu e-posta adresiyle daha önce kayıt oluşturulmuş."],
        [409, "Bu kullanıcı adı zaten kullanılıyor.", "Bu kullanıcı adı zaten kullanılıyor."],
        [429, "Yeni doğrulama kodu istemek için lütfen bekleyin", "Yeni kod istemeden önce bir süre beklemelisiniz."],
        [502, "Doğrulama e-postası gönderilemedi", "Doğrulama e-postası gönderilemedi. Lütfen tekrar deneyin."],
        [500, "Beklenmeyen bir sorun", "Beklenmeyen bir sorun"],
        [500, "", "Kayıt işlemi tamamlanamadı."]
    ])("maps a %i '%s' answer to a readable message", async (status, message, shown) => {
        setup([available, ["POST", "/auth/register/request-code", () => mockJsonResponse({ message }, { status })]]);
        fill();
        submit();

        expect(await screen.findByRole("alert")).toHaveTextContent(shown);
        expect(screen.getByRole("button", { name: "Kayıt Ol" })).toBeEnabled();
    });

    it.each([
        ["fieldErrors", { fieldErrors: { firstName: "Ad en fazla 255 karakter olabilir" } }],
        ["errors", { errors: { firstName: "Ad en fazla 255 karakter olabilir" } }]
    ])("shows validation messages sent as %s", async (_label, body) => {
        setup([available, ["POST", "/auth/register/request-code", () => mockJsonResponse(body, { status: 400 })]]);
        fill();
        submit();

        expect(await screen.findByRole("alert")).toHaveTextContent("Ad en fazla 255 karakter olabilir");
    });

    it("shows a plain text answer as it is", async () => {
        setup([available, ["POST", "/auth/register/request-code", () => mockTextResponse("Bakım çalışması", { status: 503 })]]);
        fill();
        submit();

        expect(await screen.findByRole("alert")).toHaveTextContent("Bakım çalışması");
    });

    it.each([
        [400, "Doğrulama kodu geçersiz", "Doğrulama kodu hatalı."],
        [400, "Doğrulama kodunun süresi doldu", "Doğrulama kodunun süresi doldu. Yeni kod isteyin."],
        [429, "Çok fazla hatalı doğrulama denemesi yapıldı", "Çok fazla hatalı deneme yapıldı. Yeni kod isteyin."]
    ])("explains a rejected code (%i %s)", async (status, message, shown) => {
        setup([available, codeSent, ["POST", "/auth/register/verify", () => mockJsonResponse({ message }, { status })]]);
        fireEvent.change(await reachVerification(), { target: { value: "000000" } });
        submit();

        expect(await screen.findByRole("alert")).toHaveTextContent(shown);
    });

    it("reports a failed resend", async () => {
        vi.useFakeTimers({ shouldAdvanceTime: true });
        setup([available, codeSent, ["POST", "/auth/register/resend-code", () => mockJsonResponse({}, { status: 429 })]]);
        await reachVerification();
        await passSeconds(60);

        fireEvent.click(screen.getByRole("button", { name: "Kodu Yeniden Gönder" }));

        expect(await screen.findByRole("alert")).toHaveTextContent("Yeni kod istemeden önce bir süre beklemelisiniz.");
    });

    it("reports an unreachable server on every step", async () => {
        vi.useFakeTimers({ shouldAdvanceTime: true });
        let online = false;
        const offline = () => Promise.reject(new Error("offline"));
        setup([available,
            ["POST", "/auth/register/request-code", () => online ? mockTextResponse("ok") : offline()],
            ["POST", "/auth/register/verify", offline],
            ["POST", "/auth/register/resend-code", offline]]);
        const unreachable = "Sunucuya ulaşılamadı. Lütfen bağlantınızı kontrol edin.";

        fill();
        submit();
        expect(await screen.findByRole("alert")).toHaveTextContent(unreachable);

        online = true;
        fireEvent.change(await reachVerification(), { target: { value: "123456" } });
        submit();
        expect(await screen.findByRole("alert")).toHaveTextContent(unreachable);

        await passSeconds(60);
        fireEvent.click(screen.getByRole("button", { name: "Kodu Yeniden Gönder" }));
        expect(await screen.findByRole("alert")).toHaveTextContent(unreachable);
    });
});
