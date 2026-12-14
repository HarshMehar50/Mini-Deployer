package org.example.minis3deployer.auth;

import org.example.minis3deployer.domain.ApiToken;
import org.example.minis3deployer.exception.ApiException;
import org.example.minis3deployer.repository.ApiTokenRepository;
import org.example.minis3deployer.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ApiTokenService {

    /** Recognisable prefix, so leaked tokens are easy to search for. */
    static final String PREFIX = "ms3_";
    private static final int HINT_LENGTH = PREFIX.length() + 6;
    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

    private final ApiTokenRepository tokens;
    private final UserRepository users;
    private final SecureRandom random = new SecureRandom();

    public ApiTokenService(ApiTokenRepository tokens, UserRepository users) {
        this.tokens = tokens;
        this.users = users;
    }

    /** The saved token plus its secret, which cannot be recovered later. */
    public record Created(ApiToken token, String secret) {
    }

    @Transactional
    public Created create(UUID userId, String name, Integer expiresInDays) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String secret = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = expiresInDays == null ? null : Instant.now().plus(Duration.ofDays(expiresInDays));
        ApiToken token = tokens.save(
                new ApiToken(userId, name.trim(), hash(secret), secret.substring(0, HINT_LENGTH), expiresAt));
        return new Created(token, secret);
    }

    @Transactional(readOnly = true)
    public List<ApiToken> list(UUID userId) {
        return tokens.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public void revoke(UUID userId, UUID tokenId) {
        tokens.delete(tokens.findByIdAndUserId(tokenId, userId).orElseThrow(() -> ApiException.notFound("Token")));
    }

    /** The token's owner, or empty if it is unknown, revoked or expired. */
    @Transactional
    public Optional<AuthUser> authenticate(String secret) {
        if (!secret.startsWith(PREFIX)) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        // A fast hash is fine here: unlike a password, the secret has 256 random bits and cannot be guessed.
        ApiToken token = tokens.findByTokenHash(hash(secret)).filter(t -> !t.isExpired(now)).orElse(null);
        if (token == null) {
            return Optional.empty();
        }
        if (token.getLastUsedAt() == null || token.getLastUsedAt().plus(TOUCH_INTERVAL).isBefore(now)) {
            tokens.touch(token.getId(), now);
        }
        return users.findById(token.getUserId()).map(AuthUser::of);
    }

    private static String hash(String secret) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
