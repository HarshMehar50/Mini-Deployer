package org.example.minis3deployer.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Slugs double as DNS labels ({slug}.localhost), so they follow the RFC 1123 label rules. */
public final class Slugs {

    public static final int MAX_LENGTH = 40;
    private static final Pattern VALID = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?$");
    private static final Set<String> RESERVED = Set.of("api", "www", "app", "admin", "sites", "preview", "static", "assets");

    private Slugs() {
    }

    public static String fromName(String name) {
        String s = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (s.length() > MAX_LENGTH) {
            s = s.substring(0, MAX_LENGTH).replaceAll("-+$", "");
        }
        return s.isEmpty() ? "site" : s;
    }

    public static boolean isValid(String slug) {
        return slug != null && VALID.matcher(slug).matches() && !slug.contains("--");
    }

    public static boolean isReserved(String slug) {
        return RESERVED.contains(slug);
    }

    /** "my-app" -> "my-app-2", keeping within the max length. */
    public static String withSuffix(String base, int n) {
        String suffix = "-" + n;
        String trimmed = base.length() + suffix.length() > MAX_LENGTH
                ? base.substring(0, MAX_LENGTH - suffix.length()).replaceAll("-+$", "")
                : base;
        return trimmed + suffix;
    }
}
