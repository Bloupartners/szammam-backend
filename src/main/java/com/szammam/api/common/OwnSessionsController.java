package com.szammam.api.common;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AccountDtos.SessionView;
import com.szammam.identity.service.SessionService;
import com.szammam.security.AuthUser;

import lombok.RequiredArgsConstructor;

/** Own active sessions (all surfaces), on the mobile app and the partners panel. Token values are never returned. */
@RestController
@RequestMapping({ "/api/mobile/v1/sessions", "/api/partners/v1/sessions" })
@RequiredArgsConstructor
class OwnSessionsController {

    private final SessionService sessionService;

    @GetMapping
    List<SessionView> list(@AuthenticationPrincipal AuthUser me) {
        return sessionService.active(me.id()).stream().map(token -> SessionView.from(token, me.sessionId())).toList();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        sessionService.revoke(me.id(), id);
    }
}
