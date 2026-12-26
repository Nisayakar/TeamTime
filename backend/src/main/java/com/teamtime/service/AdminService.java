package com.teamtime.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.teamtime.dto.AdminPageResponse;
import com.teamtime.dto.AdminStatsResponse;
import com.teamtime.dto.AdminTeamResponse;
import com.teamtime.dto.AdminUserResponse;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.User;
import com.teamtime.exception.ConflictException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;

import jakarta.transaction.Transactional;

@Service
public class AdminService {

    static final int MAX_PAGE_SIZE = 100;
    static final int DEFAULT_PAGE_SIZE = 20;

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;

    public AdminService(
            UserRepository userRepository,
            TeamRepository teamRepository,
            ProjectRepository projectRepository,
            TaskRepository taskRepository
    ) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
    }

    public AdminStatsResponse getStats() {
        return new AdminStatsResponse(
                userRepository.count(),
                userRepository.countByBlockedTrue(),
                teamRepository.count(),
                projectRepository.count(),
                taskRepository.count());
    }

    public AdminPageResponse<AdminUserResponse> searchUsers(String search, int page, int size) {
        String term = search == null ? "" : search.trim();
        Pageable pageable = pageRequest(page, size, Sort.by(Sort.Direction.ASC, "id"));

        return AdminPageResponse.from(userRepository.searchForAdmin(term, pageable).map(this::toResponse));
    }

    public AdminPageResponse<AdminTeamResponse> getTeams(int page, int size) {
        Pageable pageable = pageRequest(page, size, Sort.by(Sort.Direction.DESC, "id"));

        return AdminPageResponse.from(teamRepository.findAdminOverview(pageable));
    }

    @Transactional
    public AdminUserResponse blockUser(Long targetUserId, Long currentUserId) {
        User target = findUser(targetUserId);

        if (target.getId().equals(currentUserId)) {
            throw new ConflictException("Kendi hesabınızı engelleyemezsiniz.");
        }

        target.setBlocked(true);
        return toResponse(userRepository.save(target));
    }

    @Transactional
    public AdminUserResponse unblockUser(Long targetUserId) {
        User target = findUser(targetUserId);

        target.setBlocked(false);
        return toResponse(userRepository.save(target));
    }

    @Transactional
    public AdminUserResponse updateRole(Long targetUserId, SystemRole newRole, Long currentUserId) {
        User target = findUser(targetUserId);

        if (target.getSystemRole() == SystemRole.ADMIN && newRole == SystemRole.USER) {
            if (userRepository.countBySystemRole(SystemRole.ADMIN) <= 1) {
                throw new ConflictException("Son yönetici USER yapılamaz; sistemde en az bir yönetici kalmalıdır.");
            }
            if (target.getId().equals(currentUserId)) {
                throw new ConflictException("Kendi yönetici rolünüzü kaldıramazsınız.");
            }
        }

        target.setSystemRole(newRole);
        return toResponse(userRepository.save(target));
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı bulunamadı."));
    }

    /** Negatif ve aşırı değerler güvenli sınıra çekilir: veritabanı offset'i (page * size) int'e sığmalı. */
    private Pageable pageRequest(int page, int size, Sort sort) {
        int safeSize = normalizeSize(size);
        int safePage = Math.min(Math.max(page, 0), Integer.MAX_VALUE / safeSize);
        return PageRequest.of(safePage, safeSize, sort);
    }

    private int normalizeSize(int size) {
        if (size <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private AdminUserResponse toResponse(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getName(),
                user.getSurname(),
                user.getUsername(),
                user.getEmail(),
                user.getSystemRole(),
                user.isBlocked());
    }
}
