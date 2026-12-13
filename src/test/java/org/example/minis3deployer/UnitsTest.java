package org.example.minis3deployer;

import org.example.minis3deployer.config.DeployerProperties;
import org.example.minis3deployer.service.Slugs;
import org.example.minis3deployer.storage.ContentTypes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UnitsTest {

    @Test
    void slugFromName() {
        assertThat(Slugs.fromName("My Cool App!")).isEqualTo("my-cool-app");
        assertThat(Slugs.fromName("  Café   Résumé ")).isEqualTo("cafe-resume");
        assertThat(Slugs.fromName("***")).isEqualTo("site");
        assertThat(Slugs.fromName("x".repeat(60))).hasSize(Slugs.MAX_LENGTH);
    }

    @Test
    void slugValidation() {
        assertThat(Slugs.isValid("my-app")).isTrue();
        assertThat(Slugs.isValid("a")).isTrue();
        assertThat(Slugs.isValid("-app")).isFalse();
        assertThat(Slugs.isValid("app-")).isFalse();
        assertThat(Slugs.isValid("my--app")).isFalse();
        assertThat(Slugs.isValid("My_App")).isFalse();
        assertThat(Slugs.withSuffix("x".repeat(40), 12)).hasSize(40).endsWith("-12");
    }

    @Test
    void contentTypesAndCaching() {
        assertThat(ContentTypes.forFile("index.html")).startsWith("text/html");
        assertThat(ContentTypes.forFile("assets/index-B3x9kQ2a.js")).startsWith("text/javascript");
        assertThat(ContentTypes.forFile("logo.png")).isEqualTo("image/png");
        assertThat(ContentTypes.forFile("font.woff2")).isEqualTo("font/woff2");
        assertThat(ContentTypes.forFile("LICENSE")).isEqualTo("application/octet-stream");

        assertThat(ContentTypes.cacheControlFor("index.html")).isEqualTo("no-cache");
        assertThat(ContentTypes.cacheControlFor("assets/index-B3x9kQ2a.js")).contains("immutable");
        assertThat(ContentTypes.cacheControlFor("favicon.ico")).isEqualTo("public, max-age=3600");
    }

    @Test
    void onlyRealContentHashesAreImmutable() {
        for (String hashed : new String[]{"index-B3x9kQ2a.js", "main.4f8a2c1d.css", "chunk-7QK2M4XA.js",
                "logo.5d5d9eefa31e5e13a6610d9fa7a283bb.svg"}) {
            assertThat(ContentTypes.cacheControlFor("assets/" + hashed)).as(hashed).contains("immutable");
        }
        for (String plain : new String[]{"hero-background.png", "my-component.js", "jquery-validation.js",
                "report-20240115.pdf", "photo-1920x1080.jpg", "bg-1024x768.png", "page-section2.css",
                "page-Section2.css", "IMG-PICTURE2.png", "my-LightBox.js"}) {
            assertThat(ContentTypes.cacheControlFor("assets/" + plain)).as(plain).isEqualTo("public, max-age=3600");
        }
    }

    @Test
    void siteOrigins() {
        var sites = new DeployerProperties.Sites("localhost", "http", 8080, true, "");
        assertThat(sites.siteOrigin("blog")).isEqualTo("http://blog.localhost:8080");
        assertThat(sites.appOrigin()).isEqualTo("http://localhost:8080");
        var prod = new DeployerProperties.Sites("deploy.example.com", "https", 443, true, "");
        assertThat(prod.siteOrigin("blog")).isEqualTo("https://blog.deploy.example.com");
    }
}
