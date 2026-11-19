package com.szammam.identity.web.dto;

import java.time.Instant;
import java.util.UUID;

import com.szammam.identity.domain.Device;
import com.szammam.identity.domain.DevicePlatform;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request/response bodies for devices. */
public final class DeviceDtos {

    private DeviceDtos() {
    }

    public record RegisterDeviceRequest(
            @NotNull DevicePlatform platform,
            @Size(min = 1, max = 255) String pushToken,
            @Size(max = 20) String appVersion) {
    }

    /** Partial update; also refreshes {@code lastSeenAt}. */
    public record UpdateDeviceRequest(
            @Size(min = 1, max = 255) String pushToken,
            @Size(max = 20) String appVersion) {
    }

    public record DeviceResponse(
            UUID id,
            UUID userId,
            DevicePlatform platform,
            String pushToken,
            String appVersion,
            Instant lastSeenAt,
            Instant createdAt,
            Instant updatedAt) {

        public static DeviceResponse from(Device device) {
            return new DeviceResponse(device.getId(), device.getUser().getId(), device.getPlatform(),
                    device.getPushToken(), device.getAppVersion(), device.getLastSeenAt(), device.getCreatedAt(),
                    device.getUpdatedAt());
        }
    }
}
