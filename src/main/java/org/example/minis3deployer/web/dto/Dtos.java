package org.example.minis3deployer.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.minis3deployer.domain.DeploymentStatus;

import java.time.Instant;
import java.util.UUID;

/** Request / response bodies of the REST API. */
public final class Dtos {

    private Dtos() {
    }

    public record RegisterRequest(
            @NotBlank
            @Pattern(regexp = "\\s*[A-Za-z0-9._@+-]{3,64}\\s*",
                    message = "must be 3-64 letters, digits or . _ @ + -")
            String username,
            @NotBlank @Size(min = 8, max = 72, message = "must be 8-72 characters") String password
    ) {
        @Override
        public String toString() { // keeps the password out of logs
            return "RegisterRequest[username=" + username + "]";
        }
    }

    public record LoginRequest(
            @NotBlank @Size(max = 100) String username,
            @NotBlank @Size(max = 1000) String password
    ) {
        @Override
        public String toString() {
            return "LoginRequest[username=" + username + "]";
        }
    }

    public record UserResponse(UUID id, String username) {
    }

    public record AuthStatusResponse(
            /* Null when not logged in */
            UserResponse user,
            /* No account exists yet */
            boolean firstRun,
            boolean registrationOpen
    ) {
    }

    public record CreateTokenRequest(
            @NotBlank @Size(max = 100) String name,
            /* Null: never expires */
            @Min(1) @Max(3650) Integer expiresInDays
    ) {
    }

    public record TokenResponse(
            UUID id,
            String name,
            /* First characters of the token */
            String hint,
            Instant createdAt,
            Instant expiresAt,
            Instant lastUsedAt
    ) {
    }

    public record CreatedTokenResponse(TokenResponse token, String secret) {
        @Override
        public String toString() {
            return "CreatedTokenResponse[token=" + token + "]";
        }
    }

    public record CreateProjectRequest(
            @NotBlank @Size(max = 100) String name,
            /* Optional custom slug; derived from the name when absent. */
            @Size(max = 40) String slug
    ) {
    }

    public record UpdateProjectRequest(
            @NotBlank @Size(max = 100) String name
    ) {
    }

    public record ProjectResponse(
            UUID id,
            String name,
            String slug,
            /* Subdomain URL, e.g. http://my-app.localhost:8080/ */
            String url,
            /* Path-based URL, e.g. http://localhost:8080/sites/my-app/ */
            String pathUrl,
            UUID activeDeploymentId,
            DeploymentResponse latestDeployment,
            long deploymentCount,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record DeploymentResponse(
            UUID id,
            UUID projectId,
            DeploymentStatus status,
            boolean active,
            /* Deployed without going live, and not promoted since */
            boolean previewOnly,
            String sourceName,
            String message,
            int fileCount,
            long totalBytes,
            String errorMessage,
            /* Immutable URL for this exact deployment, e.g. http://preview--{id}.localhost:8080/ */
            String previewUrl,
            /* Direct S3 website URL, only when website hosting is enabled */
            String s3WebsiteUrl,
            Instant createdAt,
            Instant finishedAt,
            Long durationMs
    ) {
    }

    public record DeploymentLogsResponse(UUID id, DeploymentStatus status, String logs) {
    }

    public record SystemInfoResponse(
            String bucket,
            String region,
            String endpoint,
            boolean storageReachable,
            String baseDomain,
            String appOrigin,
            boolean websiteHosting,
            long projectCount
    ) {
    }
}
