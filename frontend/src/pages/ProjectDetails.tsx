import { useNavigate, useParams } from "react-router-dom";
import { useCallback, useEffect, useMemo, useState } from "react";
import ConfirmModal from "../components/ConfirmModal";
import TaskDetailModal from "../components/TaskDetailModal";
import { apiFetch, getStoredUser } from "../api";
import { subscribeToSync, broadcastSyncEvent } from "../sync";
import InlineFeedback, { type InlineFeedbackType } from "../components/ui/InlineFeedback";
import type { Project } from "../types/project";
import type { AssignmentStatus, Task, TaskPriority, TaskStatus } from "../types/task";
import { canManageTeamProjects, type TeamMember, type TeamRole } from "../types/team";
import { getErrorMessage, parseApiError } from "../utils/apiError";
import { navigateForInitialLoadError } from "../utils/routeErrors";
import "./ProjectDetails.css";

type StoredUser = {
    id: number;
}

type RejectAssignmentState = {
    task: Task;
    reason: string;
    error: string;
    submitting: boolean;
}

type StatusFilter = "ALL" | TaskStatus;
type PriorityFilter = "ALL" | TaskPriority;
type DueDateFilter = "ALL" | "OVERDUE" | "TODAY" | "UPCOMING" | "NO_DATE";
type SortOption = "NEWEST" | "OLDEST" | "DUE_DATE_ASC" | "PRIORITY_DESC" | "PRIORITY_ASC" | "TITLE_ASC";

function ProjectDetails() {
    const { id } = useParams();
    const navigate = useNavigate();

    const [project, setProject] = useState<Project | null>(null);
    const [tasks, setTasks] = useState<Task[]>([]);
    const [title, setTitle] = useState("");
    const [description, setDescription] = useState("");
    const [status, setStatus] = useState<TaskStatus>("BEKLIYOR");
    const [priority, setPriority] = useState<TaskPriority>("MEDIUM");
    const [dueDate, setDueDate] = useState("");
    const [assignedUserId, setAssignedUserId] = useState("");
    const [assigneeSearch, setAssigneeSearch] = useState("");
    const [assigneeResults, setAssigneeResults] = useState<TeamMember[]>([]);
    const [editId, setEditId] = useState<number | null>(null);
    const [savingTask, setSavingTask] = useState(false);
    const [currentTeamRole, setCurrentTeamRole] = useState<TeamRole | undefined>();
    const [currentUserId, setCurrentUserId] = useState<number | null>(null);
    const [teamMembers, setTeamMembers] = useState<TeamMember[]>([]);
    const [loadingProject, setLoadingProject] = useState(true);
    const [loadingTasks, setLoadingTasks] = useState(true);
    const [taskSearch, setTaskSearch] = useState("");
    const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");
    const [priorityFilter, setPriorityFilter] = useState<PriorityFilter>("ALL");
    const [dueDateFilter, setDueDateFilter] = useState<DueDateFilter>("ALL");
    const [sortOption, setSortOption] = useState<SortOption>("NEWEST");
    const [taskToDelete, setTaskToDelete] = useState<Task | null>(null);
    const [assignmentActionTaskId, setAssignmentActionTaskId] = useState<number | null>(null);
    const [rejectAssignment, setRejectAssignment] = useState<RejectAssignmentState | null>(null);
    const [deletingTask, setDeletingTask] = useState(false);
    const [selectedTaskDetail, setSelectedTaskDetail] = useState<Task | null>(null);
    const [viewMode, setViewMode] = useState<"list" | "kanban">("list");
    const [projectFeedback, setProjectFeedback] = useState<{ type: InlineFeedbackType; message: string } | null>(null);
    const [taskFormFeedback, setTaskFormFeedback] = useState<{ type: InlineFeedbackType; message: string } | null>(null);
    const [taskListFeedback, setTaskListFeedback] = useState<{ type: InlineFeedbackType; message: string } | null>(null);
    const [deleteFeedback, setDeleteFeedback] = useState("");

    const canMutateTasks = project
        ? !project.teamProject || canManageTeamProjects(currentTeamRole)
        : false;
    const canAssignTasks = Boolean(project?.teamProject && canManageTeamProjects(currentTeamRole));

    const projectProgress = useMemo(() => {
        if (tasks.length === 0) return 0;
        const completedCount = tasks.filter(t => t.status === "TAMAMLANDI").length;
        return Math.round((completedCount / tasks.length) * 100);
    }, [tasks]);

    const hasActiveTaskFilters = taskSearch.trim() !== ""
        || statusFilter !== "ALL"
        || priorityFilter !== "ALL"
        || dueDateFilter !== "ALL"
        || sortOption !== "NEWEST";

    const filteredTasks = useMemo(() => {
        const normalizedSearch = taskSearch.trim().toLocaleLowerCase("tr-TR");
        const today = getLocalDateValue();
        const upcomingEndDate = addDaysToDateValue(today, 7);

        return tasks
            .filter(task => {
                if (normalizedSearch === "") {
                    return true;
                }

                return task.title.toLocaleLowerCase("tr-TR").includes(normalizedSearch)
                    || (task.description || "").toLocaleLowerCase("tr-TR").includes(normalizedSearch);
            })
            .filter(task => statusFilter === "ALL" || task.status === statusFilter)
            .filter(task => priorityFilter === "ALL" || task.priority === priorityFilter)
            .filter(task => {
                if (dueDateFilter === "ALL") {
                    return true;
                }

                if (dueDateFilter === "OVERDUE") {
                    return task.overdue;
                }

                if (dueDateFilter === "TODAY") {
                    return task.dueDate === today;
                }

                if (dueDateFilter === "UPCOMING") {
                    return task.dueDate !== null
                        && task.dueDate > today
                        && task.dueDate <= upcomingEndDate
                        && task.status !== "TAMAMLANDI";
                }

                return task.dueDate === null;
            })
            .slice()
            .sort((firstTask, secondTask) => compareTasks(firstTask, secondTask, sortOption));
    }, [dueDateFilter, priorityFilter, sortOption, statusFilter, taskSearch, tasks]);

    const getCurrentUserId = useCallback(() => {
        const storedUser: unknown = getStoredUser();

        if (
            storedUser &&
            typeof storedUser === "object" &&
            "id" in storedUser &&
            typeof (storedUser as StoredUser).id === "number"
        ) {
            return (storedUser as StoredUser).id;
        }

        return null;
    }, []);

    const loadTeamRole = useCallback(async (teamId: number) => {
        const currentUserId = getCurrentUserId();

        if (currentUserId === null) {
            setCurrentTeamRole(undefined);
            setTeamMembers([]);
            return;
        }

        const response = await apiFetch(`/teams/${teamId}/members`);

        if (!response.ok) {
            setCurrentTeamRole(undefined);
            setTeamMembers([]);
            return;
        }

        const data: unknown = await response.json();
        const members: TeamMember[] = Array.isArray(data) ? data : [];
        setTeamMembers(members);
        setCurrentTeamRole(members.find(member => member.userId === currentUserId)?.role);
    }, [getCurrentUserId]);

    const loadProject = useCallback(async () => {
        if (!id) {
            setLoadingProject(false);
            return;
        }

        setLoadingProject(true);

        try {
            const response = await apiFetch(`/projects/${id}`);

            if (!response.ok) {
                if (navigateForInitialLoadError(response.status, navigate)) {
                    return;
                }

                throw new Error(await parseApiError(response, "Proje yüklenemedi"));
            }

            const data: Project = await response.json();
            setProject(data);
            setProjectFeedback(null);

            if (data.teamProject && data.teamId !== null) {
                await loadTeamRole(data.teamId);
            } else {
                setCurrentTeamRole(undefined);
                setTeamMembers([]);
            }
        } catch (error) {
            setProject(null);
            setProjectFeedback({ type: "error", message: getErrorMessage(error, "Proje yüklenemedi") });
        } finally {
            setLoadingProject(false);
        }
    }, [id, loadTeamRole, navigate]);

    // keepFeedback: işlem sonrası yenilemede, az önce gösterilen başarı mesajı silinmesin.
    const getTasks = useCallback(async (keepFeedback = false) => {
        if (!id) {
            setLoadingTasks(false);
            return;
        }

        setLoadingTasks(true);

        try {
            const response = await apiFetch(`/tasks/project/${id}`);

            if (!response.ok) {
                throw new Error(await parseApiError(response, "Görevler yüklenemedi"));
            }

            const data: unknown = await response.json();
            setTasks(Array.isArray(data) ? data : []);
            if (!keepFeedback) {
                setTaskListFeedback(null);
            }
        } catch (error) {
            setTasks([]);
            setTaskListFeedback({ type: "error", message: getErrorMessage(error, "Görevler yüklenemedi") });
        } finally {
            setLoadingTasks(false);
        }
    }, [id]);

    useEffect(() => {
        setCurrentUserId(getCurrentUserId());
        loadProject();
        getTasks();
    }, [getCurrentUserId, getTasks, loadProject]);

    useEffect(() => {
        const unsubscribe = subscribeToSync((event) => {
            if (event.type === "TASK_CHANGED") {
                const payload = event.payload as { projectId: number; taskId?: number } | undefined;
                if (payload && payload.projectId === Number(id)) {
                    getTasks();
                }
            } else if (event.type === "PROJECT_CHANGED") {
                const payload = event.payload as { projectId: number } | undefined;
                if (payload && payload.projectId === Number(id)) {
                    loadProject();
                    getTasks();
                }
            } else if (event.type === "TEAM_CHANGED") {
                const payload = event.payload as { teamId: number } | undefined;
                if (!project || (payload && payload.teamId === project.teamId)) {
                    loadProject();
                }
            }
        });
        return unsubscribe;
    }, [id, getTasks, loadProject, project]);

    async function saveTask() {
        if (!canMutateTasks) {
            setTaskFormFeedback({ type: "warning", message: "Bu işlem için yetkiniz yok" });
            return;
        }

        if (title.trim() === "") {
            setTaskFormFeedback({ type: "warning", message: "Görev başlığı boş olamaz" });
            return;
        }

        const task = {
            title,
            description,
            status,
            priority,
            dueDate: dueDate || null
        };

        const url = editId ? `/tasks/${editId}` : `/tasks/${id}`;
        const method = editId ? "PUT" : "POST";

        setSavingTask(true);
        setTaskFormFeedback(null);

        try {
            const response = await apiFetch(url, {
                method,
                body: JSON.stringify(task)
            });

            if (!response.ok) {
                throw new Error(await parseApiError(response, "Görev kaydedilemedi"));
            }

            const savedTask = await response.json() as Task;

            if (canAssignTasks) {
                await syncTaskAssignee(savedTask.id);
            }

            setTaskFormFeedback({ type: "success", message: editId ? "Görev başarıyla güncellendi." : "Görev başarıyla oluşturuldu." });
            clearForm();
            getTasks();
            broadcastSyncEvent("TASK_CHANGED", { projectId: Number(id), taskId: savedTask.id });
        } catch (error) {
            setTaskFormFeedback({ type: "error", message: getErrorMessage(error, "Görev kaydedilemedi") });
        } finally {
            setSavingTask(false);
        }
    }

    async function confirmDeleteTask() {
        if (!canMutateTasks) {
            setDeleteFeedback("Bu işlem için yetkiniz yok");
            return;
        }

        if (!taskToDelete || deletingTask) {
            return;
        }

        setDeletingTask(true);

        try {
            const response = await apiFetch(`/tasks/${taskToDelete.id}`, {
                method: "DELETE"
            });

            if (!response.ok) {
                setDeleteFeedback(await parseApiError(response, "Görev silinemedi"));
                return;
            }

            const data = await response.text();
            setTaskListFeedback({ type: "success", message: data || "Görev başarıyla silindi." });
            setTaskToDelete(null);
            getTasks(true);
            broadcastSyncEvent("TASK_CHANGED", { projectId: Number(id), taskId: taskToDelete.id });
        } catch (error) {
            setDeleteFeedback(getErrorMessage(error, "Görev silinemedi"));
        } finally {
            setDeletingTask(false);
        }
    }

    async function acceptTaskAssignment(task: Task) {
        setAssignmentActionTaskId(task.id);
        setTaskListFeedback(null);

        try {
            const response = await apiFetch(`/tasks/${task.id}/assignment/accept`, {
                method: "POST"
            });

            if (!response.ok) {
                throw new Error(await parseApiError(response, "Görev ataması kabul edilemedi"));
            }

            setTaskListFeedback({ type: "success", message: "Görev ataması kabul edildi." });
            getTasks(true);
            broadcastSyncEvent("TASK_CHANGED", { projectId: Number(id), taskId: task.id });
        } catch (error) {
            setTaskListFeedback({ type: "error", message: getErrorMessage(error, "Görev ataması kabul edilemedi") });
        } finally {
            setAssignmentActionTaskId(null);
        }
    }

    async function submitRejectAssignment() {
        if (!rejectAssignment || rejectAssignment.submitting) {
            return;
        }

        const reason = rejectAssignment.reason.trim();

        if (reason === "") {
            setRejectAssignment({ ...rejectAssignment, error: "Mazeret zorunludur" });
            return;
        }

        if (reason.length > 500) {
            setRejectAssignment({ ...rejectAssignment, error: "Mazeret en fazla 500 karakter olabilir" });
            return;
        }

        setRejectAssignment({ ...rejectAssignment, submitting: true, error: "" });
        setTaskListFeedback(null);

        try {
            const response = await apiFetch(`/tasks/${rejectAssignment.task.id}/assignment/reject`, {
                method: "POST",
                body: JSON.stringify({ reason })
            });

            if (!response.ok) {
                throw new Error(await parseApiError(response, "Görev ataması reddedilemedi"));
            }

            setTaskListFeedback({ type: "success", message: "Görev ataması reddedildi." });
            const rejectedTaskId = rejectAssignment.task.id;
            setRejectAssignment(null);
            getTasks(true);
            broadcastSyncEvent("TASK_CHANGED", { projectId: Number(id), taskId: rejectedTaskId });
        } catch (error) {
            setRejectAssignment({
                ...rejectAssignment,
                submitting: false,
                error: getErrorMessage(error, "Görev ataması reddedilemedi")
            });
        }
    }

    async function syncTaskAssignee(taskId: number) {
        const trimmedAssignee = assignedUserId.trim();

        if (trimmedAssignee === "") {
            const response = await apiFetch(`/tasks/${taskId}/assignee`, {
                method: "DELETE"
            });

            if (!response.ok) {
                throw new Error(await parseApiError(response, "Görev ataması güncellenemedi"));
            }

            return;
        }

        const response = await apiFetch(`/tasks/${taskId}/assignee`, {
            method: "PUT",
            body: JSON.stringify({ userId: Number(trimmedAssignee) })
        });

        if (!response.ok) {
            throw new Error(await parseApiError(response, "Görev ataması güncellenemedi"));
        }
    }

    function handleAssigneeSearchChange(value: string) {
        setAssigneeSearch(value);
        setAssignedUserId("");

        const query = value.trim().toLowerCase();
        if (query === "") {
            setAssigneeResults([]);
            return;
        }

        const filtered = teamMembers.filter(m => 
            m.userName.toLowerCase().includes(query) ||
            (m.username && m.username.toLowerCase().includes(query)) ||
            (m.userEmail && m.userEmail.toLowerCase().includes(query))
        );
        setAssigneeResults(filtered);
    }

    function selectAssignee(member: TeamMember) {
        setAssigneeSearch(`${member.userName} (@${member.username})`);
        setAssignedUserId(String(member.userId));
        setAssigneeResults([]);
    }

    function editTask(task: Task) {
        if (!canMutateTasks) {
            return;
        }

        setEditId(task.id);
        setTitle(task.title);
        setDescription(task.description || "");
        setStatus(task.status);
        setPriority(task.priority);
        setDueDate(task.dueDate || "");
        
        if (task.assignedUserId) {
            setAssignedUserId(String(task.assignedUserId));
            const member = teamMembers.find(m => m.userId === task.assignedUserId);
            if (member) {
                setAssigneeSearch(`${member.userName} (@${member.username})`);
            } else {
                setAssigneeSearch("");
            }
        } else {
            setAssignedUserId("");
            setAssigneeSearch("");
        }
        setAssigneeResults([]);
    }

    function clearForm() {
        setTitle("");
        setDescription("");
        setStatus("BEKLIYOR");
        setPriority("MEDIUM");
        setDueDate("");
        setAssignedUserId("");
        setAssigneeSearch("");
        setAssigneeResults([]);
        setEditId(null);
    }

    function resetTaskFilters() {
        setTaskSearch("");
        setStatusFilter("ALL");
        setPriorityFilter("ALL");
        setDueDateFilter("ALL");
        setSortOption("NEWEST");
    }

    function getStatusClass(taskStatus: TaskStatus) {
        if (taskStatus === "TAMAMLANDI") {
            return "badge badge-green";
        }

        if (taskStatus === "DEVAM_EDIYOR") {
            return "badge badge-blue";
        }

        return "badge badge-warning";
    }

    function getStatusLabel(taskStatus: TaskStatus) {
        if (taskStatus === "TAMAMLANDI") {
            return "Tamamlandı";
        }

        if (taskStatus === "DEVAM_EDIYOR") {
            return "Devam Ediyor";
        }

        return "Bekliyor";
    }

    function getPriorityLabel(taskPriority: TaskPriority) {
        if (taskPriority === "LOW") {
            return "Düşük";
        }

        if (taskPriority === "HIGH") {
            return "Yüksek";
        }

        if (taskPriority === "URGENT") {
            return "Acil";
        }

        return "Orta";
    }

    function getPriorityClass(taskPriority: TaskPriority) {
        if (taskPriority === "LOW") {
            return "badge badge-green";
        }

        if (taskPriority === "HIGH") {
            return "badge badge-purple";
        }

        if (taskPriority === "URGENT") {
            return "badge badge-warning";
        }

        return "badge badge-blue";
    }

    function getAssignmentStatusLabel(assignmentStatus: AssignmentStatus) {
        if (assignmentStatus === "PENDING") {
            return "Atama Bekliyor";
        }

        if (assignmentStatus === "ACCEPTED") {
            return "Kabul Edildi";
        }

        if (assignmentStatus === "REJECTED") {
            return "Reddedildi";
        }

        return "Atanmamış";
    }

    function getAssignmentStatusClass(assignmentStatus: AssignmentStatus) {
        if (assignmentStatus === "ACCEPTED") {
            return "badge badge-green";
        }

        if (assignmentStatus === "REJECTED") {
            return "badge badge-warning";
        }

        if (assignmentStatus === "PENDING") {
            return "badge badge-purple";
        }

        return "badge badge-blue";
    }

    function canRespondToAssignment(task: Task) {
        return task.assignmentStatus === "PENDING"
            && task.assignedUserId !== null
            && task.assignedUserId === currentUserId;
    }

    function shouldShowRejectionReason(task: Task) {
        return task.assignmentStatus === "REJECTED"
            && (canAssignTasks || task.assignedUserId === currentUserId);
    }

    function formatDate(value: string | null) {
        if (!value) {
            return "Belirlenmedi";
        }

        return new Intl.DateTimeFormat("tr-TR", {
            day: "2-digit",
            month: "short",
            year: "numeric"
        }).format(new Date(value));
    }

    function getProjectScopeLabel() {
        if (!project) {
            return "";
        }

        return project.teamProject
            ? project.teamName || "Takım Projesi"
            : "Kişisel Proje";
    }

    function renderTaskCard(task: Task) {
        return (
            <div className={`task-card ${task.status === "TAMAMLANDI" ? "task-completed" : ""}`} key={task.id}>
                {/* Upper Row: Status badge & Priority Badge & Overdue badge */}
                <div className="task-card-upper">
                    <span className={getStatusClass(task.status)}>
                        {getStatusLabel(task.status)}
                    </span>
                    <span className={getPriorityClass(task.priority)}>
                        {getPriorityLabel(task.priority)}
                    </span>
                    {task.overdue && (
                        <span className="badge badge-warning">Gecikmiş</span>
                    )}
                </div>

                {/* Middle: Title & Description */}
                <div className="task-card-middle">
                    <h3>{task.title}</h3>
                    {task.description && (
                        <p className="task-card-desc">{task.description}</p>
                    )}
                </div>

                {/* Bottom: Due Date & Assignee */}
                <div className="task-card-bottom">
                    <div className="task-card-meta-info">
                        <span className="meta-date">
                            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ marginRight: "4px", display: "inline-block", verticalAlign: "middle" }}>
                                <rect x="3" y="4" width="18" height="18" rx="2" ry="2" />
                                <line x1="16" y1="2" x2="16" y2="6" />
                                <line x1="8" y1="2" x2="8" y2="6" />
                                <line x1="3" y1="10" x2="21" y2="10" />
                            </svg>
                            Son Tarih: {formatDate(task.dueDate)}
                        </span>
                        
                        {project?.teamProject && (
                            <div className="task-assignee-info">
                                <span className="meta-assignee">
                                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ marginRight: "4px", display: "inline-block", verticalAlign: "middle" }}>
                                        <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
                                        <circle cx="12" cy="7" r="4" />
                                    </svg>
                                    Atanan: {task.assignedUserName || "Atanmamış"}
                                </span>
                                <span className={getAssignmentStatusClass(task.assignmentStatus)}>
                                    {getAssignmentStatusLabel(task.assignmentStatus)}
                                </span>
                            </div>
                        )}
                    </div>

                    {/* Mazeret (if rejected) */}
                    {project?.teamProject && shouldShowRejectionReason(task) && task.rejectionReason && (
                        <p className="task-assignment-reason">
                            Mazeret: {task.rejectionReason}
                        </p>
                    )}

                    {/* Actions row: Accept/Reject & Detail/Edit/Delete */}
                    <div className="task-card-actions-wrapper">
                        {project?.teamProject && canRespondToAssignment(task) && (
                            <div className="task-assignment-actions">
                                <button
                                    className="button button-primary button-sm"
                                    type="button"
                                    disabled={assignmentActionTaskId === task.id}
                                    onClick={() => acceptTaskAssignment(task)}
                                >
                                    {assignmentActionTaskId === task.id ? "İşleniyor..." : "Kabul Et"}
                                </button>
                                <button
                                    className="button button-secondary button-sm"
                                    type="button"
                                    disabled={assignmentActionTaskId === task.id}
                                    onClick={() => setRejectAssignment({
                                        task,
                                        reason: "",
                                        error: "",
                                        submitting: false
                                    })}
                                >
                                    Reddet
                                </button>
                            </div>
                        )}

                        <div className="task-card-actions">
                            <button className="button button-secondary button-sm" onClick={() => setSelectedTaskDetail(task)}>
                                Detay
                            </button>
                            {canMutateTasks && (
                                <>
                                    <button className="button button-secondary button-sm" onClick={() => editTask(task)}>
                                        Düzenle
                                    </button>
                                    <button
                                        className="button button-danger button-sm"
                                        onClick={() => {
                                            setDeleteFeedback("");
                                            setTaskToDelete(task);
                                        }}
                                    >
                                        Sil
                                    </button>
                                </>
                            )}
                        </div>
                    </div>
                </div>
            </div>
        );
    }

    return (
        <main className="page-shell app-page project-details-page">
            <section className="project-header-card">
                <div className="project-header-main">
                    <div className="project-header-avatar">
                        <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ display: "block" }}>
                            <path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" />
                        </svg>
                    </div>
                    <div className="project-header-info">
                        <span className="eyebrow">Proje</span>
                        <h1>{project?.projectName || "Proje Detayları"}</h1>
                        <div className="project-header-badges">
                            <span className={`badge ${project?.teamProject ? "badge-purple" : "badge-blue"}`}>
                                {loadingProject ? "Yükleniyor..." : getProjectScopeLabel()}
                            </span>
                        </div>
                    </div>
                </div>

                {project && (
                    <div className="project-header-progress">
                        <div className="progress-label-row">
                            <span>Tamamlanma Oranı</span>
                            <strong>%{projectProgress}</strong>
                        </div>
                        <div className="progress-bar-track">
                            <div className="progress-bar-fill" style={{ width: `${projectProgress}%` }} />
                        </div>
                    </div>
                )}
            </section>
            {projectFeedback && <InlineFeedback type={projectFeedback.type} message={projectFeedback.message} />}

            <section className="content-grid two-columns">
                {
                    canMutateTasks ? (
                        <section className="form-section">
                            <div className="section-heading">
                                <span className="eyebrow">Görev formu</span>
                                <h2>{editId ? "Görevi Güncelle" : "Yeni Görev"}</h2>
                            </div>

                            <div className="stacked-form">
                                <label>Görev başlığı</label>
                                <input
                                    className="ghost-input"
                                    placeholder="Görev başlığı"
                                    value={title}
                                    onChange={(e) => setTitle(e.target.value)}
                                />

                                <label style={{ marginTop: "16px", display: "block" }}>Açıklama</label>
                                <textarea
                                    className="ghost-input"
                                    placeholder="Açıklama"
                                    value={description}
                                    onChange={(e) => setDescription(e.target.value)}
                                />

                                <label style={{ marginTop: "16px", display: "block" }}>Durum</label>
                                <select
                                    className="ghost-input"
                                    value={status}
                                    onChange={(e) => setStatus(e.target.value as TaskStatus)}
                                >
                                    <option value="BEKLIYOR">Bekliyor</option>
                                    <option value="DEVAM_EDIYOR">Devam Ediyor</option>
                                    <option value="TAMAMLANDI">Tamamlandı</option>
                                </select>

                                <label style={{ marginTop: "16px", display: "block" }}>Öncelik</label>
                                <select
                                    className="ghost-input"
                                    value={priority}
                                    onChange={(e) => setPriority(e.target.value as TaskPriority)}
                                >
                                    <option value="LOW">Düşük</option>
                                    <option value="MEDIUM">Orta</option>
                                    <option value="HIGH">Yüksek</option>
                                    <option value="URGENT">Acil</option>
                                </select>

                                <label style={{ marginTop: "16px", display: "block" }}>Son Tarih</label>
                                <input
                                    className="ghost-input"
                                    type="date"
                                    value={dueDate}
                                    onChange={(e) => setDueDate(e.target.value)}
                                />

                                {
                                    canAssignTasks && (
                                        <>
                                            <label style={{ marginTop: "16px", display: "block" }} htmlFor="task-assignee">Atanan Kişi</label>
                                            <div style={{ position: "relative" }}>
                                                <input
                                                    className="ghost-input"
                                                    id="task-assignee"
                                                    placeholder="Kullanıcı adı veya e-posta ile ara..."
                                                    type="text"
                                                    value={assigneeSearch}
                                                    onChange={(e) => handleAssigneeSearchChange(e.target.value)}
                                                    autoComplete="off"
                                                />
                                                {assigneeResults.length > 0 && (
                                                    <div className="autocomplete-list">
                                                        {assigneeResults.map(member => (
                                                            <button
                                                                className="autocomplete-option"
                                                                key={member.userId}
                                                                type="button"
                                                                onClick={() => selectAssignee(member)}
                                                                style={{ display: "flex", flexDirection: "column", alignItems: "flex-start", gap: "2px", padding: "8px 12px" }}
                                                            >
                                                                <div style={{ fontWeight: 500 }}>{member.userName}</div>
                                                                <div style={{ fontSize: "0.85em", color: "var(--text-muted, #888)" }}>
                                                                    @{member.username} {member.userEmail && `· ${member.userEmail}`}
                                                                </div>
                                                            </button>
                                                        ))}
                                                    </div>
                                                )}
                                            </div>
                                        </>
                                    )
                                }

                                <div className="button-row" style={{ marginTop: "24px" }}>
                                    <button className="button button-primary" onClick={saveTask} disabled={savingTask}>
                                        {savingTask ? "Kaydediliyor..." : editId ? "Güncelle" : "Görev Ekle"}
                                    </button>

                                    <button className="button button-secondary" onClick={clearForm} disabled={savingTask}>
                                        Temizle
                                    </button>
                                </div>
                                {taskFormFeedback && <InlineFeedback type={taskFormFeedback.type} message={taskFormFeedback.message} />}
                            </div>
                        </section>
                    ) : (
                        <section className="form-section">
                            <div className="section-heading">
                                <span className="eyebrow">Görev formu</span>
                                <h2>Görüntüleme Modu</h2>
                            </div>
                            <p className="empty-state app-empty-state">Bu takım projesindeki görevleri görüntüleyebilirsiniz.</p>
                        </section>
                    )
                }

                <section className="form-section tasks-panel">
                    <div className="section-heading">
                        <span className="eyebrow">Akış</span>
                        <h2>Görevler</h2>
                    </div>

                    <div className="task-filter-panel" aria-label="Görev filtreleri">
                        <div className="task-filter-grid">
                            <div>
                                <label htmlFor="task-search">Görev ara</label>
                                <input
                                    className="ghost-input"
                                    id="task-search"
                                    type="search"
                                    placeholder="Başlık veya açıklama ara"
                                    value={taskSearch}
                                    onChange={(event) => setTaskSearch(event.target.value)}
                                />
                            </div>
                            <div>
                                <label htmlFor="task-status-filter">Durum</label>
                                <select
                                    className="ghost-input"
                                    id="task-status-filter"
                                    value={statusFilter}
                                    onChange={(event) => setStatusFilter(event.target.value as StatusFilter)}
                                >
                                    <option value="ALL">Tümü</option>
                                    <option value="BEKLIYOR">Bekliyor</option>
                                    <option value="DEVAM_EDIYOR">Devam Ediyor</option>
                                    <option value="TAMAMLANDI">Tamamlandı</option>
                                </select>
                            </div>
                            <div>
                                <label htmlFor="task-priority-filter">Öncelik</label>
                                <select
                                    className="ghost-input"
                                    id="task-priority-filter"
                                    value={priorityFilter}
                                    onChange={(event) => setPriorityFilter(event.target.value as PriorityFilter)}
                                >
                                    <option value="ALL">Tümü</option>
                                    <option value="LOW">Düşük</option>
                                    <option value="MEDIUM">Orta</option>
                                    <option value="HIGH">Yüksek</option>
                                    <option value="URGENT">Acil</option>
                                </select>
                            </div>
                            <div>
                                <label htmlFor="task-due-date-filter">Son tarih</label>
                                <select
                                    className="ghost-input"
                                    id="task-due-date-filter"
                                    value={dueDateFilter}
                                    onChange={(event) => setDueDateFilter(event.target.value as DueDateFilter)}
                                >
                                    <option value="ALL">Tümü</option>
                                    <option value="OVERDUE">Gecikmiş</option>
                                    <option value="TODAY">Bugün</option>
                                    <option value="UPCOMING">Yaklaşan</option>
                                    <option value="NO_DATE">Tarihsiz</option>
                                </select>
                            </div>
                            <div>
                                <label htmlFor="task-sort">Sıralama</label>
                                <select
                                    className="ghost-input"
                                    id="task-sort"
                                    value={sortOption}
                                    onChange={(event) => setSortOption(event.target.value as SortOption)}
                                >
                                    <option value="NEWEST">En Yeni</option>
                                    <option value="OLDEST">En Eski</option>
                                    <option value="DUE_DATE_ASC">Son Tarih Yakın</option>
                                    <option value="PRIORITY_DESC">Öncelik Yüksek</option>
                                    <option value="PRIORITY_ASC">Öncelik Düşük</option>
                                    <option value="TITLE_ASC">Başlık A-Z</option>
                                </select>
                            </div>
                        </div>

                        {
                            hasActiveTaskFilters && (
                                <button className="button button-secondary" type="button" onClick={resetTaskFilters}>
                                    Filtreleri Temizle
                                </button>
                            )
                        }
                    </div>

                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "20px", marginTop: "15px" }}>
                        <h3 style={{ margin: 0 }}>Görevler ({filteredTasks.length})</h3>
                        <div className="view-toggle-container">
                            <button
                                type="button"
                                className={`button ${viewMode === "list" ? "button-primary" : "button-secondary"}`}
                                onClick={() => setViewMode("list")}
                            >
                                Liste
                            </button>
                            <button
                                type="button"
                                className={`button ${viewMode === "kanban" ? "button-primary" : "button-secondary"}`}
                                onClick={() => setViewMode("kanban")}
                            >
                                Kanban
                            </button>
                        </div>
                    </div>

                    {
                        loadingTasks ? (
                            <p className="empty-state app-empty-state">Görevler yükleniyor...</p>
                        ) : taskListFeedback?.type === "error" ? (
                            <InlineFeedback type={taskListFeedback.type} message={taskListFeedback.message} />
                        ) : tasks.length === 0 ? (
                            <p className="empty-state app-empty-state">Henüz görev bulunmuyor.</p>
                        ) : filteredTasks.length === 0 ? (
                            <p className="empty-state app-empty-state">Seçilen kriterlere uygun görev bulunamadı.</p>
                        ) : (
                            <>
                                {taskListFeedback && <InlineFeedback type={taskListFeedback.type} message={taskListFeedback.message} />}
                                {viewMode === "list" ? (
                                    <div style={{ display: 'flex', flexDirection: 'column', gap: '15px' }}>
                                        {filteredTasks.map(task => renderTaskCard(task))}
                                    </div>
                                ) : (
                                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: '20px', marginTop: '15px', alignItems: 'start' }}>
                                        {/* Kolon 1: BEKLIYOR */}
                                        <div style={{ backgroundColor: 'rgba(255,255,255,0.02)', padding: '15px', borderRadius: '8px', border: '1px solid rgba(255,255,255,0.05)' }}>
                                            <h3 style={{ borderBottom: '2px solid var(--text-secondary)', paddingBottom: '8px', marginBottom: '15px', display: 'flex', justifyContent: 'space-between' }}>
                                                <span>Bekliyor</span>
                                                <span style={{ fontSize: '0.9rem', color: 'var(--text-secondary)' }}>
                                                    {filteredTasks.filter(t => t.status === "BEKLIYOR").length}
                                                </span>
                                            </h3>
                                            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                                                {filteredTasks.filter(t => t.status === "BEKLIYOR").map(task => renderTaskCard(task))}
                                                {filteredTasks.filter(t => t.status === "BEKLIYOR").length === 0 && (
                                                    <p style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', textAlign: 'center', margin: '20px 0' }}>Görev yok</p>
                                                )}
                                            </div>
                                        </div>

                                        {/* Kolon 2: DEVAM_EDIYOR */}
                                        <div style={{ backgroundColor: 'rgba(255,255,255,0.02)', padding: '15px', borderRadius: '8px', border: '1px solid rgba(255,255,255,0.05)' }}>
                                            <h3 style={{ borderBottom: '2px solid #2563eb', paddingBottom: '8px', marginBottom: '15px', display: 'flex', justifyContent: 'space-between' }}>
                                                <span>Devam Ediyor</span>
                                                <span style={{ fontSize: '0.9rem', color: 'var(--text-secondary)' }}>
                                                    {filteredTasks.filter(t => t.status === "DEVAM_EDIYOR").length}
                                                </span>
                                            </h3>
                                            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                                                {filteredTasks.filter(t => t.status === "DEVAM_EDIYOR").map(task => renderTaskCard(task))}
                                                {filteredTasks.filter(t => t.status === "DEVAM_EDIYOR").length === 0 && (
                                                    <p style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', textAlign: 'center', margin: '20px 0' }}>Görev yok</p>
                                                )}
                                            </div>
                                        </div>

                                        {/* Kolon 3: TAMAMLANDI */}
                                        <div style={{ backgroundColor: 'rgba(255,255,255,0.02)', padding: '15px', borderRadius: '8px', border: '1px solid rgba(255,255,255,0.05)' }}>
                                            <h3 style={{ borderBottom: '2px solid #16a34a', paddingBottom: '8px', marginBottom: '15px', display: 'flex', justifyContent: 'space-between' }}>
                                                <span>Tamamlandı</span>
                                                <span style={{ fontSize: '0.9rem', color: 'var(--text-secondary)' }}>
                                                    {filteredTasks.filter(t => t.status === "TAMAMLANDI").length}
                                                </span>
                                            </h3>
                                            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                                                {filteredTasks.filter(t => t.status === "TAMAMLANDI").map(task => renderTaskCard(task))}
                                                {filteredTasks.filter(t => t.status === "TAMAMLANDI").length === 0 && (
                                                    <p style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', textAlign: 'center', margin: '20px 0' }}>Görev yok</p>
                                                )}
                                            </div>
                                        </div>
                                    </div>
                                )}
                            </>
                        )
                    }
                </section>
            </section>
            <ConfirmModal
                open={taskToDelete !== null}
                title="Görevi sil"
                message={`"${taskToDelete?.title ?? "Bu görev"}" adlı görev kalıcı olarak silinecek. Devam etmek istiyor musunuz?`}
                confirmLabel={deletingTask ? "Siliniyor" : "Sil"}
                variant="danger"
                loading={deletingTask}
                errorMessage={deleteFeedback}
                onConfirm={confirmDeleteTask}
                onCancel={() => {
                    setDeleteFeedback("");
                    setTaskToDelete(null);
                }}
            />
            {
                rejectAssignment && (
                    <div className="confirm-modal-backdrop" role="presentation">
                        <div
                            className="confirm-modal task-reject-modal"
                            role="dialog"
                            aria-modal="true"
                            aria-labelledby="reject-assignment-title"
                        >
                            <h2 id="reject-assignment-title">Görevi reddet</h2>
                            <p>Bu görevi neden kabul edemediğinizi belirtin.</p>

                            <label htmlFor="reject-assignment-reason">Mazeret</label>
                            <textarea
                                id="reject-assignment-reason"
                                maxLength={500}
                                value={rejectAssignment.reason}
                                onChange={(event) => setRejectAssignment({
                                    ...rejectAssignment,
                                    reason: event.target.value,
                                    error: ""
                                })}
                                placeholder="Mazeret"
                            />
                            <span className="form-helper">{rejectAssignment.reason.length}/500</span>

                            {rejectAssignment.error && (
                                <InlineFeedback type="error" message={rejectAssignment.error} />
                            )}

                            <div className="button-row">
                                <button
                                    className="button button-secondary"
                                    type="button"
                                    disabled={rejectAssignment.submitting}
                                    onClick={() => setRejectAssignment(null)}
                                >
                                    İptal
                                </button>
                                <button
                                    className="button button-danger"
                                    type="button"
                                    disabled={rejectAssignment.submitting}
                                    onClick={submitRejectAssignment}
                                >
                                    {rejectAssignment.submitting ? "Reddediliyor..." : "Görevi Reddet"}
                                </button>
                            </div>
                        </div>
                    </div>
                )
            }
            {
                selectedTaskDetail && (
                    <TaskDetailModal
                        open={selectedTaskDetail !== null}
                        task={selectedTaskDetail}
                        onClose={() => setSelectedTaskDetail(null)}
                    />
                )
            }
        </main>
    );
}

function getLocalDateValue() {
    const now = new Date();
    const offsetDate = new Date(now.getTime() - now.getTimezoneOffset() * 60_000);
    return offsetDate.toISOString().slice(0, 10);
}

function addDaysToDateValue(value: string, days: number) {
    const [year, month, day] = value.split("-").map(Number);
    const date = new Date(year, month - 1, day);
    date.setDate(date.getDate() + days);
    const offsetDate = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
    return offsetDate.toISOString().slice(0, 10);
}

function compareTasks(firstTask: Task, secondTask: Task, sortOption: SortOption) {
    if (sortOption === "OLDEST") {
        return getDateTime(firstTask.createdAt) - getDateTime(secondTask.createdAt);
    }

    if (sortOption === "DUE_DATE_ASC") {
        return compareDueDates(firstTask, secondTask);
    }

    if (sortOption === "PRIORITY_DESC") {
        return getPriorityWeight(secondTask.priority) - getPriorityWeight(firstTask.priority);
    }

    if (sortOption === "PRIORITY_ASC") {
        return getPriorityWeight(firstTask.priority) - getPriorityWeight(secondTask.priority);
    }

    if (sortOption === "TITLE_ASC") {
        return firstTask.title.localeCompare(secondTask.title, "tr-TR", { sensitivity: "base" });
    }

    return getDateTime(secondTask.createdAt) - getDateTime(firstTask.createdAt);
}

function compareDueDates(firstTask: Task, secondTask: Task) {
    if (firstTask.dueDate === null && secondTask.dueDate === null) {
        return getDateTime(secondTask.createdAt) - getDateTime(firstTask.createdAt);
    }

    if (firstTask.dueDate === null) {
        return 1;
    }

    if (secondTask.dueDate === null) {
        return -1;
    }

    const dateComparison = firstTask.dueDate.localeCompare(secondTask.dueDate);

    if (dateComparison !== 0) {
        return dateComparison;
    }

    return getDateTime(secondTask.createdAt) - getDateTime(firstTask.createdAt);
}

function getDateTime(value: string) {
    const time = new Date(value).getTime();
    return Number.isNaN(time) ? 0 : time;
}

function getPriorityWeight(priority: TaskPriority) {
    const weights: Record<TaskPriority, number> = {
        LOW: 1,
        MEDIUM: 2,
        HIGH: 3,
        URGENT: 4
    };

    return weights[priority];
}

export default ProjectDetails;
