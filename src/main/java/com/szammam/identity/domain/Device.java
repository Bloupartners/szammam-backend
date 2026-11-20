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
import lombok.Setter;

/** Mobile or web install of a user, with its push token. The user is referenced by id (FK cascades deletes). */
@Entity
@Table(name = "devices")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Device {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, columnDefinition = "device_platform")
    private DevicePlatform platform;

    @Column(name = "push_token", unique = true, length = 255)
    private String pushToken;

    @Column(name = "app_version", length = 20)
    private String appVersion;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Device(UUID userId, DevicePlatform platform) {
        this.userId = userId;
        this.platform = platform;
    }
}
