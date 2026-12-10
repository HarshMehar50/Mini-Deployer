package org.example.minis3deployer.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.example.minis3deployer.domain.DeploymentStatus;

import java.time.Instant;
import java.util.UUID;

/** Request / response bodies of the REST API. */
public final class Dtos {

    private Dtos() {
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
            String sourceName,
            String message,
            int fileCount,
            long totalBytes,
            String errorMessage,
            /* Immutable URL for this exact deployment, e.g. http://localhost:8080/preview/{id}/ */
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
