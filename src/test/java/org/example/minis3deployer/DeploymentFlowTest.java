package org.example.minis3deployer;

import org.example.minis3deployer.auth.AuthUser;
import org.example.minis3deployer.auth.SecurityConfig;
import org.example.minis3deployer.config.AppConfig;
import org.example.minis3deployer.deploy.DeploymentProcessor;
import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.DeploymentStatus;
import org.example.minis3deployer.domain.Project;
import org.example.minis3deployer.repository.DeploymentRepository;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.storage.S3StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.securityContext;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Upload -> process -> live, against the real database and thread pool; only S3 is mocked. */
@SpringBootTest
@AutoConfigureMockMvc
class DeploymentFlowTest {

    @Autowired MockMvc mvc;
    @Autowired ProjectRepository projects;
    @Autowired DeploymentRepository deployments;
    @Autowired DeploymentProcessor processor;
    @Autowired @Qualifier(AppConfig.DEPLOY_EXECUTOR) Executor executor;
    @MockitoBean S3StorageService storage;

    private final AuthUser owner = new AuthUser(UUID.randomUUID(), "tester");
    private Project project;

    @BeforeEach
    void createProject() {
        project = projects.save(new Project(owner.id(), "Test", "t-" + UUID.randomUUID().toString().substring(0, 8)));
    }

    @Test
    void finishedDeploymentGoesLive() throws Exception {
        Deployment d = queue();
        processor.process(d.getId(), zip());
        awaitReady(d);
        assertThat(activeId()).isEqualTo(d.getId());
    }

    @Test
    void slowOlderDeploymentDoesNotReplaceNewerOne() throws Exception {
        Deployment older = queue();
        Thread.sleep(5); // distinct createdAt
        Deployment newer = queue();

        CountDownLatch uploading = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(i -> {
            uploading.countDown();
            release.await();
            return null;
        }).when(storage).putFile(contains(older.getId().toString()), any(), any(), any());

        try {
            processor.process(older.getId(), zip());
            uploading.await();
            processor.process(newer.getId(), zip());
            awaitReady(newer);
        } finally {
            release.countDown();
        }
        awaitReady(older);

        assertThat(activeId()).isEqualTo(newer.getId());
        assertThat(deployments.findById(older.getId()).orElseThrow().getLogs()).contains("Not made live");

        // Rolling back by hand is still allowed.
        mvc.perform(post("/api/projects/{p}/deployments/{d}/promote", project.getId(), older.getId()).with(login()))
                .andExpect(status().isOk());
        assertThat(activeId()).isEqualTo(older.getId());
    }

    @Test
    void previewOnlyDeploymentWaitsForPromotion() throws Exception {
        Deployment live = queue();
        processor.process(live.getId(), zip());
        awaitReady(live);
        Thread.sleep(5);
        Deployment slow = queue(); // both older than the preview, but finish after it
        Deployment slowest = queue();
        Thread.sleep(5);

        mvc.perform(multipart("/api/projects/{id}/deployments", project.getId())
                        .file(new MockMultipartFile("file", "site.zip", "application/zip", zipBytes()))
                        .param("live", "false").with(login()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.previewOnly").value(true));
        Deployment preview = deployments.findFirstByProjectIdOrderByCreatedAtDesc(project.getId()).orElseThrow();
        awaitReady(preview);
        assertThat(activeId()).isEqualTo(live.getId());

        // A newer preview does not stop a normal deployment from going live...
        processor.process(slow.getId(), zip());
        awaitReady(slow);
        assertThat(activeId()).isEqualTo(slow.getId());

        // ...but once promoted it does.
        mvc.perform(post("/api/projects/{p}/deployments/{d}/promote", project.getId(), preview.getId()).with(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeDeploymentId").value(preview.getId().toString()));
        assertThat(deployments.findById(preview.getId()).orElseThrow().isPreviewOnly()).isFalse();
        processor.process(slowest.getId(), zip());
        awaitReady(slowest);
        assertThat(activeId()).isEqualTo(preview.getId());
    }

    @Test
    void fullQueueFailsTheDeploymentInsteadOfLeavingItQueued() throws Exception {
        ThreadPoolTaskExecutor pool = (ThreadPoolTaskExecutor) executor;
        CountDownLatch release = new CountDownLatch(1);
        try {
            for (int i = 0; i < pool.getMaxPoolSize() + pool.getQueueCapacity(); i++) {
                pool.execute(() -> {
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            mvc.perform(multipart("/api/projects/{id}/deployments", project.getId())
                            .file(new MockMultipartFile("file", "site.zip", "application/zip", zipBytes())).with(login()))
                    .andExpect(status().isServiceUnavailable());
        } finally {
            release.countDown();
        }
        assertThat(deployments.findByProjectIdOrderByCreatedAtDesc(project.getId()))
                .singleElement()
                .satisfies(d -> {
                    assertThat(d.getStatus()).isEqualTo(DeploymentStatus.FAILED);
                    assertThat(Path.of(System.getProperty("java.io.tmpdir"), "minis3-deployer", d.getId() + ".zip"))
                            .doesNotExist();
                });
    }

    @Test
    void pathServedSitesAreSandboxedAndTheirOriginCannotUseTheApi() throws Exception {
        for (String url : new String[]{"/sites/" + project.getSlug() + "/", "/preview/" + UUID.randomUUID() + "/"}) {
            String csp = mvc.perform(get(url))
                    .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                    .andReturn().getResponse().getHeader("Content-Security-Policy");
            assertThat(csp).startsWith("sandbox ").doesNotContain("allow-same-origin");
        }

        // A sandboxed page sends "Origin: null". Both a plain POST and a DELETE preflight must be refused.
        mvc.perform(multipart("/api/projects/{id}/deployments", project.getId())
                        .file(new MockMultipartFile("file", "site.zip", "application/zip", zipBytes()))
                        .header("Origin", "null").with(login()))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/projects/{id}", project.getId())
                        .header("Origin", "null").header("Access-Control-Request-Method", "DELETE"))
                .andExpect(status().isForbidden());
        assertThat(deployments.countByProjectId(project.getId())).isZero();
    }

    private RequestPostProcessor login() {
        return securityContext(SecurityConfig.sessionContext(owner));
    }

    private Deployment queue() {
        return deployments.save(new Deployment(project.getId(), "site.zip", null, false));
    }

    private UUID activeId() {
        return projects.findById(project.getId()).orElseThrow().getActiveDeploymentId();
    }

    private void awaitReady(Deployment d) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        DeploymentStatus status;
        while (!(status = deployments.findById(d.getId()).orElseThrow().getStatus()).isFinished()
                && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        assertThat(status).isEqualTo(DeploymentStatus.READY);
    }

    private static Path zip() throws Exception {
        return Files.write(Files.createTempFile("site", ".zip"), zipBytes());
    }

    private static byte[] zipBytes() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("index.html"));
            zip.write("<h1>hi</h1>".getBytes());
        }
        return out.toByteArray();
    }
}
