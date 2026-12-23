package com.teamtime.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.teamtime.dto.AdminPageResponse;
import com.teamtime.dto.AdminStatsResponse;
import com.teamtime.dto.AdminTeamResponse;
import com.teamtime.dto.AdminUpdateRoleRequest;
import com.teamtime.dto.AdminUserResponse;
import com.teamtime.service.AdminService;

import jakarta.validation.Valid;

/** Yalnızca ROLE_ADMIN erişebilir (bkz. SecurityConfig: /api/admin/**). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/stats")
    public ResponseEntity<AdminStatsResponse> getStats() {
        return ResponseEntity.ok(adminService.getStats());
    }

    @GetMapping("/users")
    public ResponseEntity<AdminPageResponse<AdminUserResponse>> getUsers(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(adminService.searchUsers(search, page, size));
    }

    @PutMapping("/users/{userId}/block")
    public ResponseEntity<AdminUserResponse> blockUser(@PathVariable Long userId, Authentication authentication) {
        Long currentUserId = (Long) authentication.getPrincipal();
        return ResponseEntity.ok(adminService.blockUser(userId, currentUserId));
    }

    @PutMapping("/users/{userId}/unblock")
    public ResponseEntity<AdminUserResponse> unblockUser(@PathVariable Long userId) {
        return ResponseEntity.ok(adminService.unblockUser(userId));
    }

    @PutMapping("/users/{userId}/role")
    public ResponseEntity<AdminUserResponse> updateRole(
            @PathVariable Long userId,
            @Valid @RequestBody AdminUpdateRoleRequest request,
            Authentication authentication
    ) {
        Long currentUserId = (Long) authentication.getPrincipal();
        return ResponseEntity.ok(adminService.updateRole(userId, request.getRole(), currentUserId));
    }

    @GetMapping("/teams")
    public ResponseEntity<AdminPageResponse<AdminTeamResponse>> getTeams(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(adminService.getTeams(page, size));
    }
}
