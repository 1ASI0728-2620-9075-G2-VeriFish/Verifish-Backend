package io.github.rafaviv.yakubackend.shared.security;

import io.github.rafaviv.yakubackend.iam.infrastructure.authorization.sfs.model.UserDetailsImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Ensures the authenticated user is the owner of the {userId} in the path. */
public final class SelfAccess {

    private SelfAccess() {
    }

    public static void requireSelf(Long userId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetailsImpl user)) {
            throw new FarmAuthenticationException();
        }
        if (!user.getId().equals(userId)) {
            throw new FarmAccessDeniedException();
        }
    }
}
