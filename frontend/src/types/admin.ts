export type SystemRole = "USER" | "ADMIN";

export type AdminStats = {
    userCount: number;
    blockedUserCount: number;
    teamCount: number;
    projectCount: number;
    taskCount: number;
};

export type AdminUser = {
    id: number;
    name: string;
    surname: string;
    username: string;
    email: string;
    systemRole: SystemRole;
    blocked: boolean;
};

export type AdminTeam = {
    id: number;
    name: string;
    createdDate: string | null;
    ownerId: number | null;
    ownerName: string | null;
    ownerUsername: string | null;
    memberCount: number;
    projectCount: number;
};

export type AdminPage<T> = {
    content: T[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
    last: boolean;
};
