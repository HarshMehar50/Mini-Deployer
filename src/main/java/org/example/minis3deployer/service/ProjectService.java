package org.example.minis3deployer.service;

import org.example.minis3deployer.auth.CurrentUser;
import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.Project;
import org.example.minis3deployer.exception.ApiException;
import org.example.minis3deployer.repository.DeploymentRepository;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.storage.S3StorageService;
import org.example.minis3deployer.web.dto.Dtos.CreateProjectRequest;
import org.example.minis3deployer.web.dto.Dtos.ProjectResponse;
import org.example.minis3deployer.web.dto.Dtos.UpdateProjectRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ProjectService {

    private static final Logger log = LoggerFactory.getLogger(ProjectService.class);

    private final ProjectRepository projects;
    private final DeploymentRepository deployments;
    private final S3StorageService storage;
    private final DtoMapper mapper;

    public ProjectService(ProjectRepository projects, DeploymentRepository deployments,
                          S3StorageService storage, DtoMapper mapper) {
        this.projects = projects;
        this.deployments = deployments;
        this.storage = storage;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> list() {
        return projects.findByOwnerIdOrderByUpdatedAtDesc(CurrentUser.id()).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ProjectResponse get(UUID id) {
        return toResponse(find(id));
    }

    @Transactional
    public ProjectResponse create(CreateProjectRequest request) {
        String slug;
        if (StringUtils.hasText(request.slug())) {
            slug = request.slug().trim().toLowerCase();
            if (!Slugs.isValid(slug)) {
                throw ApiException.badRequest(
                        "Slug must be 1-40 characters of a-z, 0-9 and single hyphens, and cannot start or end with a hyphen");
            }
            if (Slugs.isReserved(slug)) {
                throw ApiException.badRequest("Slug '" + slug + "' is reserved");
            }
            if (projects.existsBySlug(slug)) {
                throw ApiException.conflict("Slug '" + slug + "' is already taken");
            }
        } else {
            slug = uniqueSlug(Slugs.fromName(request.name()));
        }
        Project project = projects.save(new Project(CurrentUser.id(), request.name().trim(), slug));
        log.info("Created project '{}' ({})", project.getName(), slug);
        return toResponse(project);
    }

    @Transactional
    public ProjectResponse rename(UUID id, UpdateProjectRequest request) {
        // Locked: saving writes the whole row, which could otherwise undo a deployment going live right now.
        Project project = findForUpdate(id);
        project.setName(request.name().trim());
        return toResponse(projects.save(project));
    }

    /** Deletes the project, its deployment history and every file it has in S3. */
    @Transactional
    public void delete(UUID id) {
        Project project = find(id);
        boolean busy = deployments.findByProjectIdOrderByCreatedAtDesc(id).stream()
                .anyMatch(d -> !d.getStatus().isFinished());
        if (busy) {
            throw ApiException.conflict("A deployment is in progress; try again once it finishes");
        }
        int removed = storage.deletePrefix(project.s3Prefix());
        deployments.deleteByProjectId(id);
        projects.delete(project);
        log.info("Deleted project '{}' and {} S3 objects", project.getSlug(), removed);
    }

    /** Every API access to a project or its deployments goes through here or {@link #findForUpdate}. */
    Project find(UUID id) {
        return requireOwned(projects.findById(id));
    }

    Project findForUpdate(UUID id) {
        return requireOwned(projects.findByIdForUpdate(id));
    }

    /** Someone else's project is reported as missing, so ids cannot be probed. */
    private static Project requireOwned(Optional<Project> project) {
        UUID userId = CurrentUser.id();
        return project.filter(p -> userId.equals(p.getOwnerId()))
                .orElseThrow(() -> ApiException.notFound("Project"));
    }

    private ProjectResponse toResponse(Project p) {
        Deployment latest = deployments.findFirstByProjectIdOrderByCreatedAtDesc(p.getId()).orElse(null);
        return mapper.toResponse(p, latest, deployments.countByProjectId(p.getId()));
    }

    private String uniqueSlug(String base) {
        String candidate = Slugs.isReserved(base) ? Slugs.withSuffix(base, 1) : base;
        int n = 2;
        while (projects.existsBySlug(candidate)) {
            candidate = Slugs.withSuffix(base, n++);
        }
        return candidate;
    }
}
