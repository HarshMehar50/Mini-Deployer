package org.example.minis3deployer.web;

import org.example.minis3deployer.service.DeploymentService;
import org.example.minis3deployer.web.dto.Dtos.DeploymentLogsResponse;
import org.example.minis3deployer.web.dto.Dtos.DeploymentResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/deployments")
public class DeploymentController {

    private final DeploymentService deployments;

    public DeploymentController(DeploymentService deployments) {
        this.deployments = deployments;
    }

    @GetMapping("/{id}")
    public DeploymentResponse get(@PathVariable UUID id) {
        return deployments.get(id);
    }

    @GetMapping("/{id}/logs")
    public DeploymentLogsResponse logs(@PathVariable UUID id) {
        return deployments.logs(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        deployments.delete(id);
    }
}
