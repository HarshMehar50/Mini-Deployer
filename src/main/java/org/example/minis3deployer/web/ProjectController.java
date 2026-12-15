package org.example.minis3deployer.web;

import jakarta.validation.Valid;
import org.example.minis3deployer.service.DeploymentService;
import org.example.minis3deployer.service.ProjectService;
import org.example.minis3deployer.web.dto.Dtos.CreateProjectRequest;
import org.example.minis3deployer.web.dto.Dtos.DeploymentResponse;
import org.example.minis3deployer.web.dto.Dtos.ProjectResponse;
import org.example.minis3deployer.web.dto.Dtos.UpdateProjectRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projects;
    private final DeploymentService deployments;

    public ProjectController(ProjectService projects, DeploymentService deployments) {
        this.projects = projects;
        this.deployments = deployments;
    }

    @GetMapping
    public List<ProjectResponse> list() {
        return projects.list();
    }

    @PostMapping
    public ResponseEntity<ProjectResponse> create(@Valid @RequestBody CreateProjectRequest request) {
        ProjectResponse created = projects.create(request);
        return ResponseEntity.created(URI.create("/api/projects/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    public ProjectResponse get(@PathVariable UUID id) {
        return projects.get(id);
    }

    @PatchMapping("/{id}")
    public ProjectResponse rename(@PathVariable UUID id, @Valid @RequestBody UpdateProjectRequest request) {
        return projects.rename(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        projects.delete(id);
    }

    /**
     * Upload a zip of the built site (multipart field "file"). Returns 202 + the queued deployment.
     * Send live=false to only create a preview.
     */
    @PostMapping(value = "/{id}/deployments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DeploymentResponse> deploy(@PathVariable UUID id,
                                                     @RequestPart("file") MultipartFile file,
                                                     @RequestParam(value = "message", required = false) String message,
                                                     @RequestParam(value = "live", defaultValue = "true") boolean live) {
        DeploymentResponse d = deployments.deploy(id, file, message, live);
        return ResponseEntity.accepted().location(URI.create("/api/deployments/" + d.id())).body(d);
    }

    @GetMapping("/{id}/deployments")
    public List<DeploymentResponse> deployments(@PathVariable UUID id) {
        return deployments.list(id);
    }

    /** Make a previous (or newer) READY deployment live: instant rollback. */
    @PostMapping("/{id}/deployments/{deploymentId}/promote")
    public ProjectResponse promote(@PathVariable UUID id, @PathVariable UUID deploymentId) {
        return deployments.promote(id, deploymentId);
    }
}
