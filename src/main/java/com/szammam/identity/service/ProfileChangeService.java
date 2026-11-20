package com.szammam.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.identity.config.ProfileChangeProperties;
import com.szammam.identity.domain.ConfirmationType;
import com.szammam.identity.domain.OtpCode;
import com.szammam.identity.domain.OtpPurpose;
import com.szammam.identity.domain.ProfileChange;
import com.szammam.identity.domain.ProfileChangeStatus;
import com.szammam.identity.domain.ProfileField;
import com.szammam.identity.domain.User;
import com.szammam.identity.repository.ProfileChangeRepository;
import com.szammam.identity.repository.UserRepository;
import com.szammam.security.AuthUser;
import com.szammam.security.Surface;

import lombok.RequiredArgsConstructor;

/**
 * Own name / e-mail changes that need confirmation. An e-mail link goes to the new address for an e-mail change
 * (proving the user owns it) and to the current address for a name change; an SMS code goes to the user's phone;
 * OWNER approval needs no message. A new request for the same field supersedes the open one.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ProfileChangeService {

    static final String ENTITY = "profile_changes";

    private final ProfileChangeRepository profileChangeRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final OtpService otpService;
    private final EmailSender emailSender;
    private final AuditService auditService;
    private final ProfileChangeProperties properties;
    private final Clock clock;

    /** Opens a change. The caller has validated the value (format, not equal to the current one). */
    public ProfileChange request(User user, ProfileField field, String newValue, ConfirmationType confirmation,
            Surface surface) {
        return request(user, field, newValue, confirmation, surface, true);
    }

    /**
     * As above; with {@code deliverLink=false} an e-mail link change is recorded but no e-mail is sent (the address
     * belongs to someone else), so it can never be confirmed. SMS codes always go to the user's own phone.
     */
    public ProfileChange request(User user, ProfileField field, String newValue, ConfirmationType confirmation,
            Surface surface, boolean deliverLink) {
        return request(user, field, newValue, confirmation, surface, deliverLink, user.getId());
    }

    /** As above, requested by {@code actorId} (an ADMIN changing another ADMIN's e-mail); audited with that actor. */
    public ProfileChange request(User user, ProfileField field, String newValue, ConfirmationType confirmation,
            Surface surface, boolean deliverLink, UUID actorId) {
        Instant now = clock.instant();
        profileChangeRepository.findByUserIdAndFieldAndStatus(user.getId(), field, ProfileChangeStatus.PENDING)
                .ifPresent(open -> open.decide(ProfileChangeStatus.SUPERSEDED, actorId, now));
        profileChangeRepository.flush(); // the partial unique index allows one pending change per field

        String token = confirmation == ConfirmationType.EMAIL_LINK ? TokenHasher.newToken() : null;
        Instant expiresAt = now.plus(confirmation == ConfirmationType.OWNER_APPROVAL
                ? properties.approvalTtl()
                : properties.linkTtl());
        ProfileChange change = profileChangeRepository.save(new ProfileChange(user.getId(), field, newValue,
                confirmation, token == null ? null : TokenHasher.hash(token), expiresAt));

        switch (confirmation) {
            case EMAIL_LINK -> {
                if (deliverLink) {
                    sendLink(user, field, newValue, token, surface);
                }
            }
            case SMS_OTP -> otpService.send(user.getPhoneNumber(), OtpPurpose.EMAIL_CHANGE, user.getId());
            case OWNER_APPROVAL -> {
                // listed for the OWNER in the partners panel
            }
        }
        auditService.record(actorId, "request_change", ENTITY, change.getId(), null,
                Map.of("field", field.name(), "newValue", newValue, "confirmation", confirmation.name()));
        return change;
    }

    /** E-mail link: anyone holding the token may confirm (the link itself is the proof). */
    public ProfileChange confirmByToken(String token) {
        ProfileChange change = profileChangeRepository.findByTokenHash(TokenHasher.hash(token))
                .filter(candidate -> candidate.isOpen(clock.instant()))
                .orElseThrow(() -> ApiException.badRequest("invalid_confirmation_token",
                        "The confirmation link is invalid, expired or already used"));
        return apply(change, change.getUserId());
    }

    /** SMS code for the user's open e-mail change. Failed attempts are kept. */
    @Transactional(noRollbackFor = ApiException.class)
    public User confirmBySms(UUID userId, String code) {
        ProfileChange change = profileChangeRepository
                .findByUserIdAndFieldAndStatus(userId, ProfileField.EMAIL, ProfileChangeStatus.PENDING)
                .filter(candidate -> candidate.getConfirmation() == ConfirmationType.SMS_OTP)
                .filter(candidate -> candidate.isOpen(clock.instant()))
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.NOT_FOUND,
                        "no_pending_change", "There is no e-mail change waiting for an SMS code"));
        User user = userService.get(userId);
        OtpCode otp = otpService.check(user.getPhoneNumber(), OtpPurpose.EMAIL_CHANGE, code, userId);
        otpService.markUsed(otp);
        // Checked here, after the code: the clash is reported only to whoever holds the code, and the used code is
        // kept (raising it inside UserService would mark this transaction for rollback).
        if (userService.isEmailTaken(change.getNewValue())) {
            throw ApiException.conflict("email_taken", "E-mail is already registered");
        }
        apply(change, userId);
        return userService.get(userId);
    }

    @Transactional(readOnly = true)
    public List<ProfileChange> pending(UUID userId) {
        Instant now = clock.instant();
        return profileChangeRepository.findAllByUserIdAndStatusOrderByCreatedAtAsc(userId, ProfileChangeStatus.PENDING)
                .stream().filter(change -> change.isOpen(now)).toList();
    }

    @Transactional(readOnly = true)
    public List<ProfileChange> awaitingOwner() {
        Instant now = clock.instant();
        return profileChangeRepository
                .findAllByConfirmationAndStatusOrderByCreatedAtAsc(ConfirmationType.OWNER_APPROVAL,
                        ProfileChangeStatus.PENDING)
                .stream().filter(change -> change.isOpen(now)).toList();
    }

    public ProfileChange approve(AuthUser owner, UUID id) {
        return apply(awaitingOwner(owner, id), owner.id());
    }

    public ProfileChange reject(AuthUser owner, UUID id) {
        ProfileChange change = awaitingOwner(owner, id);
        change.decide(ProfileChangeStatus.REJECTED, owner.id(), clock.instant());
        auditService.record(owner.id(), "reject_change", ENTITY, change.getId(), null,
                Map.of("field", change.getField().name(), "userId", change.getUserId().toString()));
        return change;
    }

    private ProfileChange awaitingOwner(AuthUser owner, UUID id) {
        if (!owner.isOwner()) {
            throw ApiException.forbidden("owner_required", "Only the owner approves these changes");
        }
        return profileChangeRepository.findById(id)
                .filter(change -> change.getConfirmation() == ConfirmationType.OWNER_APPROVAL)
                .filter(change -> change.isOpen(clock.instant()))
                .orElseThrow(() -> ApiException.notFound("Pending change", id));
    }

    private ProfileChange apply(ProfileChange change, UUID decidedBy) {
        User user = userService.get(change.getUserId());
        Map<String, Object> before = UserService.snapshot(user);
        switch (change.getField()) {
            case FULL_NAME -> user.setFullName(change.getNewValue());
            case EMAIL -> userService.changeEmail(user, change.getNewValue());
        }
        change.decide(ProfileChangeStatus.CONFIRMED, decidedBy, clock.instant());
        userRepository.flush();
        auditService.record(decidedBy, "confirm_change", UserService.ENTITY, user.getId(), before,
                UserService.snapshot(user));
        return change;
    }

    private void sendLink(User user, ProfileField field, String newValue, String token, Surface surface) {
        String base = surface == Surface.PARTNERS ? properties.partnersConfirmUrl() : properties.customerConfirmUrl();
        String link = base + "?token=" + token;
        boolean email = field == ProfileField.EMAIL;
        String to = email ? newValue : user.getEmail();
        String subject = email ? "Confirm your new e-mail address" : "Confirm your new name";
        String text = """
                Hello %s,

                please confirm the change of your %s to "%s" by opening this link within %d hours:
                %s

                If you did not request this, ignore this message and nothing will change.
                """.formatted(user.getFullName(), email ? "e-mail address" : "name", newValue,
                properties.linkTtl().toHours(), link);
        emailSender.send(new EmailSender.EmailMessage(to, subject, text));
    }
}
