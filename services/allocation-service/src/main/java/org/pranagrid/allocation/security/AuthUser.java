package org.pranagrid.allocation.security;

import java.util.UUID;

public record AuthUser(
        UUID userId,
        String email,
        Role role,
        UUID hospitalId
) {
    public boolean isSuperAdmin() {
        return role == Role.SUPER_ADMIN;
    }
}
