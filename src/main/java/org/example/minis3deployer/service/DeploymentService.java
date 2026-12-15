package org.example.minis3deployer.service;

import org.example.minis3deployer.deploy.DeploymentProcessor;
import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.DeploymentStatus;
import org.example.minis3deployer.domain.Project;
import org.example.minis3deployer.exception.ApiException;
import org.example.minis3deployer.repository.DeploymentRepository;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.storage.S3StorageService;
import org.example.minis3deployer.web.dto.Dtos.DeploymentLogsResponse;
import org.example.minis3deployer.web.dto.Dtos.DeploymentResponse;
import org.example.minis3deployer.web.dto.Dtos.ProjectResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class DeploymentService {

    private static final Logger log = LoggerFactory.getLogger(DeploymentService.class);
    private static final byte[] ZIP_MAGIC = {'P', 'K', 3, 4};

    private final DeploymentRepository deployments;
    private final ProjectRepository projects;
    private final ProjectService projectService;
    private final DeploymentProcessor processor;
    private final S3StorageService storage;
    private final DtoMapper mapper;
    private final Path tempDir;

    public DeploymentService(DeploymentRepository deployments, ProjectRepository projects,
                             ProjectService projectService, DeploymentProcessor processor,
                             S3StorageService storage, DtoMapper mapper) throws IOException {
        this.deployments = deployments;
        this.projects = projects;
        this.projectService = projectService;
        this.processor = processor;
        this.storage = storage;
        this.mapper = mapper;
        this.tempDir = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "minis3-deployer"));
    }

    /**
     * Accepts a zip of a built site, stores it on local disk and queues the background deployment.
     * Returns immediately with status QUEUED; poll GET /api/deployments/{id} for progress.
     * With live=false the current live deployment stays in place until this one is promoted.
     */
    public DeploymentResponse deploy(UUID projectId, MultipartFile file, String message, boolean live) {
        Project project = projectService.find(projectId);
        validateArchive(file);

        String sourceName = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "site.zip";
        String note = StringUtils.hasText(message) ? message.trim().substring(0, Math.min(message.trim().length(), 200)) : null;

        Deployment d = new Deployment(projectId, sourceName, note, !live);
        d.log("Received " + sourceName + " (" + file.getSize() + " bytes)");
        d = deployments.save(d);

        Path archive = tempDir.resolve(d.getId() + ".zip");
        try {
            file.transferTo(archive);
        } catch (IOException e) {
            d.markFailed("Could not store upload: " + e.getMessage());
            deployments.save(d);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store upload");
        }

        try {
            processor.process(d.getId(), archive);
        } catch (TaskRejectedException e) {
            // Nothing will ever pick this one up, so don't leave it QUEUED.
            deleteQuietly(archive);
            d.markFailed("Too many deployments in progress");
            deployments.save(d);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Too many deployments in progress. Try again in a moment.");
        }
        log.info("Queued deployment {} for project '{}'", d.getId(), project.getSlug());
        return mapper.toResponse(d, project);
    }

    @Transactional(readOnly = true)
    public List<DeploymentResponse> list(UUID projectId) {
        // Deployments first: one that shows as READY here is then guaranteed to have its "active" flag up to date.
        List<Deployment> found = deployments.findByProjectIdOrderByCreatedAtDesc(projectId);
        Project project = projectService.find(projectId);
        return found.stream()
                .map(d -> mapper.toResponse(d, project))
                .toList();
    }

    @Transactional(readOnly = true)
    public DeploymentResponse get(UUID deploymentId) {
        Deployment d = find(deploymentId);
        return mapper.toResponse(d, projectService.find(d.getProjectId()));
    }

    @Transactional(readOnly = true)
    public DeploymentLogsResponse logs(UUID deploymentId) {
        Deployment d = find(deploymentId);
        projectService.find(d.getProjectId()); // checks ownership
        return new DeploymentLogsResponse(d.getId(), d.getStatus(), d.getLogs());
    }

    /** Makes a READY deployment the live one: used both for rollback and roll-forward. Instant, no re-upload. */
    @Transactional
    public ProjectResponse promote(UUID projectId, UUID deploymentId) {
        Project project = projectService.findForUpdate(projectId);
        Deployment d = find(deploymentId);
        if (!d.getProjectId().equals(projectId)) {
            throw ApiException.notFound("Deployment");
        }
        if (d.getStatus() != DeploymentStatus.READY) {
            throw ApiException.conflict("Only READY deployments can be made live (this one is " + d.getStatus() + ")");
        }
        // From now on it counts as a normal deployment, so older uploads still running won't replace it.
        d.setPreviewOnly(false);
        project.setActiveDeploymentId(d.getId());
        projects.save(project);
        log.info("Project '{}' promoted deployment {}", project.getSlug(), d.getId());
        return projectService.get(projectId);
    }

    /** Deletes a deployment and its S3 files. The live deployment cannot be deleted. */
    @Transactional
    public void delete(UUID deploymentId) {
        Deployment d = find(deploymentId);
        Project project = projectService.find(d.getProjectId());
        if (Objects.equals(project.getActiveDeploymentId(), d.getId())) {
            throw ApiException.conflict("This deployment is live. Promote another deployment before deleting it.");
        }
        if (!d.getStatus().isFinished()) {
            throw ApiException.conflict("Deployment is still in progress");
        }
        storage.deletePrefix(d.s3Prefix());
        deployments.delete(d);
    }

    /** Deployments that were mid-flight when the app stopped can never finish: mark them failed. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void failInterruptedDeployments() {
        List<Deployment> stuck = deployments.findByStatusIn(
                List.of(DeploymentStatus.QUEUED, DeploymentStatus.EXTRACTING, DeploymentStatus.UPLOADING));
        for (Deployment d : stuck) {
            d.markFailed("Interrupted by server restart");
            deployments.save(d);
        }
        if (!stuck.isEmpty()) {
            log.warn("Marked {} interrupted deployments as FAILED", stuck.size());
        }
    }

    private Deployment find(UUID id) {
        return deployments.findById(id).orElseThrow(() -> ApiException.notFound("Deployment"));
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("Could not delete temp file {}", file, e);
        }
    }

    private static void validateArchive(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Upload a non-empty .zip file in the 'file' field");
        }
        byte[] header = new byte[4];
        try (InputStream in = file.getInputStream()) {
            if (in.readNBytes(header, 0, 4) != 4 || !Arrays.equals(header, ZIP_MAGIC)) {
                throw ApiException.badRequest("File is not a zip archive");
            }
        } catch (IOException e) {
            throw ApiException.badRequest("Could not read upload");
        }
    }
}
