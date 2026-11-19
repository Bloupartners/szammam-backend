package com.szammam.identity.domain;

import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Every account: customer, vendor, courier, admin. Soft-deleted rows are hidden from all queries. */
@Entity
@Table(name = "users")
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(name = "phone_number", nullable = false, columnDefinition = "phone_e164")
    private String phoneNumber;

    @Column(length = 255)
    private String email;

    @Column(name = "phone_verified_at")
    private Instant phoneVerifiedAt;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Column(nullable = false, columnDefinition = "user_status")
    private UserStatus status = UserStatus.PENDING;

    @Column(nullable = false, length = 5)
    private String locale = "pl";

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<UserRole> roles = new HashSet<>();

    public User(String fullName, String phoneNumber) {
        this.fullName = fullName;
        this.phoneNumber = phoneNumber;
    }

    public Optional<UserRole> findRole(String roleCode) {
        return roles.stream().filter(r -> r.getRole().getCode().equals(roleCode)).findFirst();
    }

    public boolean hasRole(String roleCode) {
        return findRole(roleCode).isPresent();
    }

    /** Grants the role if the user does not have it yet; returns the (new or existing) link. */
    public UserRole grantRole(Role role, UUID grantedBy) {
        return findRole(role.getCode()).orElseGet(() -> {
            UserRole userRole = new UserRole(this, role, grantedBy);
            roles.add(userRole);
            return userRole;
        });
    }

    public boolean revokeRole(String roleCode) {
        return roles.removeIf(r -> r.getRole().getCode().equals(roleCode));
    }

    public void markDeleted(Instant now) {
        this.deletedAt = now;
    }
}
