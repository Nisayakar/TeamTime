import { broadcastSyncEvent, subscribeToSync } from "./sync";
import type { SystemRole } from "./types/admin";

export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL?.trim();
// Eski sürümlerin token'ı sakladığı anahtar; yalnızca silmek için
const LEGACY_TOKEN_STORAGE_KEY = "token";
const USER_STORAGE_KEY = "user";
const CSRF_COOKIE_NAME = "XSRF-TOKEN";
const CSRF_HEADER_NAME = "X-XSRF-TOKEN";
const SAFE_METHODS = ["GET", "HEAD", "OPTIONS", "TRACE"];
let unauthorizedRedirectHandler = () => {
    window.location.assign("/login");
};

if (!API_BASE_URL) {
    throw new Error("VITE_API_BASE_URL tanımlı değil. Lütfen frontend/.env dosyasını kontrol edin.");
}

export function getMediaUrl(path?: string | null) {
    if (!path) return undefined;
    if (path.startsWith("http")) return path;
    
    const baseUrl = API_BASE_URL.replace(/\/$/, "");
    if (path.startsWith("/api/") && baseUrl.endsWith("/api")) {
        return `${baseUrl.slice(0, -4)}${path}`;
    }
    
    const separator = path.startsWith("/") ? "" : "/";
    return `${baseUrl}${separator}${path}`;
}

type StoredUser = {
    id: number;
    name: string;
    surname: string;
    email: string;
    profileImageUrl?: string | null;
    systemRole?: SystemRole;
}

/**
 * Oturum bilgisi. Token HttpOnly çerezdedir ve JavaScript onu göremez; oturumun açık olup olmadığını ve
 * sistem rolünü yalnızca sunucu söyler. localStorage'daki kullanıcı bilgisi ad/avatar göstermek içindir.
 */
export type Session = {
    status: "checking" | "authenticated" | "anonymous";
    systemRole?: SystemRole;
}

const CHECKING: Session = { status: "checking" };
const ANONYMOUS: Session = { status: "anonymous" };

let session: Session = CHECKING;
// Giriş/çıkıştan önce başlamış bir sunucu sorgusunun yanıtı yeni durumun üzerine yazmasın
let sessionVersion = 0;
let pendingCheck: Promise<Session> | null = null;
const sessionListeners = new Set<() => void>();

export function getSession() {
    return session;
}

export function subscribeToSession(listener: () => void) {
    sessionListeners.add(listener);
    return () => {
        sessionListeners.delete(listener);
    };
}

function setSession(next: Session) {
    session = next;
    sessionListeners.forEach(listener => listener());
}

function replaceSession(next: Session) {
    sessionVersion += 1;
    pendingCheck = null;
    setSession(next);
}

function toSystemRole(role: unknown): SystemRole {
    return role === "ADMIN" ? "ADMIN" : "USER";
}

function writeStoredUser(user: StoredUser) {
    localStorage.setItem(
        USER_STORAGE_KEY,
        JSON.stringify({
            id: user.id,
            name: user.name,
            surname: user.surname,
            email: user.email,
            profileImageUrl: user.profileImageUrl,
            systemRole: user.systemRole
        })
    );
}

/** Eski sürümlerden kalan token'ı siler (ayrı anahtar ya da kullanıcı bilgisinin içinde). */
export function removeLegacyToken() {
    localStorage.removeItem(LEGACY_TOKEN_STORAGE_KEY);

    try {
        const stored = getStoredUser();

        if (stored && "token" in stored) {
            delete stored.token;
            localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(stored));
        }
    } catch {
        localStorage.removeItem(USER_STORAGE_KEY);
    }
}

export function saveAuth(loginUser: StoredUser) {
    writeStoredUser(loginUser);
    replaceSession({ status: "authenticated", systemRole: toSystemRole(loginUser.systemRole) });
    window.dispatchEvent(new Event("user-updated"));
    broadcastSyncEvent("AUTH_CHANGED");
    broadcastSyncEvent("USER_UPDATED");
}

export function getStoredUser() {
    const data = localStorage.getItem(USER_STORAGE_KEY);

    if (!data) {
        return null;
    }

    return JSON.parse(data);
}

/** Oturumu /profile ile sunucuya sorar: 200 açık, 401 kapalı. */
export function refreshSession(): Promise<Session> {
    sessionVersion += 1;
    const version = sessionVersion;

    const check = (async () => {
        let status = 0;
        let profile: StoredUser | null = null;

        try {
            const response = await request("/profile");
            status = response.status;

            if (response.ok) {
                profile = await response.json();
            }
        } catch {
            // Ağ hatası: aşağıda son bilinen durumla devam edilir
        }

        if (version !== sessionVersion) {
            return session;
        }

        if (status === 401) {
            localStorage.removeItem(USER_STORAGE_KEY);
            setSession(ANONYMOUS);
        } else if (profile) {
            const systemRole = toSystemRole(profile.systemRole);
            writeStoredUser({ ...profile, systemRole });
            setSession({ status: "authenticated", systemRole });
        } else {
            // Sunucuya ulaşılamadı: bilinen kullanıcı sayfada kalır (istekleri yine sunucu denetler)
            setSession(getStoredUser()
                ? { status: "authenticated", systemRole: session.systemRole }
                : ANONYMOUS);
        }

        window.dispatchEvent(new Event("user-updated"));
        return session;
    })();

    pendingCheck = check;
    return check;
}

/** Açılışta oturumu bir kez sorar. */
export function ensureSessionChecked() {
    if (session.status === "checking" && !pendingCheck) {
        void refreshSession();
    }
}

export function updateStoredUser(user: StoredUser) {
    // Sistem rolü gelmediyse (ör. eski bir yanıt) kayıtlı değer korunur
    const systemRole = user.systemRole ?? getStoredUser()?.systemRole;
    localStorage.setItem(
        USER_STORAGE_KEY,
        JSON.stringify(systemRole === undefined ? user : { ...user, systemRole })
    );
    window.dispatchEvent(new Event("user-updated"));
    broadcastSyncEvent("USER_UPDATED");
}

export function isAuthenticated() {
    return session.status === "authenticated";
}

/** Tarayıcıdaki oturum bilgisini temizler (çerezi yalnızca sunucu silebilir, bkz. logout). */
export function clearAuth() {
    localStorage.removeItem(USER_STORAGE_KEY);
    replaceSession(ANONYMOUS);
    window.dispatchEvent(new Event("user-updated"));
    broadcastSyncEvent("AUTH_CHANGED");
}

/**
 * Sunucuya oturum çerezini sildirir. Başarısız olursa false döner ve arayüz oturumu kapatmış gibi
 * yapmaz: çerez tarayıcıda durmaya devam eder.
 */
export async function logout() {
    try {
        const response = await apiFetch("/logout", { method: "POST" });

        if (!response.ok) {
            return false;
        }
    } catch {
        return false;
    }

    clearAuth();
    return true;
}

export function setSessionForTests(next: Session) {
    replaceSession(next);
}

export function resetSessionForTests() {
    replaceSession(CHECKING);
}

function isPublicAuthRequest(path: string) {
    return path === "/login"
        || path === "/register"
        || path.startsWith("/auth/register/")
        || path.startsWith("/auth/password/");
}

function redirectToLoginAfterUnauthorized() {
    if (window.location.pathname === "/login") {
        return;
    }

    unauthorizedRedirectHandler();
}

export function setUnauthorizedRedirectHandlerForTests(handler: () => void) {
    unauthorizedRedirectHandler = handler;
}

export function resetUnauthorizedRedirectHandlerForTests() {
    unauthorizedRedirectHandler = () => {
        window.location.assign("/login");
    };
}

function readCookie(name: string) {
    const prefix = `${name}=`;
    const cookie = document.cookie.split("; ").find(part => part.startsWith(prefix));

    return cookie ? decodeURIComponent(cookie.slice(prefix.length)) : null;
}

/** Oturum çereziyle istek; değişiklik isteklerine CSRF başlığı eklenir. */
function request(path: string, options: RequestInit = {}) {
    const headers = new Headers(options.headers);

    if (options.body && !(options.body instanceof FormData) && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
    }

    if (!SAFE_METHODS.includes((options.method ?? "GET").toUpperCase())) {
        const csrfToken = readCookie(CSRF_COOKIE_NAME);

        if (csrfToken) {
            headers.set(CSRF_HEADER_NAME, csrfToken);
        }
    }

    return fetch(`${API_BASE_URL}${path}`, {
        ...options,
        credentials: "include",
        headers
    });
}

export async function apiFetch(path: string, options: RequestInit = {}) {
    const response = await request(path, options);

    if (response.status === 401 && !isPublicAuthRequest(path)) {
        clearAuth();
        redirectToLoginAfterUnauthorized();
    }

    return response;
}

removeLegacyToken();

subscribeToSync((event) => {
    if (event.type === "USER_UPDATED") {
        window.dispatchEvent(new Event("user-updated"));
    } else if (event.type === "AUTH_CHANGED") {
        // Diğer sekmede giriş/çıkış oldu: çerez ortaktır, son durum sunucudan öğrenilir
        void refreshSession().then(({ status }) => {
            const path = window.location.pathname;

            if (status === "anonymous" && !isPublicAuthRequest(path) && path !== "/") {
                redirectToLoginAfterUnauthorized();
            } else if (status === "authenticated" && isPublicAuthRequest(path)) {
                window.location.assign("/dashboard");
            }
        });
    }
});
