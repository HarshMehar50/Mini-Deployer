package org.example.minis3deployer.domain;

public enum DeploymentStatus {
    QUEUED,
    EXTRACTING,
    UPLOADING,
    READY,
    FAILED;

    public boolean isFinished() {
        return this == READY || this == FAILED;
    }
}
