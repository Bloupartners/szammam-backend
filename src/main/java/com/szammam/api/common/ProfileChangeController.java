package com.szammam.api.common;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.identity.domain.ConfirmationType;
import com.szammam.identity.domain.ProfileChange;
import com.szammam.identity.domain.ProfileChangeStatus;
import com.szammam.identity.domain.ProfileField;
import com.szammam.identity.service.ProfileChangeService;
import com.szammam.security.AuthUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/**
 * Confirmation of own name / e-mail changes. The e-mailed link opens a page on the partners panel (vendors) or
 * szammam.pl (customers), which posts the token here; that endpoint is public because the link is the proof.
 * OWNER approves or rejects ADMIN e-mail changes.
 */
@RestController
@RequiredArgsConstructor
public class ProfileChangeController {

    private final ProfileChangeService profileChangeService;

    record ConfirmRequest(@NotBlank @Size(max = 200) String token) {
    }

    public record ProfileChangeView(UUID id, UUID userId, ProfileField field, String newValue,
            ConfirmationType confirmation, ProfileChangeStatus status, Instant expiresAt, Instant createdAt) {

        public static ProfileChangeView from(ProfileChange change) {
            return new ProfileChangeView(change.getId(), change.getUserId(), change.getField(), change.getNewValue(),
                    change.getConfirmation(), change.getStatus(), change.getExpiresAt(), change.getCreatedAt());
        }

        public static List<ProfileChangeView> from(List<ProfileChange> changes) {
            return changes.stream().map(ProfileChangeView::from).toList();
        }
    }

    @PostMapping({ "/api/partners/v1/profile-changes/confirm", "/api/landing/v1/profile-changes/confirm" })
    ProfileChangeView confirm(@Valid @RequestBody ConfirmRequest request) {
        return ProfileChangeView.from(profileChangeService.confirmByToken(request.token()));
    }

    @GetMapping("/api/partners/v1/profile-changes/approvals")
    List<ProfileChangeView> approvals() {
        return ProfileChangeView.from(profileChangeService.awaitingOwner());
    }

    @PostMapping("/api/partners/v1/profile-changes/approvals/{id}/approve")
    ProfileChangeView approve(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return ProfileChangeView.from(profileChangeService.approve(me, id));
    }

    @PostMapping("/api/partners/v1/profile-changes/approvals/{id}/reject")
    ProfileChangeView reject(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return ProfileChangeView.from(profileChangeService.reject(me, id));
    }
}
