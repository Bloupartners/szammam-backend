package com.szammam.api.common;

import java.time.Instant;
import java.util.UUID;

import com.szammam.identity.domain.ClientType;
import com.szammam.identity.domain.Device;
import com.szammam.identity.domain.DevicePlatform;
import com.szammam.identity.domain.RefreshToken;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Bodies for own-account, device and session endpoints. */
public final class AccountDtos {

    public static final String LOCALE = "^[a-z]{2}(-[A-Z]{2})?$";
    public static final String NOT_BLANK = "(?s).*\\S.*";

    private AccountDtos() {
    }

    public record PhoneChangeRequest(@NotBlank @Size(max = 30) String phoneNumber) {
    }

    public record PhoneChangeVerifyRequest(
            @NotBlank @Size(max = 30) String phoneNumber,
            @NotBlank @Pattern(regexp = "\\d{4,8}", message = "must be 4-8 digits") String code) {
    }

    public record CodeSentResponse(Instant expiresAt) {
    }

    public record EmailCodeRequest(
            @NotBlank @Pattern(regexp = "\\d{4,8}", message = "must be 4-8 digits") String code) {
    }

    // ------------------------------------------------------------------ devices

    public record RegisterDeviceRequest(@NotNull DevicePlatform platform, @Size(max = 255) String pushToken,
            @Size(max = 20) String appVersion) {
    }

    public record UpdateDeviceRequest(@Size(max = 255) String pushToken, @Size(max = 20) String appVersion) {
    }

    /** Mobile, own devices: including the push token. */
    public record OwnDeviceView(UUID id, DevicePlatform platform, String pushToken, String appVersion,
            Instant lastSeenAt, Instant createdAt) {

        public static OwnDeviceView from(Device device) {
            return new OwnDeviceView(device.getId(), device.getPlatform(), device.getPushToken(),
                    device.getAppVersion(), device.getLastSeenAt(), device.getCreatedAt());
        }
    }

    /** Partners, ADMIN: devices of any user, never the push token. */
    public record AdminDeviceView(UUID id, DevicePlatform platform, String appVersion, Instant lastSeenAt,
            Instant createdAt) {

        public static AdminDeviceView from(Device device) {
            return new AdminDeviceView(device.getId(), device.getPlatform(), device.getAppVersion(),
                    device.getLastSeenAt(), device.getCreatedAt());
        }
    }

    // ------------------------------------------------------------------ sessions

    /** An active session. The token itself is never returned after sign-in / refresh. */
    public record SessionView(UUID id, ClientType clientType, UUID deviceId, Instant createdAt, Instant expiresAt,
            boolean current) {

        public static SessionView from(RefreshToken token, UUID currentSessionId) {
            return new SessionView(token.getId(), token.getClientType(), token.getDeviceId(), token.getCreatedAt(),
                    token.getExpiresAt(), token.getId().equals(currentSessionId));
        }
    }
}
