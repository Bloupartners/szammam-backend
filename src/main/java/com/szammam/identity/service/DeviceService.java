package com.szammam.identity.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.Device;
import com.szammam.identity.domain.DevicePlatform;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.DeviceRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class DeviceService {

    private final DeviceRepository deviceRepository;
    private final UserService userService;
    private final Clock clock;

    /**
     * Registers a device. A push token identifies one physical install, so if it is already known the existing
     * row is moved to this user and updated instead of failing on the unique constraint.
     */
    public Device register(UUID userId, DevicePlatform platform, String pushToken, String appVersion) {
        User user = userService.get(userId);
        Device device = pushToken == null ? null : deviceRepository.findByPushToken(pushToken).orElse(null);
        if (device == null) {
            device = new Device(user, platform);
            device.setPushToken(pushToken);
        } else {
            device.setUser(user);
            device.setPlatform(platform);
        }
        device.setAppVersion(appVersion);
        device.setLastSeenAt(clock.instant());
        return deviceRepository.saveAndFlush(device);
    }

    @Transactional(readOnly = true)
    public List<Device> listForUser(UUID userId) {
        userService.get(userId);
        return deviceRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public Device get(UUID id) {
        return deviceRepository.findById(id).orElseThrow(() -> ApiException.notFound("Device", id));
    }

    /** Partial update; every call also counts as a heartbeat ({@code last_seen_at = now}). */
    public Device update(UUID id, String pushToken, String appVersion) {
        Device device = get(id);
        if (pushToken != null && !pushToken.equals(device.getPushToken())) {
            deviceRepository.findByPushToken(pushToken).ifPresent(other -> {
                throw ApiException.conflict("push_token_taken", "Push token belongs to another device");
            });
            device.setPushToken(pushToken);
        }
        if (appVersion != null) {
            device.setAppVersion(appVersion);
        }
        device.setLastSeenAt(clock.instant());
        return deviceRepository.saveAndFlush(device);
    }

    public void delete(UUID id) {
        deviceRepository.delete(get(id));
    }
}
