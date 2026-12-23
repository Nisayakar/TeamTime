import { useCallback, useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";

import { apiFetch, getStoredUser } from "../api";
import ConfirmModal from "../components/ConfirmModal";
import { Badge, Button, EmptyState, LoadingState, SearchInput } from "../components/ui";
import InlineFeedback from "../components/ui/InlineFeedback";
import { useToast } from "../context/toast";
import type { AdminPage, AdminStats, AdminTeam, AdminUser, SystemRole } from "../types/admin";
import { parseApiError } from "../utils/apiError";
import "../dashboard-v2.css";
import "./Admin.css";

type AdminTab = "users" | "teams";

type PendingAction =
    | { kind: "block"; user: AdminUser }
    | { kind: "unblock"; user: AdminUser }
    | { kind: "role"; user: AdminUser; role: SystemRole };

const PAGE_SIZE = 10;
const SEARCH_DEBOUNCE_MS = 300;

function Admin() {
    const { showToast } = useToast();
    const currentUserId: number | undefined = getStoredUser()?.id;

    const [activeTab, setActiveTab] = useState<AdminTab>("users");

    const [stats, setStats] = useState<AdminStats | null>(null);
    const [statsError, setStatsError] = useState("");

    const [searchInput, setSearchInput] = useState("");
    const [search, setSearch] = useState("");
    const [userPage, setUserPage] = useState(0);
    const [users, setUsers] = useState<AdminPage<AdminUser> | null>(null);
    const [usersLoading, setUsersLoading] = useState(true);
    const [usersError, setUsersError] = useState("");

    const [teamPage, setTeamPage] = useState(0);
    const [teams, setTeams] = useState<AdminPage<AdminTeam> | null>(null);
    const [teamsLoading, setTeamsLoading] = useState(false);
    const [teamsError, setTeamsError] = useState("");

    const [pendingAction, setPendingAction] = useState<PendingAction | null>(null);
    const [actionLoading, setActionLoading] = useState(false);
    const [actionError, setActionError] = useState("");

    // Eski bir isteğin cevabı yenisinin üzerine yazmasın
    const usersRequestId = useRef(0);
    const teamsRequestId = useRef(0);

    const loadStats = useCallback(async () => {
        try {
            const response = await apiFetch("/admin/stats");

            if (!response.ok) {
                throw new Error(await parseApiError(response, "İstatistikler alınamadı."));
            }

            setStats(await response.json());
            setStatsError("");
        } catch (error) {
            setStatsError(error instanceof Error ? error.message : "İstatistikler alınamadı.");
        }
    }, []);

    const loadUsers = useCallback(async () => {
        const requestId = ++usersRequestId.current;
        setUsersLoading(true);

        try {
            const query = new URLSearchParams({ search, page: String(userPage), size: String(PAGE_SIZE) });
            const response = await apiFetch(`/admin/users?${query.toString()}`);

            if (!response.ok) {
                throw new Error(await parseApiError(response, "Kullanıcılar alınamadı."));
            }

            const data: AdminPage<AdminUser> = await response.json();

            if (requestId === usersRequestId.current) {
                setUsers(data);
                setUsersError("");
            }
        } catch (error) {
            if (requestId === usersRequestId.current) {
                setUsersError(error instanceof Error ? error.message : "Kullanıcılar alınamadı.");
            }
        } finally {
            if (requestId === usersRequestId.current) {
                setUsersLoading(false);
            }
        }
    }, [search, userPage]);

    const loadTeams = useCallback(async () => {
        const requestId = ++teamsRequestId.current;
        setTeamsLoading(true);

        try {
            const query = new URLSearchParams({ page: String(teamPage), size: String(PAGE_SIZE) });
            const response = await apiFetch(`/admin/teams?${query.toString()}`);

            if (!response.ok) {
                throw new Error(await parseApiError(response, "Takımlar alınamadı."));
            }

            const data: AdminPage<AdminTeam> = await response.json();

            if (requestId === teamsRequestId.current) {
                setTeams(data);
                setTeamsError("");
            }
        } catch (error) {
            if (requestId === teamsRequestId.current) {
                setTeamsError(error instanceof Error ? error.message : "Takımlar alınamadı.");
            }
        } finally {
            if (requestId === teamsRequestId.current) {
                setTeamsLoading(false);
            }
        }
    }, [teamPage]);

    useEffect(() => {
        loadStats();
    }, [loadStats]);

    useEffect(() => {
        loadUsers();
    }, [loadUsers]);

    useEffect(() => {
        if (activeTab === "teams") {
            loadTeams();
        }
    }, [activeTab, loadTeams]);

    // Arama kutusu yazıldıkça kısa bir beklemeyle uygulanır
    useEffect(() => {
        const timerId = window.setTimeout(() => {
            setSearch(searchInput.trim());
            setUserPage(0);
        }, SEARCH_DEBOUNCE_MS);

        return () => window.clearTimeout(timerId);
    }, [searchInput]);

    function openAction(action: PendingAction) {
        setActionError("");
        setPendingAction(action);
    }

    function closeAction() {
        if (!actionLoading) {
            setPendingAction(null);
            setActionError("");
        }
    }

    async function confirmAction() {
        if (!pendingAction) {
            return;
        }

        const { kind, user } = pendingAction;
        const displayName = getFullName(user);
        const request = kind === "block"
            ? { path: `/admin/users/${user.id}/block`, body: undefined }
            : kind === "unblock"
                ? { path: `/admin/users/${user.id}/unblock`, body: undefined }
                : { path: `/admin/users/${user.id}/role`, body: JSON.stringify({ role: pendingAction.role }) };

        setActionLoading(true);
        setActionError("");

        try {
            const response = await apiFetch(request.path, { method: "PUT", body: request.body });

            if (!response.ok) {
                // 409 gibi iş kuralı hatalarında backend mesajı olduğu gibi gösterilir
                setActionError(await parseApiError(response, "İşlem tamamlanamadı."));
                return;
            }

            showToast({ type: "success", message: getSuccessMessage(pendingAction, displayName) });
            setPendingAction(null);
            await Promise.all([loadUsers(), loadStats()]);
        } catch {
            setActionError("Sunucuya bağlanılamadı.");
        } finally {
            setActionLoading(false);
        }
    }

    return (
        <main className="dashboard-v2-container admin-page">
            <section className="dashboard-v2-welcome" style={{ marginBottom: "24px" }}>
                <div className="dashboard-v2-welcome-text">
                    <h1 className="dashboard-v2-title">Yönetim</h1>
                    <p className="dashboard-v2-subtitle">
                        Kullanıcıları, rolleri ve takımları sistem genelinde yönet.
                    </p>
                </div>
            </section>

            <section className="admin-stats" aria-label="Sistem istatistikleri">
                {statsError ? (
                    <InlineFeedback type="error" message={statsError} />
                ) : (
                    <div className="dashboard-v2-status-grid admin-stats-grid">
                        <AdminStatCard label="Kullanıcı" value={stats?.userCount} tone="primary" icon={<UsersIcon />} />
                        <AdminStatCard label="Engelli Kullanıcı" value={stats?.blockedUserCount} tone="danger" icon={<BlockIcon />} />
                        <AdminStatCard label="Takım" value={stats?.teamCount} tone="info" icon={<TeamIcon />} />
                        <AdminStatCard label="Proje" value={stats?.projectCount} tone="info" icon={<FolderIcon />} />
                        <AdminStatCard label="Görev" value={stats?.taskCount} tone="warning" icon={<TaskIcon />} />
                    </div>
                )}
            </section>

            <section className="admin-panel">
                <div className="admin-tabs" role="tablist" aria-label="Yönetim bölümleri">
                    <button
                        type="button"
                        role="tab"
                        id="admin-tab-users"
                        aria-selected={activeTab === "users"}
                        aria-controls="admin-panel-users"
                        className={`admin-tab${activeTab === "users" ? " is-active" : ""}`}
                        onClick={() => setActiveTab("users")}
                    >
                        Kullanıcılar
                    </button>
                    <button
                        type="button"
                        role="tab"
                        id="admin-tab-teams"
                        aria-selected={activeTab === "teams"}
                        aria-controls="admin-panel-teams"
                        className={`admin-tab${activeTab === "teams" ? " is-active" : ""}`}
                        onClick={() => setActiveTab("teams")}
                    >
                        Takımlar
                    </button>
                </div>

                {activeTab === "users" ? (
                    <div role="tabpanel" id="admin-panel-users" aria-labelledby="admin-tab-users">
                        <div className="admin-toolbar">
                            <SearchInput
                                className="admin-search"
                                value={searchInput}
                                placeholder="Ad, kullanıcı adı veya e-posta ara"
                                aria-label="Kullanıcı ara"
                                onChange={event => setSearchInput(event.target.value)}
                                onClear={() => setSearchInput("")}
                            />
                        </div>

                        {usersLoading && !users ? (
                            <LoadingState message="Kullanıcılar yükleniyor..." />
                        ) : usersError ? (
                            <InlineFeedback type="error" message={usersError} />
                        ) : users && users.content.length === 0 ? (
                            <EmptyState
                                icon={<UsersIcon />}
                                title={search ? "Aramanıza uygun kullanıcı bulunamadı." : "Henüz kullanıcı yok."}
                            />
                        ) : users ? (
                            <>
                                <div className="dashboard-task-table-wrap admin-table-wrap">
                                    <table className="dashboard-task-table admin-table" aria-label="Kullanıcılar">
                                        <thead>
                                            <tr>
                                                <th scope="col">Ad Soyad</th>
                                                <th scope="col">Kullanıcı Adı</th>
                                                <th scope="col">E-posta</th>
                                                <th scope="col">Rol</th>
                                                <th scope="col">Durum</th>
                                                <th scope="col">İşlemler</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {users.content.map(user => {
                                                const isSelf = user.id === currentUserId;

                                                return (
                                                    <tr key={user.id} data-testid={`admin-user-row-${user.username}`}>
                                                        <td>{getFullName(user)}</td>
                                                        <td>@{user.username}</td>
                                                        <td>{user.email}</td>
                                                        <td>
                                                            <Badge variant={user.systemRole === "ADMIN" ? "primary" : "neutral"}>
                                                                {user.systemRole === "ADMIN" ? "Yönetici" : "Kullanıcı"}
                                                            </Badge>
                                                        </td>
                                                        <td>
                                                            <Badge variant={user.blocked ? "danger" : "success"}>
                                                                {user.blocked ? "Engelli" : "Aktif"}
                                                            </Badge>
                                                        </td>
                                                        <td>
                                                            <div className="admin-row-actions">
                                                                {user.blocked ? (
                                                                    <Button
                                                                        size="sm"
                                                                        variant="secondary"
                                                                        onClick={() => openAction({ kind: "unblock", user })}
                                                                    >
                                                                        Engeli Kaldır
                                                                    </Button>
                                                                ) : (
                                                                    <Button
                                                                        size="sm"
                                                                        variant="danger"
                                                                        disabled={isSelf}
                                                                        title={isSelf ? "Kendi hesabınızı engelleyemezsiniz." : undefined}
                                                                        onClick={() => openAction({ kind: "block", user })}
                                                                    >
                                                                        Engelle
                                                                    </Button>
                                                                )}
                                                                {user.systemRole === "ADMIN" ? (
                                                                    <Button
                                                                        size="sm"
                                                                        variant="secondary"
                                                                        disabled={isSelf}
                                                                        title={isSelf ? "Kendi yönetici rolünüzü kaldıramazsınız." : undefined}
                                                                        onClick={() => openAction({ kind: "role", user, role: "USER" })}
                                                                    >
                                                                        Yöneticilikten Al
                                                                    </Button>
                                                                ) : (
                                                                    <Button
                                                                        size="sm"
                                                                        variant="secondary"
                                                                        onClick={() => openAction({ kind: "role", user, role: "ADMIN" })}
                                                                    >
                                                                        Yönetici Yap
                                                                    </Button>
                                                                )}
                                                            </div>
                                                        </td>
                                                    </tr>
                                                );
                                            })}
                                        </tbody>
                                    </table>
                                </div>
                                <Pagination
                                    page={users.page}
                                    totalPages={users.totalPages}
                                    totalElements={users.totalElements}
                                    label="kullanıcı"
                                    onChange={setUserPage}
                                />
                            </>
                        ) : null}
                    </div>
                ) : (
                    <div role="tabpanel" id="admin-panel-teams" aria-labelledby="admin-tab-teams">
                        {teamsLoading && !teams ? (
                            <LoadingState message="Takımlar yükleniyor..." />
                        ) : teamsError ? (
                            <InlineFeedback type="error" message={teamsError} />
                        ) : teams && teams.content.length === 0 ? (
                            <EmptyState icon={<TeamIcon />} title="Henüz takım yok." />
                        ) : teams ? (
                            <>
                                <div className="dashboard-task-table-wrap admin-table-wrap">
                                    <table className="dashboard-task-table admin-table" aria-label="Takımlar">
                                        <thead>
                                            <tr>
                                                <th scope="col">Takım</th>
                                                <th scope="col">Sahibi</th>
                                                <th scope="col">Üye</th>
                                                <th scope="col">Proje</th>
                                                <th scope="col">Oluşturulma</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {teams.content.map(team => (
                                                <tr key={team.id}>
                                                    <td>{team.name}</td>
                                                    <td>
                                                        {team.ownerName?.trim() || "—"}
                                                        {team.ownerUsername ? <span className="admin-muted"> @{team.ownerUsername}</span> : null}
                                                    </td>
                                                    <td>{team.memberCount}</td>
                                                    <td>{team.projectCount}</td>
                                                    <td>{formatDate(team.createdDate)}</td>
                                                </tr>
                                            ))}
                                        </tbody>
                                    </table>
                                </div>
                                <Pagination
                                    page={teams.page}
                                    totalPages={teams.totalPages}
                                    totalElements={teams.totalElements}
                                    label="takım"
                                    onChange={setTeamPage}
                                />
                            </>
                        ) : null}
                    </div>
                )}
            </section>

            <ConfirmModal
                open={pendingAction !== null}
                title={pendingAction ? getConfirmTitle(pendingAction) : ""}
                message={pendingAction ? getConfirmMessage(pendingAction) : ""}
                confirmLabel={pendingAction ? getConfirmLabel(pendingAction) : "Onayla"}
                variant={pendingAction?.kind === "block" ? "danger" : "warning"}
                loading={actionLoading}
                errorMessage={actionError}
                onConfirm={confirmAction}
                onCancel={closeAction}
            />
        </main>
    );
}

type AdminStatCardProps = {
    label: string;
    value: number | undefined;
    tone: "primary" | "warning" | "danger" | "info";
    icon: ReactNode;
};

function AdminStatCard({ label, value, tone, icon }: AdminStatCardProps) {
    return (
        <div className="dashboard-v2-status-card admin-stat-card">
            <div className="dashboard-v2-status-card-header">
                <div className={`dashboard-v2-status-icon-wrap ${tone}`}>{icon}</div>
            </div>
            <div>
                <span className="dashboard-v2-status-main-val">{value ?? "—"}</span>
                <span className="dashboard-v2-status-main-lbl">{label}</span>
            </div>
        </div>
    );
}

type PaginationProps = {
    page: number;
    totalPages: number;
    totalElements: number;
    label: string;
    onChange: (page: number) => void;
};

function Pagination({ page, totalPages, totalElements, label, onChange }: PaginationProps) {
    return (
        <nav className="admin-pagination" aria-label={`${label} sayfalama`}>
            <span className="admin-muted">
                Toplam {totalElements} {label} · Sayfa {totalPages === 0 ? 0 : page + 1} / {totalPages}
            </span>
            <div className="admin-pagination-buttons">
                <Button size="sm" variant="secondary" disabled={page <= 0} onClick={() => onChange(page - 1)}>
                    Önceki
                </Button>
                <Button size="sm" variant="secondary" disabled={page + 1 >= totalPages} onClick={() => onChange(page + 1)}>
                    Sonraki
                </Button>
            </div>
        </nav>
    );
}

function getFullName(user: Pick<AdminUser, "name" | "surname">) {
    return `${user.name ?? ""} ${user.surname ?? ""}`.trim();
}

function formatDate(value: string | null) {
    if (!value) {
        return "—";
    }

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {
        return "—";
    }

    return date.toLocaleDateString("tr-TR", { day: "2-digit", month: "short", year: "numeric" });
}

function getConfirmTitle(action: PendingAction) {
    if (action.kind === "block") return "Kullanıcıyı engelle";
    if (action.kind === "unblock") return "Engeli kaldır";
    return action.role === "ADMIN" ? "Yönetici yap" : "Yöneticilikten al";
}

function getConfirmLabel(action: PendingAction) {
    if (action.kind === "block") return "Engelle";
    if (action.kind === "unblock") return "Engeli Kaldır";
    return action.role === "ADMIN" ? "Yönetici Yap" : "Yöneticilikten Al";
}

function getConfirmMessage(action: PendingAction) {
    const name = getFullName(action.user);

    if (action.kind === "block") {
        return `${name} (@${action.user.username}) engellenecek. Mevcut oturumu hemen sonlanır ve tekrar giriş yapamaz. Devam etmek istiyor musunuz?`;
    }

    if (action.kind === "unblock") {
        return `${name} (@${action.user.username}) kullanıcısının engeli kaldırılacak ve yeniden giriş yapabilecek. Devam etmek istiyor musunuz?`;
    }

    return action.role === "ADMIN"
        ? `${name} (@${action.user.username}) sistem yöneticisi olacak ve tüm yönetim ekranlarına erişebilecek. Devam etmek istiyor musunuz?`
        : `${name} (@${action.user.username}) kullanıcısının yönetici yetkisi kaldırılacak. Devam etmek istiyor musunuz?`;
}

function getSuccessMessage(action: PendingAction, name: string) {
    if (action.kind === "block") return `${name} engellendi.`;
    if (action.kind === "unblock") return `${name} kullanıcısının engeli kaldırıldı.`;
    return action.role === "ADMIN" ? `${name} yönetici yapıldı.` : `${name} yöneticilikten alındı.`;
}

function IconSvg({ children }: { children: ReactNode }) {
    return (
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            {children}
        </svg>
    );
}

function UsersIcon() {
    return (
        <IconSvg>
            <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
            <circle cx="12" cy="7" r="4" />
        </IconSvg>
    );
}

function BlockIcon() {
    return (
        <IconSvg>
            <circle cx="12" cy="12" r="10" />
            <path d="m4.9 4.9 14.2 14.2" />
        </IconSvg>
    );
}

function TeamIcon() {
    return (
        <IconSvg>
            <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
            <circle cx="9" cy="7" r="4" />
            <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
            <path d="M16 3.13a4 4 0 0 1 0 7.75" />
        </IconSvg>
    );
}

function FolderIcon() {
    return (
        <IconSvg>
            <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
        </IconSvg>
    );
}

function TaskIcon() {
    return (
        <IconSvg>
            <path d="M9 11l3 3L22 4" />
            <path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11" />
        </IconSvg>
    );
}

export default Admin;
