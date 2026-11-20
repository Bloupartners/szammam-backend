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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.szammam.api.docs.ApiErrors;

/** The signed-in panel user's own account: ADMIN/OWNER get every field, VENDOR the vendor subset. */
@Tag(name = "Own account", description = "The signed-in panel user's own record")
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

    @Operation(summary = "Own account", description = "AdminUserView for ADMIN and OWNER, VendorUserView for VENDOR.")
    @ApiResponse(responseCode = "200", description = "Own record", content = @Content(mediaType = "application/json", schema = @Schema(oneOf = { AdminUserView.class, VendorUserView.class })))
    @GetMapping
    Object me(@AuthenticationPrincipal AuthUser me) {
        return view(me, userService.get(me.id()));
    }

    @Operation(summary = "Change own record", description = "OWNER: everything at once. ADMIN: name, phone, locale at once; e-mail after OWNER approval. VENDOR: locale at once; name after an e-mail link to the current address; e-mail after a link to the new address or an SMS code; phone read-only. 202 when something waits for confirmation.")
    @ApiResponse(responseCode = "200", description = "Changed", content = @Content(mediaType = "application/json", schema = @Schema(oneOf = { AdminUserView.class, VendorUserView.class })))
    @ApiResponse(responseCode = "202", description = "Saved; a change waits for confirmation", content = @Content(mediaType = "application/json", schema = @Schema(oneOf = { AdminUserView.class, VendorUserView.class })))
    @ApiErrors({"field_read_only", "email_required", "409 email_required", "email_taken", "phone_taken", "invalid_phone", "invalid_confirmation", "otp_cooldown", "otp_limit"})
    @PatchMapping
    ResponseEntity<Object> update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody UpdateMeRequest request) {
        AccountService.SelfUpdate result = accountService.updatePanelSelf(me, request.fullName(), request.email(),
                request.phoneNumber(), request.locale(), request.emailConfirmation());
        return ResponseEntity.status(result.confirmationPending() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(view(me, result.user()));
    }

    @Operation(summary = "Own changes waiting for confirmation")
    @GetMapping("/pending-changes")
    List<ProfileChangeView> pendingChanges(@AuthenticationPrincipal AuthUser me) {
        return ProfileChangeView.from(profileChangeService.pending(me.id()));
    }

    /** Confirms the open e-mail change with the SMS code sent to the user's phone. */
    @Operation(summary = "Confirm an own e-mail change with the SMS code")
    @ApiResponse(responseCode = "200", description = "E-mail changed", content = @Content(mediaType = "application/json", schema = @Schema(oneOf = { AdminUserView.class, VendorUserView.class })))
    @ApiErrors({"otp_invalid", "otp_attempts_exceeded", "no_pending_change", "email_taken"})
    @PostMapping("/email/confirm")
    Object confirmEmail(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody EmailCodeRequest request) {
        return view(me, profileChangeService.confirmBySms(me.id(), request.code()));
    }

    @Operation(summary = "Change own password", description = "Needs the current password. Every other session of the user ends; this one stays.")
    @ApiErrors({"invalid_current_password", "weak_password"})
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ChangePasswordRequest request) {
        accountService.changePassword(me, request.currentPassword(), request.newPassword());
    }

    static Object view(AuthUser me, User user) {
        return me.isAdmin() ? AdminUserView.from(user) : VendorUserView.from(user);
    }
}
