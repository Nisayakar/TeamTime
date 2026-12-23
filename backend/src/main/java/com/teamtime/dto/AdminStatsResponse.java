package com.teamtime.dto;

public record AdminStatsResponse(
        long userCount,
        long blockedUserCount,
        long teamCount,
        long projectCount,
        long taskCount
) {
}
