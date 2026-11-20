package com.szammam.api.common;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserRole;

/**
 * One response type per role and surface, exactly as in docs/access-matrix.md: a field that a role may not read is
 * not part of its type, so it is absent from the JSON (not null).
 */
public final class UserViews {

    private UserViews() {
    }

    /** Partners panel, ADMIN and OWNER: every field. */
    public record AdminUserView(UUID id, String fullName, String phoneNumber, String email, Instant phoneVerifiedAt,
            boolean phoneVerified, String status, String locale, List<String> roles, Instant lastLoginAt,
            Instant createdAt, Instant updatedAt) {

        public static AdminUserView from(User user) {
            return new AdminUserView(user.getId(), user.getFullName(), user.getPhoneNumber(), user.getEmail(),
                    user.getPhoneVerifiedAt(), user.getPhoneVerifiedAt() != null, user.getStatus().name(),
                    user.getLocale(), roleCodes(user), user.getLastLoginAt(), user.getCreatedAt(), user.getUpdatedAt());
        }
    }

    /** Partners panel, VENDOR, own record: no status, phoneVerifiedAt or updatedAt. */
    public record VendorUserView(UUID id, String fullName, String phoneNumber, String email, boolean phoneVerified,
            String locale, List<String> roles, Instant lastLoginAt, Instant createdAt) {

        public static VendorUserView from(User user) {
            return new VendorUserView(user.getId(), user.getFullName(), user.getPhoneNumber(), user.getEmail(),
                    user.getPhoneVerifiedAt() != null, user.getLocale(), roleCodes(user), user.getLastLoginAt(),
                    user.getCreatedAt());
        }
    }

    /** Mobile app and landing, own record: no management fields, no lastLoginAt. */
    public record CustomerUserView(UUID id, String fullName, String phoneNumber, String email, boolean phoneVerified,
            String locale, List<String> roles, Instant createdAt) {

        public static CustomerUserView from(User user) {
            return new CustomerUserView(user.getId(), user.getFullName(), user.getPhoneNumber(), user.getEmail(),
                    user.getPhoneVerifiedAt() != null, user.getLocale(), roleCodes(user), user.getCreatedAt());
        }
    }

    /** Role codes in role-id order (ADMIN, VENDOR, COURIER, CUSTOMER, OWNER). */
    static List<String> roleCodes(User user) {
        return user.getRoles().stream()
                .map(UserRole::getRole)
                .sorted(Comparator.comparing(role -> role.getId()))
                .map(role -> role.getCode())
                .toList();
    }
}
