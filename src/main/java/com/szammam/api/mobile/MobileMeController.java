package com.szammam.api.mobile;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.UserViews.CustomerUserView;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;

import lombok.RequiredArgsConstructor;

/** The signed-in user's own account. Mobile sees no other users. */
@RestController
@RequestMapping("/api/mobile/v1/me")
@RequiredArgsConstructor
class MobileMeController {

    private final UserService userService;

    @GetMapping
    CustomerUserView me(@AuthenticationPrincipal AuthUser me) {
        return CustomerUserView.from(userService.get(me.id()));
    }
}
