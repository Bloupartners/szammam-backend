package com.szammam.api.partners;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AccountDtos;
import com.szammam.api.common.AccountDtos.AdminDeviceView;
import com.szammam.api.common.AccountDtos.SessionView;
import com.szammam.api.common.UserViews.AdminUserView;
import com.szammam.common.web.ApiException;
import com.szammam.common.web.PageResponse;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.service.AccountService;
import com.szammam.identity.service.DeviceService;
import com.szammam.identity.service.ManagedUserService;
import com.szammam.identity.service.SessionService;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import com.szammam.api.docs.ApiErrors;

/** ADMIN and OWNER: every user (the "Partners · ADMIN (any user)" column). Secured to those roles in SecurityConfig. */
@Tag(name = "Users", description = "ADMIN and OWNER: every user")
@RestController
@RequestMapping("/api/partners/v1/users")
@RequiredArgsConstructor
class PartnersUsersController {

    private final UserService userService;
    private final AccountService accountService;
    private final ManagedUserService managedUserService;
    private final DeviceService deviceService;
    private final SessionService sessionService;

    record CreateUserRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Size(max = 30) String phoneNumber,
            @Email @Size(max = 255) String email,
            @Size(max = 200) String password,
            @Pattern(regexp = AccountDtos.LOCALE, message = "must look like pl or en-GB") String locale,
            UserStatus status,
            Set<@NotBlank String> roles) {
    }

    record UpdateUserRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String fullName,
            @Size(max = 30) String phoneNumber,
            @Email @Size(max = 255) String email,
            @Pattern(regexp = AccountDtos.LOCALE, message = "must look like pl or en-GB") String locale,
            UserStatus status) {
    }

    record SetPasswordRequest(@NotBlank @Size(max = 200) String password) {
    }

    record GrantRoleRequest(@NotBlank @Size(max = 30) String role) {
    }

    @Operation(summary = "Search users", description = "q matches part of the name, e-mail or phone in any letter case. Default sort createdAt,desc; size at most 100.")
    @ApiErrors({"invalid_sort"})
    @GetMapping
    PageResponse<AdminUserView> search(@Parameter(description = "Part of the name, e-mail or phone") @RequestParam(required = false) String q,
            @RequestParam(required = false) UserStatus status, @RequestParam(required = false) String role,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.of(userService.search(q, status, role, pageable), AdminUserView::from);
    }

    @Operation(summary = "One user")
    @ApiErrors({"not_found"})
    @GetMapping("/{id}")
    AdminUserView get(@PathVariable UUID id) {
        return AdminUserView.from(userService.get(id));
    }

    @Operation(summary = "Create a user", description = "ACTIVE unless status says otherwise; roles default to CUSTOMER. Only the OWNER grants ADMIN; nobody grants OWNER.")
    @ApiResponse(responseCode = "201", description = "Created", headers = @Header(name = "Location", description = "URL of the new user"), content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminUserView.class)))
    @ApiErrors({"invalid_phone", "weak_password", "unknown_role", "owner_required", "role_not_grantable", "phone_taken", "email_taken"})
    @PostMapping
    ResponseEntity<AdminUserView> create(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody CreateUserRequest request) {
        User user = userService.create(me, new UserService.CreateUserCommand(request.fullName(),
                request.phoneNumber(), request.email(), request.password(), request.locale(), request.status(),
                request.roles()));
        return ResponseEntity.created(URI.create("/api/partners/v1/users/" + user.getId()))
                .body(AdminUserView.from(user));
    }

    /**
     * On one's own id, the own-record rules apply and status cannot be changed. An ADMIN's e-mail, whether changed
     * by themselves or by another ADMIN, waits for the OWNER (202).
     */
    @Operation(summary = "Change a user", description = "A new phone number is unverified. A non-ACTIVE status signs the user out. Another ADMIN's e-mail changed by an ADMIN waits for OWNER approval (202). On your own id the own-record rules apply and status cannot change.")
    @ApiResponse(responseCode = "200", description = "Changed", content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminUserView.class)))
    @ApiResponse(responseCode = "202", description = "Saved; the e-mail change waits for OWNER approval", content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminUserView.class)))
    @ApiErrors({"not_found", "invalid_phone", "owner_required", "owner_protected", "cannot_change_own_account", "phone_taken", "email_taken", "email_required"})
    @PatchMapping("/{id}")
    ResponseEntity<AdminUserView> update(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest request) {
        if (me.id().equals(id)) {
            if (request.status() != null) {
                throw ApiException.forbidden("cannot_change_own_account", "You cannot change your own status");
            }
            AccountService.SelfUpdate result = accountService.updatePanelSelf(me, request.fullName(), request.email(),
                    request.phoneNumber(), request.locale(), null);
            return ResponseEntity.status(result.confirmationPending() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                    .body(AdminUserView.from(result.user()));
        }
        ManagedUserService.Result result = managedUserService.update(me, id, new UserService.UpdateUserCommand(
                request.fullName(), request.phoneNumber(), request.email(), request.locale(), request.status()));
        return ResponseEntity.status(result.confirmationPending() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(AdminUserView.from(result.user()));
    }

    @Operation(summary = "Delete a user (soft)", description = "All their sessions end; phone and e-mail become free. Not yourself, not an OWNER.")
    @ApiErrors({"not_found", "owner_protected", "cannot_change_own_account"})
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        userService.delete(me, id);
    }

    @Operation(summary = "Set or reset a password", description = "All of the user's sessions end. Not for your own account.")
    @ApiErrors({"not_found", "weak_password", "owner_protected", "cannot_change_own_account"})
    @PutMapping("/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setPassword(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody SetPasswordRequest request) {
        userService.setPassword(me, id, request.password());
    }

    @Operation(summary = "Grant a role", description = "Only the OWNER grants ADMIN; OWNER is never granted. Not your own roles.")
    @ApiErrors({"not_found", "unknown_role", "owner_required", "owner_protected", "role_not_grantable", "cannot_change_own_account"})
    @PostMapping("/{id}/roles")
    AdminUserView grantRole(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody GrantRoleRequest request) {
        return AdminUserView.from(userService.grantRole(me, id, request.role()));
    }

    @Operation(summary = "Revoke a role", description = "Only the OWNER revokes ADMIN; OWNER is never revoked. Not your own roles.")
    @ApiErrors({"not_found", "unknown_role", "owner_required", "owner_protected", "role_not_grantable", "cannot_change_own_account"})
    @DeleteMapping("/{id}/roles/{role}")
    AdminUserView revokeRole(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id, @PathVariable String role) {
        return AdminUserView.from(userService.revokeRole(me, id, role));
    }

    /** Devices of any user, without push tokens. */
    @Operation(summary = "Devices of a user", description = "Push tokens are never shown.")
    @ApiErrors({"not_found"})
    @GetMapping("/{id}/devices")
    List<AdminDeviceView> devices(@PathVariable UUID id) {
        userService.get(id);
        return deviceService.listForUser(id).stream().map(AdminDeviceView::from).toList();
    }

    @Operation(summary = "Active sessions of a user")
    @ApiErrors({"not_found"})
    @GetMapping("/{id}/sessions")
    List<SessionView> sessions(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        userService.get(id);
        return sessionService.active(id).stream().map(token -> SessionView.from(token, me.sessionId())).toList();
    }

    @Operation(summary = "End a session of a user", description = "The session and its access token end at once.")
    @ApiErrors({"not_found"})
    @DeleteMapping("/{id}/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void endSession(@PathVariable UUID id, @PathVariable UUID sessionId) {
        sessionService.revoke(id, sessionId);
    }
}
