package org.example.minis3deployer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A long-lived credential for scripts and CI. Only a hash is stored, so the token itself can be shown just once. */
@Entity
@Table(name = "api_tokens", indexes = @Index(name = "idx_api_token_user", columnList = "userId"))
public class ApiToken {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 100)
    private String name;

    /** SHA-256 of the token, in hex. */
    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;

    /** First few characters, so the user can tell tokens apart. */
    @Column(nullable = false, length = 16)
    private String hint;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** Null means the token never expires. */
    private Instant expiresAt;

    private Instant lastUsedAt;

    protected ApiToken() {
    }

    public ApiToken(UUID userId, String name, String tokenHash, String hint, Instant expiresAt) {
        this.userId = userId;
        this.name = name;
        this.tokenHash = tokenHash;
        this.hint = hint;
        this.expiresAt = expiresAt;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public boolean isExpired(Instant now) {
        return expiresAt != null && !now.isBefore(expiresAt);
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public String getHint() { return hint; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getLastUsedAt() { return lastUsedAt; }
}
