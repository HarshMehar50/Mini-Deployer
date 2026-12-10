package org.example.minis3deployer.serving;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.UUID;

/**
 * Path-based access to sites, for when subdomains are not an option:
 *   /sites/{slug}/...       -> live deployment of a project
 *   /preview/{id}/...       -> one exact deployment (immutable)
 * Note: builds must use relative asset paths here (Vite: base: './'); subdomain URLs have no such limitation.
 */
@Controller
public class SiteController {

    private final SiteServer siteServer;

    public SiteController(SiteServer siteServer) {
        this.siteServer = siteServer;
    }

    @RequestMapping(value = {"/sites/{slug}", "/sites/{slug}/**"}, method = {RequestMethod.GET, RequestMethod.HEAD})
    public void site(@PathVariable String slug, HttpServletRequest req, HttpServletResponse res) throws IOException {
        String base = "/sites/" + slug;
        String rest = remainder(req, base);
        if (rest.isEmpty()) {
            redirectWithSlash(req, res);
            return;
        }
        siteServer.serveProject(slug.toLowerCase(), rest, req, res);
    }

    @RequestMapping(value = {"/preview/{id}", "/preview/{id}/**"}, method = {RequestMethod.GET, RequestMethod.HEAD})
    public void preview(@PathVariable UUID id, HttpServletRequest req, HttpServletResponse res) throws IOException {
        String rest = remainder(req, "/preview/" + id);
        if (rest.isEmpty()) {
            redirectWithSlash(req, res);
            return;
        }
        siteServer.servePreview(id, rest, req, res);
    }

    private static String remainder(HttpServletRequest req, String base) {
        String uri = req.getRequestURI().substring(req.getContextPath().length());
        return uri.length() > base.length() ? uri.substring(base.length()) : "";
    }

    /** /sites/foo -> /sites/foo/ so that relative asset URLs resolve inside the site. */
    private static void redirectWithSlash(HttpServletRequest req, HttpServletResponse res) {
        String query = req.getQueryString();
        res.setStatus(HttpServletResponse.SC_MOVED_PERMANENTLY);
        res.setHeader("Location", req.getRequestURI() + "/" + (query == null ? "" : "?" + query));
    }
}
