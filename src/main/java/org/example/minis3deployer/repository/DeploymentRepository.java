package org.example.minis3deployer.repository;

import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.DeploymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeploymentRepository extends JpaRepository<Deployment, UUID> {

    List<Deployment> findByProjectIdOrderByCreatedAtDesc(UUID projectId);

    Optional<Deployment> findFirstByProjectIdOrderByCreatedAtDesc(UUID projectId);

    List<Deployment> findByStatusIn(Collection<DeploymentStatus> statuses);

    boolean existsByProjectIdAndStatusAndPreviewOnlyFalseAndCreatedAtAfter(
            UUID projectId, DeploymentStatus status, Instant createdAt);

    long countByProjectId(UUID projectId);

    void deleteByProjectId(UUID projectId);
}
