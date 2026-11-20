package com.szammam.api.mobile;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.AccountDtos;
import com.szammam.api.common.AccountDtos.CodeSentResponse;
import com.szammam.api.common.AccountDtos.EmailCodeRequest;
import com.szammam.api.common.AccountDtos.PhoneChangeRequest;
import com.szammam.api.common.AccountDtos.PhoneChangeVerifyRequest;
import com.szammam.api.common.ProfileChangeController.ProfileChangeView;
import com.szammam.api.common.UserViews.CustomerUserView;
import com.szammam.identity.domain.ConfirmationType;
import com.szammam.identity.service.AccountService;
import com.szammam.identity.service.ProfileChangeService;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.szammam.api.docs.ApiErrors;

/** The signed-in user's own account. Mobile sees no other users and no management fields. */
@Tag(name = "Account", description = "The signed-in user's own account")
@RestController
@RequestMapping("/api/mobile/v1/me")
@RequiredArgsConstructor
class MobileMeController {

    private final UserService userService;
    private final AccountService accountService;
    private final ProfileChangeService profileChangeService;

    /**
     * Writable fields of the "Mobile (own)" column; anything else in the body is rejected. An e-mail change waits
     * for confirmation (202 Accepted): an e-mail link to the new address (default) or an SMS code.
     */
    record UpdateMeRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String fullName,
            @Email @Size(max = 255) String email,
            ConfirmationType emailConfirmation,
            @Pattern(regexp = AccountDtos.LOCALE, message = "must look like pl or en-GB") String locale) {
    }

    @Operation(summary = "Own account")
    @GetMapping
    CustomerUserView me(@AuthenticationPrincipal AuthUser me) {
        return CustomerUserView.from(userService.get(me.id()));
    }

    @Operation(summary = "Change name, locale or e-mail", description = "Name and locale change at once (200). An e-mail change waits for confirmation (202): a link to the new address (default) or an SMS code (emailConfirmation: SMS_OTP).")
    @ApiResponse(responseCode = "200", description = "Changed", content = @Content(mediaType = "application/json", schema = @Schema(implementation = CustomerUserView.class)))
    @ApiResponse(responseCode = "202", description = "Saved; the e-mail change waits for confirmation", content = @Content(mediaType = "application/json", schema = @Schema(implementation = CustomerUserView.class)))
    @ApiErrors({"email_required", "invalid_confirmation", "otp_cooldown", "otp_limit"})
    @PatchMapping
    ResponseEntity<CustomerUserView> update(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody UpdateMeRequest request) {
        AccountService.SelfUpdate result = accountService.updateCustomerSelf(me.id(), request.fullName(),
                request.email(), request.locale(), request.emailConfirmation());
        return ResponseEntity.status(result.confirmationPending() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(CustomerUserView.from(result.user()));
    }

    @Operation(summary = "Delete own account", description = "Soft delete: every session ends at once; the phone number and e-mail become free.")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthUser me) {
        accountService.deleteOwn(me.id());
    }

    @Operation(summary = "Own changes waiting for confirmation")
    @GetMapping("/pending-changes")
    List<ProfileChangeView> pendingChanges(@AuthenticationPrincipal AuthUser me) {
        return ProfileChangeView.from(profileChangeService.pending(me.id()));
    }

    /** Confirms the open e-mail change with the SMS code sent to the user's phone. */
    @Operation(summary = "Confirm an e-mail change with the SMS code")
    @ApiErrors({"otp_invalid", "otp_attempts_exceeded", "no_pending_change", "email_taken"})
    @PostMapping("/email/confirm")
    CustomerUserView confirmEmail(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody EmailCodeRequest request) {
        return CustomerUserView.from(profileChangeService.confirmBySms(me.id(), request.code()));
    }

    @Operation(summary = "Send a code to a new phone number", description = "A number that is already registered gets the same answer, but no SMS.")
    @ApiErrors({"invalid_phone", "otp_cooldown", "otp_limit"})
    @PostMapping("/phone")
    @ResponseStatus(HttpStatus.ACCEPTED)
    CodeSentResponse requestPhoneChange(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody PhoneChangeRequest request) {
        return new CodeSentResponse(accountService.requestPhoneChange(me.id(), request.phoneNumber()));
    }

    @Operation(summary = "Switch to the new phone number")
    @ApiErrors({"invalid_phone", "otp_invalid", "otp_attempts_exceeded", "phone_taken"})
    @PostMapping("/phone/verify")
    CustomerUserView confirmPhoneChange(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody PhoneChangeVerifyRequest request) {
        accountService.confirmPhoneChange(me.id(), request.phoneNumber(), request.code());
        return CustomerUserView.from(userService.get(me.id()));
    }
}
