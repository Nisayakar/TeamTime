package com.teamtime.dto;

import com.teamtime.entity.SystemRole;

import jakarta.validation.constraints.NotNull;

public class AdminUpdateRoleRequest {

    @NotNull(message = "Rol boş bırakılamaz")
    private SystemRole role;

    public AdminUpdateRoleRequest() {
    }

    public AdminUpdateRoleRequest(SystemRole role) {
        this.role = role;
    }

    public SystemRole getRole() {
        return role;
    }

    public void setRole(SystemRole role) {
        this.role = role;
    }
}
