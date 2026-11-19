package com.szammam.identity.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.identity.domain.Device;
import com.szammam.identity.service.DeviceService;
import com.szammam.identity.web.dto.DeviceDtos.DeviceResponse;
import com.szammam.identity.web.dto.DeviceDtos.RegisterDeviceRequest;
import com.szammam.identity.web.dto.DeviceDtos.UpdateDeviceRequest;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceService deviceService;

    @PostMapping("/users/{userId}/devices")
    public ResponseEntity<DeviceResponse> register(@PathVariable UUID userId,
            @Valid @RequestBody RegisterDeviceRequest request) {
        Device device = deviceService.register(userId, request.platform(), request.pushToken(), request.appVersion());
        return ResponseEntity.created(URI.create("/api/v1/devices/" + device.getId()))
                .body(DeviceResponse.from(device));
    }

    @GetMapping("/users/{userId}/devices")
    public List<DeviceResponse> list(@PathVariable UUID userId) {
        return deviceService.listForUser(userId).stream().map(DeviceResponse::from).toList();
    }

    @GetMapping("/devices/{id}")
    public DeviceResponse get(@PathVariable UUID id) {
        return DeviceResponse.from(deviceService.get(id));
    }

    @PatchMapping("/devices/{id}")
    public DeviceResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDeviceRequest request) {
        return DeviceResponse.from(deviceService.update(id, request.pushToken(), request.appVersion()));
    }

    @DeleteMapping("/devices/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        deviceService.delete(id);
    }
}
