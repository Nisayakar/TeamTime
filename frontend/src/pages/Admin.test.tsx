import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import Admin from "./Admin";
import { mockJsonResponse, renderWithProviders } from "../test/testUtils";
import type { AdminUser } from "../types/admin";

const STATS = { userCount: 12, blockedUserCount: 3, teamCount: 4, projectCount: 7, taskCount: 25 };

function adminUser(id: number, username: string, overrides: Partial<AdminUser> = {}): AdminUser {
    return {
        id,
        name: `Ad${id}`,
        surname: `Soyad${id}`,
        username,
        email: `${username}@example.com`,
        systemRole: "USER",
        blocked: false,
        ...overrides
    };
}

function page<T>(content: T[], overrides: Partial<{ page: number; totalPages: number; totalElements: number }> = {}) {
    return {
        content,
        page: overrides.page ?? 0,
        size: 10,
        totalElements: overrides.totalElements ?? content.length,
        totalPages: overrides.totalPages ?? 1,
        last: true
    };
}

type Handlers = Partial<Record<string, (url: string, init?: RequestInit) => Response>>;

function stubApi(handlers: Handlers = {}) {
    const users = page([
        adminUser(1, "yonetici", { systemRole: "ADMIN" }),
        adminUser(2, "ayse"),
        adminUser(3, "engelli", { blocked: true })
    ]);

    const fetchMock = vi.fn<typeof fetch>((input, init) => {
        const url = String(input);
        const key = Object.keys(handlers).find(pattern => url.includes(pattern));

        if (key) {
            return Promise.resolve(handlers[key]!(url, init));
        }
        if (url.includes("/admin/stats")) {
            return Promise.resolve(mockJsonResponse(STATS));
        }
        if (url.includes("/admin/users?")) {
            return Promise.resolve(mockJsonResponse(users));
        }
        if (url.includes("/admin/teams")) {
            return Promise.resolve(mockJsonResponse(page([
                { id: 5, name: "Çekirdek Takım", createdDate: "2026-03-05T10:00:00", ownerId: 2, ownerName: "Ad2 Soyad2", ownerUsername: "ayse", memberCount: 3, projectCount: 2 }
            ])));
        }
        return Promise.resolve(mockJsonResponse({}));
    });

    vi.stubGlobal("fetch", fetchMock);
    return fetchMock;
}

function loginAsAdmin() {
    localStorage.setItem("token", "jwt-token");
    localStorage.setItem("user", JSON.stringify({ id: 1, name: "Ad1", surname: "Soyad1", email: "yonetici@example.com", systemRole: "ADMIN" }));
}

function putCalls(fetchMock: ReturnType<typeof stubApi>) {
    return fetchMock.mock.calls.filter(([, init]) => init?.method === "PUT");
}

describe("Admin sayfası", () => {
    it("istatistik kartlarını gösterir", async () => {
        loginAsAdmin();
        stubApi();

        renderWithProviders(<Admin />);

        const kullanici = (await screen.findByText("Kullanıcı", { selector: "span.dashboard-v2-status-main-lbl" })).parentElement!;
        expect(within(kullanici).getByText("12")).toBeInTheDocument();
        const engelli = screen.getByText("Engelli Kullanıcı").parentElement!;
        expect(within(engelli).getByText("3")).toBeInTheDocument();
        expect(within(screen.getByText("Takım", { selector: "span.dashboard-v2-status-main-lbl" }).parentElement!).getByText("4")).toBeInTheDocument();
        expect(within(screen.getByText("Proje").parentElement!).getByText("7")).toBeInTheDocument();
        expect(within(screen.getByText("Görev").parentElement!).getByText("25")).toBeInTheDocument();
    });

    it("kullanıcı listesini rol ve durum rozetleriyle gösterir", async () => {
        loginAsAdmin();
        stubApi();

        renderWithProviders(<Admin />);

        const satir = await screen.findByTestId("admin-user-row-ayse");
        expect(within(satir).getByText("Ad2 Soyad2")).toBeInTheDocument();
        expect(within(satir).getByText("@ayse")).toBeInTheDocument();
        expect(within(satir).getByText("ayse@example.com")).toBeInTheDocument();
        expect(within(satir).getByText("Kullanıcı")).toBeInTheDocument();
        expect(within(satir).getByText("Aktif")).toBeInTheDocument();
        expect(within(screen.getByTestId("admin-user-row-yonetici")).getByText("Yönetici")).toBeInTheDocument();
        expect(within(screen.getByTestId("admin-user-row-engelli")).getByText("Engelli")).toBeInTheDocument();
    });

    it("arama kutusuna yazılan metni backend'e gönderir ve sayfayı başa alır", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        const fetchMock = stubApi();

        renderWithProviders(<Admin />);
        await screen.findByTestId("admin-user-row-ayse");
        await user.type(screen.getByRole("searchbox", { name: "Kullanıcı ara" }), "ayse");

        await waitFor(() => {
            const urls = fetchMock.mock.calls.map(([input]) => String(input));
            expect(urls.some(url => url.includes("/admin/users?") && url.includes("search=ayse") && url.includes("page=0"))).toBe(true);
        });
    });

    it("sonraki sayfa butonu bir sonraki sayfayı ister", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        const fetchMock = stubApi({
            "/admin/users?": () => mockJsonResponse(page([adminUser(2, "ayse")], { totalPages: 3, totalElements: 25 }))
        });

        renderWithProviders(<Admin />);
        await screen.findByTestId("admin-user-row-ayse");
        await user.click(screen.getByRole("button", { name: "Sonraki" }));

        await waitFor(() => {
            const urls = fetchMock.mock.calls.map(([input]) => String(input));
            expect(urls.some(url => url.includes("/admin/users?") && url.includes("page=1"))).toBe(true);
        });
    });

    it("engelle butonu önce onay ister, onaylanınca API'yi çağırır ve toast gösterir", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        const fetchMock = stubApi({
            "/admin/users/2/block": () => mockJsonResponse(adminUser(2, "ayse", { blocked: true }))
        });

        renderWithProviders(<Admin />);
        const satir = await screen.findByTestId("admin-user-row-ayse");
        await user.click(within(satir).getByRole("button", { name: "Engelle" }));

        // Onay verilmeden istek gitmez
        expect(putCalls(fetchMock)).toHaveLength(0);
        const dialog = await screen.findByRole("dialog");
        expect(within(dialog).getByText(/engellenecek/)).toBeInTheDocument();

        await user.click(within(dialog).getByRole("button", { name: "Engelle" }));

        await waitFor(() => expect(putCalls(fetchMock)).toHaveLength(1));
        expect(String(putCalls(fetchMock)[0][0])).toContain("/admin/users/2/block");
        expect(await screen.findByText("Ad2 Soyad2 engellendi.")).toBeInTheDocument();
        expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    it("onay penceresinde vazgeçilirse API çağrılmaz", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        const fetchMock = stubApi();

        renderWithProviders(<Admin />);
        const satir = await screen.findByTestId("admin-user-row-ayse");
        await user.click(within(satir).getByRole("button", { name: "Engelle" }));
        await user.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "İptal" }));

        expect(putCalls(fetchMock)).toHaveLength(0);
    });

    it("engelli kullanıcı için Engeli Kaldır butonu unblock uç noktasını çağırır", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        const fetchMock = stubApi({
            "/admin/users/3/unblock": () => mockJsonResponse(adminUser(3, "engelli"))
        });

        renderWithProviders(<Admin />);
        const satir = await screen.findByTestId("admin-user-row-engelli");
        await user.click(within(satir).getByRole("button", { name: "Engeli Kaldır" }));
        await user.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Engeli Kaldır" }));

        await waitFor(() => expect(putCalls(fetchMock)).toHaveLength(1));
        expect(String(putCalls(fetchMock)[0][0])).toContain("/admin/users/3/unblock");
    });

    it("Yönetici Yap rol değişikliğini onaydan sonra gövdesiyle gönderir", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        const fetchMock = stubApi({
            "/admin/users/2/role": () => mockJsonResponse(adminUser(2, "ayse", { systemRole: "ADMIN" }))
        });

        renderWithProviders(<Admin />);
        const satir = await screen.findByTestId("admin-user-row-ayse");
        await user.click(within(satir).getByRole("button", { name: "Yönetici Yap" }));
        await user.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Yönetici Yap" }));

        await waitFor(() => expect(putCalls(fetchMock)).toHaveLength(1));
        const [url, init] = putCalls(fetchMock)[0];
        expect(String(url)).toContain("/admin/users/2/role");
        expect(JSON.parse(String(init?.body))).toEqual({ role: "ADMIN" });
    });

    it("kendi satırında Engelle ve Yöneticilikten Al butonları pasiftir", async () => {
        loginAsAdmin();
        stubApi();

        renderWithProviders(<Admin />);
        const kendisi = await screen.findByTestId("admin-user-row-yonetici");

        expect(within(kendisi).getByRole("button", { name: "Engelle" })).toBeDisabled();
        expect(within(kendisi).getByRole("button", { name: "Yöneticilikten Al" })).toBeDisabled();
        // Başka kullanıcının satırında butonlar aktif
        expect(within(screen.getByTestId("admin-user-row-ayse")).getByRole("button", { name: "Engelle" })).toBeEnabled();
    });

    it("backend'in 409 mesajını onay penceresinde gösterir ve pencereyi açık tutar", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        stubApi({
            "/admin/users/2/role": () => mockJsonResponse(
                { status: 409, error: "Conflict", message: "Son yönetici USER yapılamaz; sistemde en az bir yönetici kalmalıdır." },
                { status: 409 }
            )
        });

        renderWithProviders(<Admin />);
        const satir = await screen.findByTestId("admin-user-row-ayse");
        await user.click(within(satir).getByRole("button", { name: "Yönetici Yap" }));
        const dialog = await screen.findByRole("dialog");
        await user.click(within(dialog).getByRole("button", { name: "Yönetici Yap" }));

        expect(await within(dialog).findByText(/Son yönetici USER yapılamaz/)).toBeInTheDocument();
        expect(screen.getByRole("dialog")).toBeInTheDocument();
    });

    it("kullanıcı listesi boşsa boş durum gösterir", async () => {
        loginAsAdmin();
        stubApi({ "/admin/users?": () => mockJsonResponse(page([], { totalPages: 0 })) });

        renderWithProviders(<Admin />);

        expect(await screen.findByText("Henüz kullanıcı yok.")).toBeInTheDocument();
    });

    it("kullanıcı listesi alınamazsa hata mesajını gösterir", async () => {
        loginAsAdmin();
        stubApi({ "/admin/users?": () => mockJsonResponse({ message: "Sunucu hatası oluştu" }, { status: 500 }) });

        renderWithProviders(<Admin />);

        expect(await screen.findByText("Sunucu hatası oluştu")).toBeInTheDocument();
    });

    it("Takımlar sekmesi takım adı, sahibi, üye ve proje sayısı ile tarihi gösterir", async () => {
        const user = userEvent.setup();
        loginAsAdmin();
        stubApi();

        renderWithProviders(<Admin />);
        await screen.findByTestId("admin-user-row-ayse");
        await user.click(screen.getByRole("tab", { name: "Takımlar" }));

        const tablo = await screen.findByRole("table", { name: "Takımlar" });
        const satir = within(tablo).getByText("Çekirdek Takım").closest("tr")!;
        expect(within(satir).getByText(/Ad2 Soyad2/)).toBeInTheDocument();
        expect(within(satir).getByText("@ayse")).toBeInTheDocument();
        expect(within(satir).getByText("3")).toBeInTheDocument();
        expect(within(satir).getByText("2")).toBeInTheDocument();
        expect(within(satir).getByText(/2026/)).toBeInTheDocument();
    });
});
