package org.example.minis3deployer.serving;

import org.example.minis3deployer.config.DeployerProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RoutingTest {

    private final DeployerProperties props = new DeployerProperties(
            new DeployerProperties.S3("b", "us-east-1", null, false, null, null, false, false),
            new DeployerProperties.Sites("localhost", "http", 8080, true, "http://localhost:5173"),
            new DeployerProperties.Upload(10, 10, 1),
            new DeployerProperties.Cors(List.of()),
            new DeployerProperties.Auth(false));

    @Test
    void subdomainParsing() {
        var filter = new SubdomainSiteFilter(null, props);
        assertThat(filter.slugFromHost("my-app.localhost")).isEqualTo("my-app");
        assertThat(filter.slugFromHost("MY-APP.LOCALHOST")).isEqualTo("my-app");
        assertThat(filter.slugFromHost("localhost")).isNull();
        assertThat(filter.slugFromHost("a.b.localhost")).isNull();
        assertThat(filter.slugFromHost("www.localhost")).isNull();
        assertThat(filter.slugFromHost("127.0.0.1")).isNull();
    }

    @Test
    void candidateKeysWithSpaFallback() {
        var server = new SiteServer(null, null, null, props);
        assertThat(server.candidateKeys("")).containsExactly("index.html", "404.html");
        assertThat(server.candidateKeys("about"))
                .containsExactly("about", "about/index.html", "about.html", "index.html", "404.html");
        assertThat(server.candidateKeys("docs/")).containsExactly("docs/index.html", "index.html", "404.html");
        // Missing assets must 404, not return index.html
        assertThat(server.candidateKeys("assets/app.js")).containsExactly("assets/app.js", "404.html");
    }
}
