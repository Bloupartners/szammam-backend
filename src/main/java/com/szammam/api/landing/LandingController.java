package com.szammam.api.landing;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.api.common.UserViews.CustomerUserView;
import com.szammam.identity.service.UserService;
import com.szammam.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Landing", description = "Own account and the partners link")
@RestController
@RequestMapping("/api/landing/v1")
class LandingController {

    private final UserService userService;
    private final URI partnersUrl;

    LandingController(UserService userService, @Value("${szammam.partners-url}") URI partnersUrl) {
        this.userService = userService;
        this.partnersUrl = partnersUrl;
    }

    /** "For partners" link: partners sign in on the panel, never on the landing page. */
    @Operation(summary = "Redirect to the partners panel", description = "Partners never sign in on the landing page.")
    @SecurityRequirements
    @ApiResponse(responseCode = "302", description = "Redirect", headers = @Header(name = "Location", description = "https://partners.szammam.pl"))
    @GetMapping("/partners")
    ResponseEntity<Void> partners() {
        return ResponseEntity.status(302).location(partnersUrl).build();
    }

    @Operation(summary = "Own account")
    @GetMapping("/me")
    CustomerUserView me(@AuthenticationPrincipal AuthUser me) {
        return CustomerUserView.from(userService.get(me.id()));
    }
}
