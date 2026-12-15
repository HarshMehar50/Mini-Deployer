package org.example.minis3deployer.service;

import org.example.minis3deployer.config.DeployerProperties;
import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.DeploymentStatus;
import org.example.minis3deployer.domain.Project;
import org.example.minis3deployer.storage.S3StorageService;
import org.example.minis3deployer.web.dto.Dtos.DeploymentResponse;
import org.example.minis3deployer.web.dto.Dtos.ProjectResponse;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class DtoMapper {

    private final DeployerProperties properties;
    private final S3StorageService storage;

    public DtoMapper(DeployerProperties properties, S3StorageService storage) {
        this.properties = properties;
        this.storage = storage;
    }

    public ProjectResponse toResponse(Project p, Deployment latest, long deploymentCount) {
        DeployerProperties.Sites sites = properties.sites();
        return new ProjectResponse(
                p.getId(),
                p.getName(),
                p.getSlug(),
                sites.siteOrigin(p.getSlug()) + "/",
                sites.appOrigin() + "/sites/" + p.getSlug() + "/",
                p.getActiveDeploymentId(),
                latest == null ? null : toResponse(latest, p),
                deploymentCount,
                p.getCreatedAt(),
                p.getUpdatedAt());
    }

    public DeploymentResponse toResponse(Deployment d, Project project) {
        boolean ready = d.getStatus() == DeploymentStatus.READY;
        return new DeploymentResponse(
                d.getId(),
                d.getProjectId(),
                d.getStatus(),
                project != null && Objects.equals(project.getActiveDeploymentId(), d.getId()),
                d.isPreviewOnly(),
                d.getSourceName(),
                d.getMessage(),
                d.getFileCount(),
                d.getTotalBytes(),
                d.getErrorMessage(),
                ready ? properties.sites().previewOrigin(d.getId()) + "/" : null,
                ready && properties.s3().websiteHosting() ? storage.websiteUrl(d.s3Prefix()) : null,
                d.getCreatedAt(),
                d.getFinishedAt(),
                d.durationMillis());
    }
}
