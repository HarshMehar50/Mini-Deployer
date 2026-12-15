package org.example.minis3deployer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Entity
@Table(name = "deployments", indexes = @Index(name = "idx_deployment_project", columnList = "projectId"))
public class Deployment {

    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeploymentStatus status = DeploymentStatus.QUEUED;

    /** Original name of the uploaded archive. */
    private String sourceName;

    /** Free-form note, e.g. a commit message or "fix navbar". */
    @Column(length = 200)
    private String message;

    /**
     * Don't go live when ready; wait for someone to promote it. Cleared by the first promotion.
     * The default lets the column be added to a table that already has rows.
     */
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean previewOnly;

    private int fileCount;

    private long totalBytes;

    @Column(length = 1000)
    private String errorMessage;

    @Lob
    @Column(columnDefinition = "CLOB")
    private String logs = "";

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant finishedAt;

    protected Deployment() {
    }

    public Deployment(UUID projectId, String sourceName, String message, boolean previewOnly) {
        this.projectId = projectId;
        this.sourceName = sourceName;
        this.message = message;
        this.previewOnly = previewOnly;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    /** S3 key prefix that holds this deployment's files. */
    public String s3Prefix() {
        return "projects/" + projectId + "/deployments/" + id + "/";
    }

    public void log(String line) {
        String time = LocalTime.now(ZoneOffset.UTC).format(LOG_TIME);
        logs = (logs == null ? "" : logs) + "[" + time + "] " + line + "\n";
    }

    public void markFailed(String error) {
        status = DeploymentStatus.FAILED;
        errorMessage = error == null ? "Unknown error" : error.substring(0, Math.min(error.length(), 1000));
        finishedAt = Instant.now();
        log("ERROR: " + errorMessage);
    }

    public void markReady() {
        status = DeploymentStatus.READY;
        finishedAt = Instant.now();
    }

    public Long durationMillis() {
        return finishedAt == null ? null : finishedAt.toEpochMilli() - createdAt.toEpochMilli();
    }

    public UUID getId() { return id; }
    public UUID getProjectId() { return projectId; }
    public DeploymentStatus getStatus() { return status; }
    public void setStatus(DeploymentStatus status) { this.status = status; }
    public String getSourceName() { return sourceName; }
    public String getMessage() { return message; }
    public boolean isPreviewOnly() { return previewOnly; }
    public void setPreviewOnly(boolean previewOnly) { this.previewOnly = previewOnly; }
    public int getFileCount() { return fileCount; }
    public void setFileCount(int fileCount) { this.fileCount = fileCount; }
    public long getTotalBytes() { return totalBytes; }
    public void setTotalBytes(long totalBytes) { this.totalBytes = totalBytes; }
    public String getErrorMessage() { return errorMessage; }
    public String getLogs() { return logs; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getFinishedAt() { return finishedAt; }
}
