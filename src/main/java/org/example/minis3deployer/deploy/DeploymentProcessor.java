package org.example.minis3deployer.deploy;

import org.example.minis3deployer.config.AppConfig;
import org.example.minis3deployer.config.DeployerProperties;
import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.DeploymentStatus;
import org.example.minis3deployer.domain.Project;
import org.example.minis3deployer.repository.DeploymentRepository;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.storage.ContentTypes;
import org.example.minis3deployer.storage.S3StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Background worker: unzip the uploaded archive -> upload every file to S3 -> mark READY -> make it live.
 * Progress is persisted on the Deployment row (status + log lines) so the UI can poll it.
 */
@Component
public class DeploymentProcessor {

    private static final Logger log = LoggerFactory.getLogger(DeploymentProcessor.class);

    private final DeploymentRepository deployments;
    private final ProjectRepository projects;
    private final S3StorageService storage;
    private final DeployerProperties.Upload limits;
    private final TransactionTemplate transactions;

    public DeploymentProcessor(DeploymentRepository deployments, ProjectRepository projects,
                               S3StorageService storage, DeployerProperties properties,
                               PlatformTransactionManager transactionManager) {
        this.deployments = deployments;
        this.projects = projects;
        this.storage = storage;
        this.limits = properties.upload();
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Async(AppConfig.DEPLOY_EXECUTOR)
    public void process(UUID deploymentId, Path archive) {
        Path workDir = archive.resolveSibling(archive.getFileName() + "-extracted");
        Deployment d = deployments.findById(deploymentId).orElse(null);
        if (d == null) {
            cleanup(archive, workDir);
            return;
        }
        boolean uploadStarted = false;
        try {
            // 1. Extract
            d.setStatus(DeploymentStatus.EXTRACTING);
            d.log("Extracting " + d.getSourceName());
            d = deployments.save(d);

            SiteArchiveExtractor.ExtractedSite site;
            try (InputStream in = Files.newInputStream(archive)) {
                site = new SiteArchiveExtractor(limits.maxFiles(), limits.maxUncompressedBytes())
                        .extract(in, workDir);
            }
            String root = workDir.toAbsolutePath().normalize().relativize(site.siteRoot()).toString().replace('\\', '/');
            d.log("Found site root: /" + root + " (" + site.files().size() + " files, " + human(site.totalBytes()) + ")");
            d.setFileCount(site.files().size());
            d.setTotalBytes(site.totalBytes());

            // 2. Upload
            d.setStatus(DeploymentStatus.UPLOADING);
            d.log("Uploading to s3://" + storage.bucket() + "/" + d.s3Prefix());
            d = deployments.save(d);
            storage.ensureBucket();
            uploadStarted = true;
            upload(d, site.files());
            d.log("Uploaded " + site.files().size() + " files");

            // 3. Go live
            finish(d);
        } catch (SiteArchiveExtractor.InvalidArchiveException e) {
            fail(d, e.getMessage());
        } catch (Exception e) {
            log.error("Deployment {} failed", deploymentId, e);
            fail(d, rootMessage(e));
            if (uploadStarted) {
                try {
                    storage.deletePrefix(d.s3Prefix());
                } catch (Exception cleanupError) {
                    log.warn("Could not clean up partial upload {}", d.s3Prefix(), cleanupError);
                }
            }
        } finally {
            cleanup(archive, workDir);
        }
    }

    private void upload(Deployment d, List<SiteArchiveExtractor.SiteFile> files) throws Exception {
        String prefix = d.s3Prefix();
        AtomicInteger done = new AtomicInteger();
        try (ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, limits.concurrency()))) {
            List<Future<?>> futures = new ArrayList<>(files.size());
            for (SiteArchiveExtractor.SiteFile f : files) {
                futures.add(pool.submit(() -> {
                    storage.putFile(prefix + f.relativePath(), f.path(),
                            ContentTypes.forFile(f.relativePath()),
                            ContentTypes.cacheControlFor(f.relativePath()));
                    done.incrementAndGet();
                }));
            }
            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (ExecutionException e) {
                    pool.shutdownNow();
                    throw (e.getCause() instanceof Exception ex) ? ex : e;
                }
            }
        }
    }

    /**
     * Marks the deployment READY and makes it live, unless it is preview-only or a deployment created after it
     * got there first: uploads run in parallel, so a slow older one must not replace a newer one. Newer
     * previews don't count, as they are not live. The project row is locked so that two deployments finishing
     * together are handled one after the other.
     */
    void finish(Deployment d) {
        transactions.executeWithoutResult(tx -> {
            Project project = projects.findByIdForUpdate(d.getProjectId()).orElse(null);
            boolean superseded = deployments.existsByProjectIdAndStatusAndPreviewOnlyFalseAndCreatedAtAfter(
                    d.getProjectId(), DeploymentStatus.READY, d.getCreatedAt());
            boolean goLive = !d.isPreviewOnly() && !superseded;
            d.markReady();
            d.log("Deployment ready in " + d.durationMillis() + " ms");
            if (d.isPreviewOnly()) {
                d.log("Preview only: promote it to make it live");
            } else if (superseded) {
                d.log("Not made live: a newer deployment finished first");
            }
            deployments.save(d);
            if (project != null && goLive) { // null: project deleted while deploying
                project.setActiveDeploymentId(d.getId());
                log.info("Project '{}' is now serving deployment {}", project.getSlug(), d.getId());
            }
        });
    }

    private void fail(Deployment d, String message) {
        d.markFailed(message);
        deployments.save(d);
    }

    private static void cleanup(Path archive, Path workDir) {
        try {
            Files.deleteIfExists(archive);
            FileSystemUtils.deleteRecursively(workDir);
        } catch (IOException e) {
            log.warn("Could not delete temp files {}", archive, e);
        }
    }

    private static String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }

    static String human(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }
}
