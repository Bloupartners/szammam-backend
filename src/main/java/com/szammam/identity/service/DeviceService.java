package com.szammam.identity.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.Device;
import com.szammam.identity.domain.DevicePlatform;
import com.szammam.identity.repository.DeviceRepository;

import lombok.RequiredArgsConstructor;

/** Devices are always accessed through their owner: another user's device is reported as not found. */
@Service
@RequiredArgsConstructor
@Transactional
public class DeviceService {

    private final DeviceRepository deviceRepository;
    private final SessionService sessionService;
    private final Clock clock;

    /**
     * Registers this install and links the current session to it (so deleting the device signs it out). A push token
     * identifies one physical install: if it is already known, that row is moved to this user and updated, and the
     * previous owner's sessions are unlinked from it.
     */
    public Device register(UUID userId, UUID sessionId, DevicePlatform platform, String pushToken, String appVersion) {
        Device device = pushToken == null ? null : deviceRepository.findByPushToken(pushToken).orElse(null);
        if (device == null) {
            device = new Device(userId, platform);
            device.setPushToken(pushToken);
        } else {
            if (!device.getUserId().equals(userId)) {
                // The install changed hands (or someone presented a known push token): the previous owner's
                // sessions are unlinked, so deleting the device later cannot sign them out.
                sessionService.detachDeviceFromOtherUsers(device.getId(), userId);
            }
            device.setUserId(userId);
            device.setPlatform(platform);
        }
        device.setAppVersion(appVersion);
        device.setLastSeenAt(clock.instant());
        deviceRepository.saveAndFlush(device);
        if (sessionId != null) {
            sessionService.attachDevice(sessionId, device.getId());
        }
        return device;
    }

    @Transactional(readOnly = true)
    public List<Device> listForUser(UUID userId) {
        return deviceRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public Device getOwned(UUID userId, UUID id) {
        return deviceRepository.findById(id)
                .filter(device -> device.getUserId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Device", id));
    }

    /** Partial update; every call also counts as a heartbeat ({@code last_seen_at = now}). */
    public Device update(UUID userId, UUID id, String pushToken, String appVersion) {
        Device device = getOwned(userId, id);
        if (pushToken != null && !pushToken.equals(device.getPushToken())) {
            if (deviceRepository.findByPushToken(pushToken).isPresent()) {
                throw ApiException.conflict("push_token_taken", "Push token belongs to another device");
            }
            device.setPushToken(pushToken);
        }
        if (appVersion != null) {
            device.setAppVersion(appVersion);
        }
        device.setLastSeenAt(clock.instant());
        return deviceRepository.saveAndFlush(device);
    }

    /** Deleting a device also deletes its sessions (database cascade). */
    public void delete(UUID userId, UUID id) {
        deviceRepository.delete(getOwned(userId, id));
        deviceRepository.flush();
    }
}
