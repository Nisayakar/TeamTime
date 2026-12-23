package com.teamtime.dto;

import com.teamtime.entity.SystemRole;

/** Yönetici ekranı için kullanıcı özeti; şifre gibi hassas alanlar bilerek yoktur. */
public record AdminUserResponse(
        Long id,
        String name,
        String surname,
        String username,
        String email,
        SystemRole systemRole,
        boolean blocked
) {
}
