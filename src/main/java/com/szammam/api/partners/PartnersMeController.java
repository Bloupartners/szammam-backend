package com.szammam.api.partners;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AccountDtos;
import com.szammam.api.common.AccountDtos.EmailCodeRequest;
import com.szammam.api.common.ProfileChangeController.ProfileChangeView;
import com.szammam.api.common.UserViews.AdminUserView;
import com.szammam.api.common.UserViews.VendorUserView;
import com.szammam.identity.domain.ConfirmationType;
import com.szammam.identity.domain.User;
import com.szammam.identity.service.AccountService;
import com.szammam.identity.service.ProfileChangeService;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** The signed-in panel user's own account: ADMIN/OWNER get every field, VENDOR the vendor subset. */
@RestController
@RequestMapping("/api/partners/v1/users/me")
@RequiredArgsConstructor
class PartnersMeController {

    private final UserService userService;
    private final AccountService accountService;
    private final ProfileChangeService profileChangeService;

    /**
     * Every field a panel user may send for their own record; what applies depends on the role. 202 Accepted means
     * a change waits for confirmation (see GET /users/me/pending-changes).
     */
    record UpdateMeRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String fullName,
            @Email @Size(max = 255) String email,
            ConfirmationType emailConfirmation,
            @Size(max = 30) String phoneNumber,
            @Pattern(regexp = AccountDtos.LOCALE, message = "must look like pl or en-GB") String locale) {
    }

    record ChangePasswordRequest(@NotBlank @Size(max = 200) String currentPassword,
            @NotBlank @Size(max = 200) String newPassword) {
    }

    @GetMapping
    Object me(@AuthenticationPrincipal AuthUser me) {
        return view(me, userService.get(me.id()));
    }

    @PatchMapping
    ResponseEntity<Object> update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody UpdateMeRequest request) {
        AccountService.SelfUpdate result = accountService.updatePanelSelf(me, request.fullName(), request.email(),
                request.phoneNumber(), request.locale(), request.emailConfirmation());
        return ResponseEntity.status(result.confirmationPending() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(view(me, result.user()));
    }

    @GetMapping("/pending-changes")
    List<ProfileChangeView> pendingChanges(@AuthenticationPrincipal AuthUser me) {
        return ProfileChangeView.from(profileChangeService.pending(me.id()));
    }

    /** Confirms the open e-mail change with the SMS code sent to the user's phone. */
    @PostMapping("/email/confirm")
    Object confirmEmail(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody EmailCodeRequest request) {
        return view(me, profileChangeService.confirmBySms(me.id(), request.code()));
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ChangePasswordRequest request) {
        accountService.changePassword(me, request.currentPassword(), request.newPassword());
    }

    static Object view(AuthUser me, User user) {
        return me.isAdmin() ? AdminUserView.from(user) : VendorUserView.from(user);
    }
}
