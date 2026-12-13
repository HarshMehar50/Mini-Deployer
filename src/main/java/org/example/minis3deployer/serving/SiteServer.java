package org.example.minis3deployer.serving;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.minis3deployer.config.DeployerProperties;
import org.example.minis3deployer.domain.Deployment;
import org.example.minis3deployer.domain.DeploymentStatus;
import org.example.minis3deployer.domain.Project;
import org.example.minis3deployer.repository.DeploymentRepository;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.storage.ContentTypes;
import org.example.minis3deployer.storage.S3StorageService;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Streams a deployed site's files out of S3. Because every request goes through here, switching the
 * live deployment (deploy, rollback) is just a pointer change on the Project row: no files are copied.
 */
@Component
public class SiteServer {

    private final ProjectRepository projects;
    private final DeploymentRepository deployments;
    private final S3StorageService storage;
    private final DeployerProperties.Sites sites;

    public SiteServer(ProjectRepository projects, DeploymentRepository deployments,
                      S3StorageService storage, DeployerProperties properties) {
        this.projects = projects;
        this.deployments = deployments;
        this.storage = storage;
        this.sites = properties.sites();
    }

    /** Serves the live deployment of the project with this slug. */
    public void serveProject(String slug, String rawPath, HttpServletRequest req, HttpServletResponse res) throws IOException {
        Optional<Project> project = projects.findBySlug(slug);
        if (project.isEmpty()) {
            sendMessage(res, 404, "Site not found", "No project is using the name “" + slug + "”.");
            return;
        }
        UUID activeId = project.get().getActiveDeploymentId();
        Optional<Deployment> active = activeId == null ? Optional.empty() : deployments.findById(activeId);
        if (active.isEmpty()) {
            sendMessage(res, 404, "Nothing deployed yet",
                    "“" + project.get().getName() + "” exists but has no live deployment yet.");
            return;
        }
        serveDeployment(active.get(), rawPath, req, res);
    }

    /** Serves one specific deployment (immutable preview URL). */
    public void servePreview(UUID deploymentId, String rawPath, HttpServletRequest req, HttpServletResponse res) throws IOException {
        Optional<Deployment> d = deployments.findById(deploymentId).filter(x -> x.getStatus() == DeploymentStatus.READY);
        if (d.isEmpty()) {
            sendMessage(res, 404, "Deployment not found", "This preview does not exist or is not ready.");
            return;
        }
        serveDeployment(d.get(), rawPath, req, res);
    }

    private void serveDeployment(Deployment d, String rawPath, HttpServletRequest req, HttpServletResponse res) throws IOException {
        String path = UriUtils.decode(rawPath == null ? "" : rawPath, StandardCharsets.UTF_8);
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (path.contains("\\") || ("/" + path + "/").contains("/../")) {
            sendMessage(res, 400, "Bad request", "Invalid path.");
            return;
        }

        String ifNoneMatch = req.getHeader(HttpHeaders.IF_NONE_MATCH);
        for (String key : candidateKeys(path)) {
            ResponseInputStream<GetObjectResponse> object;
            try {
                Optional<ResponseInputStream<GetObjectResponse>> found = storage.getObject(d.s3Prefix() + key, ifNoneMatch);
                if (found.isEmpty()) {
                    continue;
                }
                object = found.get();
            } catch (S3StorageService.NotModifiedException e) {
                res.setStatus(304);
                res.setHeader(HttpHeaders.ETAG, ifNoneMatch);
                res.setHeader(HttpHeaders.CACHE_CONTROL, ContentTypes.cacheControlFor(key));
                return;
            }
            boolean notFoundPage = key.equals("404.html") && !path.equals("404.html");
            write(object, key, notFoundPage ? 404 : 200, d, req, res);
            return;
        }
        sendMessage(res, 404, "404 — Page not found", "/" + path + " does not exist in this deployment.");
    }

    /**
     * Order of lookup for a request path:
     * exact file -> folder/index.html -> (SPA) index.html -> 404.html
     */
    List<String> candidateKeys(String path) {
        List<String> keys = new ArrayList<>();
        boolean hasExtension = !ContentTypes.extension(path).isEmpty();
        if (path.isEmpty() || path.endsWith("/")) {
            keys.add(path + "index.html");
        } else {
            keys.add(path);
            if (!hasExtension) {
                keys.add(path + "/index.html");
                keys.add(path + ".html");
            }
        }
        if (sites.spaFallback() && !hasExtension && !keys.contains("index.html")) {
            keys.add("index.html");
        }
        keys.add("404.html");
        return keys;
    }

    private void write(ResponseInputStream<GetObjectResponse> object, String key, int status, Deployment d,
                       HttpServletRequest req, HttpServletResponse res) throws IOException {
        try (InputStream in = object) {
            GetObjectResponse meta = object.response();
            res.setStatus(status);
            if (meta.contentType() != null) res.setContentType(meta.contentType());
            if (meta.contentLength() != null) res.setContentLengthLong(meta.contentLength());
            if (meta.eTag() != null && status == 200) res.setHeader(HttpHeaders.ETAG, meta.eTag());
            // Computed here rather than read from S3 so that rule changes also apply to existing deployments.
            res.setHeader(HttpHeaders.CACHE_CONTROL, ContentTypes.cacheControlFor(key));
            if (meta.lastModified() != null) res.setDateHeader(HttpHeaders.LAST_MODIFIED, meta.lastModified().toEpochMilli());
            res.setHeader("X-Deployment-Id", d.getId().toString());
            res.setHeader("X-Content-Type-Options", "nosniff");
            if (!"HEAD".equals(req.getMethod())) {
                in.transferTo(res.getOutputStream());
            }
        }
    }

    /** Small self-contained HTML page for errors (site missing, 404, ...). */
    void sendMessage(HttpServletResponse res, int status, String title, String message) throws IOException {
        String html = """
                <!doctype html><html lang="en"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1"><title>%1$s</title>
                <style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#0a0a0a;color:#ededed;
                font-family:ui-sans-serif,system-ui,-apple-system,"Segoe UI",sans-serif}
                main{text-align:center;padding:2rem}h1{font-size:1.5rem;font-weight:600;margin:0 0 .5rem}
                p{color:#a1a1a1;margin:0 0 1.5rem}a{color:#ededed;font-size:.875rem}</style></head>
                <body><main><h1>%1$s</h1><p>%2$s</p><a href="%3$s">Go to dashboard →</a></main></body></html>
                """.formatted(HtmlUtils.htmlEscape(title), HtmlUtils.htmlEscape(message), HtmlUtils.htmlEscape(sites.dashboardUrl()));
        res.setStatus(status);
        res.setContentType("text/html;charset=UTF-8");
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        res.getWriter().write(html);
    }
}
