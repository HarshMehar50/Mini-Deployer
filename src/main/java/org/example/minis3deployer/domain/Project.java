package org.example.minis3deployer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "projects")
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    /** URL-safe unique identifier, used as the subdomain: {slug}.localhost */
    @Column(nullable = false, unique = true, length = 63)
    private String slug;

    /** Null only for projects created before accounts existed; the first account to register takes those over. */
    private UUID ownerId;

    /** Deployment currently served for this project (null until the first successful deploy). */
    private UUID activeDeploymentId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Project() {
    }

    public Project(UUID ownerId, String name, String slug) {
        this.ownerId = ownerId;
        this.name = name;
        this.slug = slug;
    }

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    /** S3 key prefix holding every deployment of this project. */
    public String s3Prefix() {
        return "projects/" + id + "/";
    }

    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSlug() { return slug; }
    public UUID getActiveDeploymentId() { return activeDeploymentId; }
    public void setActiveDeploymentId(UUID activeDeploymentId) { this.activeDeploymentId = activeDeploymentId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
