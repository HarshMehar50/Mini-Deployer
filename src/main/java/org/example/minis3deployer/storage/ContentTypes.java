package org.example.minis3deployer.storage;

import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Content-Type and Cache-Control decisions for uploaded site files. */
public final class ContentTypes {

    private static final Map<String, String> OVERRIDES = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("htm", "text/html; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "text/javascript; charset=utf-8"),
            Map.entry("mjs", "text/javascript; charset=utf-8"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("map", "application/json; charset=utf-8"),
            Map.entry("webmanifest", "application/manifest+json"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("webp", "image/webp"),
            Map.entry("avif", "image/avif"),
            Map.entry("woff", "font/woff"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("ttf", "font/ttf"),
            Map.entry("otf", "font/otf"),
            Map.entry("wasm", "application/wasm"),
            Map.entry("txt", "text/plain; charset=utf-8"),
            Map.entry("xml", "application/xml; charset=utf-8")
    );

    /** Bundler output such as index-B3x9kQ2a.js or main.4f8a2c1d.css */
    private static final Pattern HASHED = Pattern.compile(".*[.-][A-Za-z0-9_]{8,}\\.[a-z0-9]+$");

    private ContentTypes() {
    }

    public static String forFile(String fileName) {
        String ext = extension(fileName);
        String override = OVERRIDES.get(ext);
        if (override != null) {
            return override;
        }
        return MediaTypeFactory.getMediaType(fileName)
                .map(MediaType::toString)
                .orElse(MediaType.APPLICATION_OCTET_STREAM_VALUE);
    }

    public static String cacheControlFor(String relativePath) {
        String name = relativePath.substring(relativePath.lastIndexOf('/') + 1);
        if (name.endsWith(".html") || name.endsWith(".htm")) {
            return "no-cache";
        }
        if (HASHED.matcher(name).matches()) {
            return "public, max-age=31536000, immutable";
        }
        return "public, max-age=3600";
    }

    public static String extension(String fileName) {
        int slash = fileName.lastIndexOf('/');
        int dot = fileName.lastIndexOf('.');
        return dot > slash ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }
}
