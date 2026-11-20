package com.szammam.identity.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A change of a user's own name or e-mail waiting for confirmation (e-mail link, SMS code or OWNER approval). */
@Entity
@Table(name = "profile_changes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProfileChange {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false, columnDefinition = "profile_field_type")
    private ProfileField field;

    @Column(name = "new_value", nullable = false, updatable = false, length = 255)
    private String newValue;

    @Column(nullable = false, updatable = false, columnDefinition = "confirmation_type")
    private ConfirmationType confirmation;

    /** SHA-256 of the e-mailed link token; only for {@link ConfirmationType#EMAIL_LINK}. */
    @Column(name = "token_hash", unique = true, updatable = false, length = 64)
    private String tokenHash;

    @Column(nullable = false, columnDefinition = "profile_change_status")
    private ProfileChangeStatus status = ProfileChangeStatus.PENDING;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public ProfileChange(UUID userId, ProfileField field, String newValue, ConfirmationType confirmation,
            String tokenHash, Instant expiresAt) {
        this.userId = userId;
        this.field = field;
        this.newValue = newValue;
        this.confirmation = confirmation;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    /** Pending and not expired. */
    public boolean isOpen(Instant now) {
        return status == ProfileChangeStatus.PENDING && now.isBefore(expiresAt);
    }

    public void decide(ProfileChangeStatus outcome, UUID by, Instant now) {
        if (outcome == ProfileChangeStatus.PENDING || status != ProfileChangeStatus.PENDING) {
            throw new IllegalStateException("Change " + id + " is " + status + ", cannot become " + outcome);
        }
        this.status = outcome;
        this.decidedBy = by;
        this.decidedAt = now;
    }
}
