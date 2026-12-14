package org.example.minis3deployer.auth;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

/** The user behind the current request. Not available on background (deploy) threads. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Optional<AuthUser> get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AuthUser user ? Optional.of(user) : Optional.empty();
    }

    public static UUID id() {
        return get().orElseThrow(() -> new IllegalStateException("No authenticated user")).id();
    }
}
