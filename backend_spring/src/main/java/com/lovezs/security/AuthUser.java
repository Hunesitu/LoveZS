package com.lovezs.security;

import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** Lightweight principal stored in the SecurityContext for each stateless request. */
@Data
@AllArgsConstructor
public class AuthUser {

    /**
     * Django's auth_user.id is a PostgreSQL {@code integer} (4-byte), unlike the
     * lovezs_* tables which use {@code bigint}. Keep this as Integer so it can be
     * passed straight into every entity FK without narrowing/boxing surprises.
     */
    private Integer id;
    private String username;
    private String email;
    private boolean staff;
    private boolean active;
    private boolean superuser;

    public boolean isAdmin() {
        return staff || superuser;
    }

    public static Optional<AuthUser> current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthUser user)) {
            return Optional.empty();
        }
        return Optional.of(user);
    }

    public static AuthUser require() {
        return current().orElseThrow(() -> new com.lovezs.common.ApiException(
                org.springframework.http.HttpStatus.UNAUTHORIZED, "请先登录"));
    }
}
