package com.szammam.identity.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.identity.domain.Device;

public interface DeviceRepository extends JpaRepository<Device, UUID> {

    List<Device> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<Device> findByPushToken(String pushToken);
}
