package com.szammam.identity.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.common.web.ApiException;
import com.szammam.identity.domain.ConfirmationType;
import com.szammam.identity.domain.ProfileField;
import com.szammam.identity.domain.Role;
import com.szammam.identity.domain.User;
import com.szammam.security.AuthUser;
import com.szammam.security.Surface;

import lombok.RequiredArgsConstructor;

/**
 * An ADMIN or OWNER editing another user in the partners panel. Like an ADMIN's own e-mail, the e-mail of an ADMIN
 * changed by another ADMIN needs OWNER approval; every other field, and every other user's e-mail, changes at once.
 * (Separate from {@link UserService} because {@link ProfileChangeService} depends on it.)
 */
@Service
@RequiredArgsConstructor
public class ManagedUserService {

    private final UserService userService;
    private final ProfileChangeService profileChangeService;

    /** The user as it is now, and whether an e-mail change waits for the OWNER. */
    public record Result(User user, boolean confirmationPending) {
    }

    @Transactional
    public Result update(AuthUser actor, UUID id, UserService.UpdateUserCommand cmd) {
        User target = userService.get(id);
        String email = cmd.email() == null ? null : cmd.email().trim();
        boolean needsOwner = email != null && !actor.isOwner() && !actor.id().equals(id)
                && target.hasRole(Role.ADMIN) && !email.equalsIgnoreCase(target.getEmail());
        if (needsOwner && email.isEmpty()) {
            throw ApiException.forbidden("owner_required", "Only the owner removes an admin's e-mail address");
        }

        User updated = userService.update(actor, id, needsOwner
                ? new UserService.UpdateUserCommand(cmd.fullName(), cmd.phoneNumber(), null, cmd.locale(), cmd.status())
                : cmd);
        if (!needsOwner) {
            return new Result(updated, false);
        }
        userService.requireEmailFree(email);
        profileChangeService.request(updated, ProfileField.EMAIL, email, ConfirmationType.OWNER_APPROVAL,
                Surface.PARTNERS, true, actor.id());
        return new Result(userService.get(id), true);
    }
}
