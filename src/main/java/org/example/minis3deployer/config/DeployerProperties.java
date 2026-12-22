package org.example.minis3deployer.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;
import java.util.UUID;

@ConfigurationProperties(prefix = "deployer")
public record DeployerProperties(
        @DefaultValue S3 s3,
        @DefaultValue Sites sites,
        @DefaultValue Upload upload,
        @DefaultValue Cors cors,
        @DefaultValue Auth auth
) {

    public record Auth(
            /* Let anyone sign up. The very first account can always be created. */
            @DefaultValue("false") boolean allowRegistration
    ) {
    }

    public record S3(
            @DefaultValue("minis3-sites") String bucket,
            @DefaultValue("us-east-1") String region,
            String endpoint,
            @DefaultValue("false") boolean pathStyle,
            String accessKey,
            String secretKey,
            @DefaultValue("true") boolean createBucket,
            @DefaultValue("false") boolean websiteHosting
    ) {
    }

    public record Sites(
            @DefaultValue("localhost") String baseDomain,
            @DefaultValue("http") String scheme,
            @DefaultValue("8080") int publicPort,
            @DefaultValue("true") boolean spaFallback,
            /* Where the React dashboard lives; linked from the site error pages. */
            @DefaultValue("http://localhost:5173") String dashboardUrl
    ) {
        public static final String PREVIEW_PREFIX = "preview--";

        public String previewOrigin(UUID deploymentId) {
            return siteOrigin(PREVIEW_PREFIX + deploymentId);
        }

        public String siteOrigin(String subdomain) {
            return scheme + "://" + subdomain + "." + baseDomain + portSuffix();
        }

        public String appOrigin() {
            return scheme + "://" + baseDomain + portSuffix();
        }

        private String portSuffix() {
            boolean defaultPort = ("http".equals(scheme) && publicPort == 80)
                    || ("https".equals(scheme) && publicPort == 443);
            return defaultPort ? "" : ":" + publicPort;
        }
    }

    public record Upload(
            @DefaultValue("5000") int maxFiles,
            @DefaultValue("1073741824") long maxUncompressedBytes,
            @DefaultValue("4") int concurrency
    ) {
    }

    public record Cors(
            @DefaultValue("http://localhost:5173") List<String> allowedOrigins
    ) {
    }
}
