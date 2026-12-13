package org.example.minis3deployer.storage;

import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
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

    /** The last [.-]-separated token before the extension, which is where bundlers put the content hash. */
    private static final Pattern LAST_TOKEN = Pattern.compile(".*[.-]([A-Za-z0-9]{8,})\\.[a-z0-9]+$");

    /** webpack / Parcel style: lowercase hex with both digits and letters, e.g. main.4f8a2c1d.css */
    private static final Pattern HEX_HASH = Pattern.compile("(?=.*[0-9])(?=.*[a-f])[0-9a-f]{8,}");

    /** Vite / Rollup style: exactly 8 characters mixing cases and digits, e.g. index-B3x9kQ2a.js */
    private static final Pattern MIXED_HASH = Pattern.compile("(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])[A-Za-z0-9]{8}");

    /** esbuild style: exactly 8 base32 characters, e.g. chunk-7QK2M4XA.js */
    private static final Pattern BASE32_HASH = Pattern.compile("(?=.*[2-7])(?=.*[A-Z])[A-Z2-7]{8}");

    /** An ordinary numbered word such as Section2. */
    private static final Pattern NUMBERED_WORD = Pattern.compile("[A-Za-z]+[0-9]+");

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
        if (hasContentHash(name)) {
            return "public, max-age=31536000, immutable";
        }
        return "public, max-age=3600";
    }

    /**
     * Deliberately strict. Missing a real hash only costs a revalidation after an hour, but treating an
     * ordinary name (hero-background.png) as hashed would pin a stale file in browsers for a year.
     */
    private static boolean hasContentHash(String name) {
        Matcher m = LAST_TOKEN.matcher(name);
        if (!m.matches()) {
            return false;
        }
        String token = m.group(1);
        if (HEX_HASH.matcher(token).matches()) {
            return true;
        }
        return (MIXED_HASH.matcher(token).matches() || BASE32_HASH.matcher(token).matches())
                && !NUMBERED_WORD.matcher(token).matches();
    }

    public static String extension(String fileName) {
        int slash = fileName.lastIndexOf('/');
        int dot = fileName.lastIndexOf('.');
        return dot > slash ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }
}
