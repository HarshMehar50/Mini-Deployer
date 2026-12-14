package org.example.minis3deployer.auth;

import org.example.minis3deployer.domain.User;

import java.io.Serializable;
import java.util.UUID;

/** The authenticated principal, whether they came in with a session or an API token. */
public record AuthUser(UUID id, String username) implements Serializable {

    static AuthUser of(User user) {
        return new AuthUser(user.getId(), user.getUsername());
    }
}
