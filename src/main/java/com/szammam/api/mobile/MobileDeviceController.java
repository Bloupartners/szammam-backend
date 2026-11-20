package com.szammam.api.mobile;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AccountDtos.OwnDeviceView;
import com.szammam.api.common.AccountDtos.RegisterDeviceRequest;
import com.szammam.api.common.AccountDtos.UpdateDeviceRequest;
import com.szammam.identity.service.DeviceService;
import com.szammam.security.AuthUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.szammam.api.docs.ApiErrors;

/** The signed-in user's own devices (register, heartbeat, delete). */
@Tag(name = "Devices", description = "Own app installs and push tokens")
@RestController
@RequestMapping("/api/mobile/v1/devices")
@RequiredArgsConstructor
class MobileDeviceController {

    private final DeviceService deviceService;

    @Operation(summary = "Own devices")
    @GetMapping
    List<OwnDeviceView> list(@AuthenticationPrincipal AuthUser me) {
        return deviceService.listForUser(me.id()).stream().map(OwnDeviceView::from).toList();
    }

    /** Registers this install and links the current session to it. */
    @Operation(summary = "Register this install", description = "Ties the current session to the device. A push token that is already known moves that device to this user.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    OwnDeviceView register(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody RegisterDeviceRequest request) {
        return OwnDeviceView.from(deviceService.register(me.id(), me.sessionId(), request.platform(),
                request.pushToken(), request.appVersion()));
    }

    /** Partial update; also a heartbeat. */
    @Operation(summary = "Heartbeat and push-token update", description = "Every call updates lastSeenAt; an empty body is a pure heartbeat.")
    @ApiErrors({"not_found", "push_token_taken"})
    @PatchMapping("/{id}")
    OwnDeviceView update(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateDeviceRequest request) {
        return OwnDeviceView.from(deviceService.update(me.id(), id, request.pushToken(), request.appVersion()));
    }

    @Operation(summary = "Remove a device", description = "Also ends the sessions tied to it: deleting the device in use signs this install out.")
    @ApiErrors({"not_found"})
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        deviceService.delete(me.id(), id);
    }
}
