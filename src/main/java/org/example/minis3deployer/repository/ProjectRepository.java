package org.example.minis3deployer.repository;

import jakarta.persistence.LockModeType;
import org.example.minis3deployer.domain.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    Optional<Project> findBySlug(String slug);

    /** Locks the row until the transaction ends, so concurrent changes to the live deployment are serialised. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id")
    Optional<Project> findByIdForUpdate(@Param("id") UUID id);

    boolean existsBySlug(String slug);

    List<Project> findByOwnerIdOrderByUpdatedAtDesc(UUID ownerId);

    long countByOwnerId(UUID ownerId);

    @Modifying
    @Query("update Project p set p.ownerId = :ownerId where p.ownerId is null")
    int assignUnowned(@Param("ownerId") UUID ownerId);
}
