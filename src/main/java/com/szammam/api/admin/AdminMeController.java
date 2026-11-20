package com.szammam.api.admin;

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

/** The signed-in ADMIN's or OWNER's own account in the admin panel (every field). */
@Tag(name = "Own account", description = "The signed-in admin's own record")
@RestController
@RequestMapping("/api/admin/v1/users/me")
@RequiredArgsConstructor
class AdminMeController {

    private final UserService userService;
    private final AccountService accountService;
    private final ProfileChangeService profileChangeService;

    /** 202 Accepted means the e-mail change waits for OWNER approval (see GET /users/me/pending-changes). */
    record UpdateMeRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String fullName,
            @Email @Size(max = 255) String email,
            @Size(max = 30) String phoneNumber,
            @Pattern(regexp = AccountDtos.LOCALE, message = "must look like pl or en-GB") String locale) {
    }

    record ChangePasswordRequest(@NotBlank @Size(max = 200) String currentPassword,
            @NotBlank @Size(max = 200) String newPassword) {
    }

    @Operation(summary = "Own account")
    @GetMapping
    AdminUserView me(@AuthenticationPrincipal AuthUser me) {
        return AdminUserView.from(userService.get(me.id()));
    }

    @Operation(summary = "Change own record", description = "OWNER: everything at once. ADMIN: name, phone, locale at once; e-mail after OWNER approval (202).")
    @ApiResponse(responseCode = "200", description = "Changed", content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminUserView.class)))
    @ApiResponse(responseCode = "202", description = "Saved; the e-mail change waits for OWNER approval", content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminUserView.class)))
    @ApiErrors({"email_required", "email_taken", "phone_taken", "invalid_phone"})
    @PatchMapping
    ResponseEntity<AdminUserView> update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody UpdateMeRequest request) {
        AccountService.SelfUpdate result = accountService.updatePanelSelf(me, request.fullName(), request.email(),
                request.phoneNumber(), request.locale(), null);
        return ResponseEntity.status(result.confirmationPending() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(AdminUserView.from(result.user()));
    }

    @Operation(summary = "Own changes waiting for confirmation")
    @GetMapping("/pending-changes")
    List<ProfileChangeView> pendingChanges(@AuthenticationPrincipal AuthUser me) {
        return ProfileChangeView.from(profileChangeService.pending(me.id()));
    }

    @Operation(summary = "Change own password", description = "Needs the current password. Every other session of the user ends; this one stays.")
    @ApiErrors({"invalid_current_password", "weak_password"})
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ChangePasswordRequest request) {
        accountService.changePassword(me, request.currentPassword(), request.newPassword());
    }
}
