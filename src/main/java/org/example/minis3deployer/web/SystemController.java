package org.example.minis3deployer.web;

import org.example.minis3deployer.auth.CurrentUser;
import org.example.minis3deployer.config.DeployerProperties;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.storage.S3StorageService;
import org.example.minis3deployer.web.dto.Dtos.SystemInfoResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class SystemController {

    private final DeployerProperties properties;
    private final S3StorageService storage;
    private final ProjectRepository projects;

    public SystemController(DeployerProperties properties, S3StorageService storage, ProjectRepository projects) {
        this.properties = properties;
        this.storage = storage;
        this.projects = projects;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    /** Storage + routing configuration, for the dashboard header / settings page. */
    @GetMapping("/system")
    public SystemInfoResponse system() {
        DeployerProperties.S3 s3 = properties.s3();
        return new SystemInfoResponse(
                s3.bucket(),
                s3.region(),
                StringUtils.hasText(s3.endpoint()) ? s3.endpoint() : "AWS S3",
                storage.bucketReachable(),
                properties.sites().baseDomain(),
                properties.sites().appOrigin(),
                s3.websiteHosting(),
                projects.countByOwnerId(CurrentUser.id()));
    }
}
