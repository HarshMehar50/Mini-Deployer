package org.example.minis3deployer.serving;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.minis3deployer.config.DeployerProperties;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;

/**
 * Routes requests for {slug}.{base-domain} (e.g. my-app.localhost:8080) to the project's live deployment,
 * Vercel-style. Requests to the bare base domain fall through to the API / dashboard.
 * Serving from the domain root means React/Vite builds with absolute asset paths (/assets/...) just work.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SubdomainSiteFilter extends OncePerRequestFilter {

    private final SiteServer siteServer;
    private final String suffix;

    public SubdomainSiteFilter(SiteServer siteServer, DeployerProperties properties) {
        this.siteServer = siteServer;
        this.suffix = "." + properties.sites().baseDomain().toLowerCase(Locale.ROOT);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String slug = slugFromHost(request.getServerName());
        if (slug == null) {
            chain.doFilter(request, response);
            return;
        }
        if (!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        siteServer.serveProject(slug, path, request, response);
    }

    /** "my-app.localhost" -> "my-app"; anything else (bare domain, nested subdomains, IPs) -> null. */
    String slugFromHost(String host) {
        if (host == null) {
            return null;
        }
        String h = host.toLowerCase(Locale.ROOT);
        if (!h.endsWith(suffix)) {
            return null;
        }
        String sub = h.substring(0, h.length() - suffix.length());
        if (sub.isEmpty() || sub.contains(".") || sub.equals("www")) {
            return null;
        }
        return sub;
    }
}
