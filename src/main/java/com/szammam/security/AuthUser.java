package com.szammam.security;

import java.util.Set;
import java.util.UUID;

import com.szammam.identity.domain.Role;

/** The signed-in user of a request: id, current session, surface, and roles as they are in the database now. */
public record AuthUser(UUID id, UUID sessionId, Surface surface, Set<String> roles) {

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    /** OWNER rights; like every admin right, they apply only on the admin panel. */
    public boolean isOwner() {
        return surface == Surface.ADMIN && hasRole(Role.OWNER);
    }

    /**
     * ADMIN or OWNER acting on the admin panel. The same account on the partners panel acts as a vendor only, so
     * admin rules never leak into the vendor panel.
     */
    public boolean isAdmin() {
        return surface == Surface.ADMIN && (hasRole(Role.ADMIN) || hasRole(Role.OWNER));
    }
}
