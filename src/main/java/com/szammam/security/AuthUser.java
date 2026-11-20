package com.szammam.security;

import java.util.Set;
import java.util.UUID;

import com.szammam.identity.domain.Role;

/** The signed-in user of a request: id, current session, surface, and roles as they are in the database now. */
public record AuthUser(UUID id, UUID sessionId, Surface surface, Set<String> roles) {

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean isOwner() {
        return hasRole(Role.OWNER);
    }

    /** ADMIN or OWNER: full user management in the partners panel. */
    public boolean isAdmin() {
        return hasRole(Role.ADMIN) || isOwner();
    }
}
