package com.szammam.identity.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserRole;
import com.szammam.identity.domain.UserStatus;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request/response bodies for /api/v1/users. */
public final class UserDtos {

    /** E.164-style phone number, e.g. +48123456789. */
    public static final String PHONE_REGEX = "^\\+[1-9]\\d{6,14}$";
    /** Language tag that fits the 5-char column, e.g. pl, en, pl-PL. */
    public static final String LOCALE_REGEX = "^[a-z]{2}(-[A-Z]{2})?$";
    public static final String ROLE_REGEX = "^[A-Z_]{1,30}$";

    private UserDtos() {
    }

    public record CreateUserRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "must be in E.164 format, e.g. +48123456789") String phoneNumber,
            @Email @Size(max = 255) String email,
            @Size(min = 8, max = 72) String password,
            @Pattern(regexp = LOCALE_REGEX) String locale,
            Set<@Pattern(regexp = ROLE_REGEX) String> roles) {
    }

    /** Partial update: null fields are left unchanged. Phone changes go through the OTP phone_change flow. */
    public record UpdateUserRequest(
            @Size(min = 1, max = 120) String fullName,
            @Email @Size(max = 255) String email,
            @Pattern(regexp = LOCALE_REGEX) String locale,
            UserStatus status) {
    }

    public record GrantRoleRequest(UUID grantedBy) {
    }

    public record UserResponse(
            UUID id,
            String fullName,
            String phoneNumber,
            String email,
            boolean phoneVerified,
            Instant phoneVerifiedAt,
            UserStatus status,
            String locale,
            List<String> roles,
            Instant lastLoginAt,
            Instant createdAt,
            Instant updatedAt) {

        public static UserResponse from(User user) {
            List<String> roles = user.getRoles().stream()
                    .map(r -> r.getRole().getCode())
                    .sorted()
                    .toList();
            return new UserResponse(user.getId(), user.getFullName(), user.getPhoneNumber(), user.getEmail(),
                    user.getPhoneVerifiedAt() != null, user.getPhoneVerifiedAt(), user.getStatus(), user.getLocale(),
                    roles, user.getLastLoginAt(), user.getCreatedAt(), user.getUpdatedAt());
        }
    }

    public record UserRoleResponse(String code, String name, UUID grantedBy, Instant grantedAt) {

        public static UserRoleResponse from(UserRole userRole) {
            return new UserRoleResponse(userRole.getRole().getCode(), userRole.getRole().getName(),
                    userRole.getGrantedBy(), userRole.getGrantedAt());
        }
    }
}
