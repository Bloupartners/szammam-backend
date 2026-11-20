package com.szammam.api.mobile;

import org.springframework.http.HttpStatus;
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
import com.szammam.api.common.AccountDtos.PhoneChangeRequest;
import com.szammam.api.common.AccountDtos.PhoneChangeVerifyRequest;
import com.szammam.api.common.UserViews.CustomerUserView;
import com.szammam.identity.service.AccountService;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** The signed-in user's own account. Mobile sees no other users and no management fields. */
@RestController
@RequestMapping("/api/mobile/v1/me")
@RequiredArgsConstructor
class MobileMeController {

    private final UserService userService;
    private final AccountService accountService;

    /** Writable fields of the "Mobile (own)" column; anything else in the body is rejected. */
    record UpdateMeRequest(
            @Size(max = 120) @Pattern(regexp = AccountDtos.NOT_BLANK, message = "must not be blank") String fullName,
            @Pattern(regexp = AccountDtos.LOCALE, message = "must look like pl or en-GB") String locale) {
    }

    @GetMapping
    CustomerUserView me(@AuthenticationPrincipal AuthUser me) {
        return CustomerUserView.from(userService.get(me.id()));
    }

    @PatchMapping
    CustomerUserView update(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody UpdateMeRequest request) {
        accountService.updateDirect(me.id(), request.fullName(), request.locale());
        return CustomerUserView.from(userService.get(me.id()));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthUser me) {
        accountService.deleteOwn(me.id());
    }

    @PostMapping("/phone")
    @ResponseStatus(HttpStatus.ACCEPTED)
    CodeSentResponse requestPhoneChange(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody PhoneChangeRequest request) {
        return new CodeSentResponse(accountService.requestPhoneChange(me.id(), request.phoneNumber()));
    }

    @PostMapping("/phone/verify")
    CustomerUserView confirmPhoneChange(@AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody PhoneChangeVerifyRequest request) {
        accountService.confirmPhoneChange(me.id(), request.phoneNumber(), request.code());
        return CustomerUserView.from(userService.get(me.id()));
    }
}
