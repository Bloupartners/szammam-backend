package com.szammam.api.partners;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.UserViews.AdminUserView;
import com.szammam.api.common.UserViews.VendorUserView;
import com.szammam.identity.domain.User;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;

import lombok.RequiredArgsConstructor;

/** The signed-in panel user's own account: ADMIN/OWNER get every field, VENDOR the vendor subset. */
@RestController
@RequestMapping("/api/partners/v1/users/me")
@RequiredArgsConstructor
class PartnersMeController {

    private final UserService userService;

    @GetMapping
    Object me(@AuthenticationPrincipal AuthUser me) {
        return view(me, userService.get(me.id()));
    }

    static Object view(AuthUser me, User user) {
        return me.isAdmin() ? AdminUserView.from(user) : VendorUserView.from(user);
    }
}
