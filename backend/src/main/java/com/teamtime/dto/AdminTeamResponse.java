package com.teamtime.dto;

import java.time.LocalDateTime;

public record AdminTeamResponse(
        Long id,
        String name,
        LocalDateTime createdDate,
        Long ownerId,
        String ownerName,
        String ownerUsername,
        long memberCount,
        long projectCount
) {
}
