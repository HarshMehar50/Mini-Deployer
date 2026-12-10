package org.example.minis3deployer.storage;

import org.example.minis3deployer.config.DeployerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Makes sure the S3 bucket exists (and optionally is website-enabled) once the app has started. */
@Component
public class BucketInitializer {

    private static final Logger log = LoggerFactory.getLogger(BucketInitializer.class);

    private final S3StorageService storage;
    private final DeployerProperties.S3 config;

    public BucketInitializer(S3StorageService storage, DeployerProperties properties) {
        this.storage = storage;
        this.config = properties.s3();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            if (storage.bucketExists()) {
                log.info("Using existing S3 bucket '{}'", storage.bucket());
            } else if (config.createBucket()) {
                storage.createBucket();
            } else {
                log.warn("S3 bucket '{}' does not exist and deployer.s3.create-bucket=false", storage.bucket());
                return;
            }
            if (config.websiteHosting()) {
                storage.enableWebsiteHosting();
            }
        } catch (Exception e) {
            // Don't kill the app: the dashboard should still load and report the storage problem.
            log.error("Could not initialise S3 bucket '{}': {}", storage.bucket(), e.getMessage());
        }
    }
}
