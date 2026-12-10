package org.example.minis3deployer.deploy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Safely unpacks an uploaded site archive and finds the folder that contains index.html.
 * Guards against zip-slip (entries escaping the target dir) and zip bombs (file count / size limits).
 */
public class SiteArchiveExtractor {

    private final int maxFiles;
    private final long maxUncompressedBytes;

    public SiteArchiveExtractor(int maxFiles, long maxUncompressedBytes) {
        this.maxFiles = maxFiles;
        this.maxUncompressedBytes = maxUncompressedBytes;
    }

    /** A file of the site, relative to the site root, using forward slashes. */
    public record SiteFile(String relativePath, Path path, long size) {
    }

    public record ExtractedSite(Path siteRoot, List<SiteFile> files, long totalBytes) {
    }

    public ExtractedSite extract(InputStream zip, Path targetDir) throws IOException {
        Path target = targetDir.toAbsolutePath().normalize();
        Files.createDirectories(target);

        int count = 0;
        long total = 0;
        byte[] buffer = new byte[64 * 1024];

        try (ZipInputStream in = new ZipInputStream(zip)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (entry.isDirectory() || isJunk(name)) {
                    continue;
                }
                Path out = target.resolve(name).normalize();
                if (!out.startsWith(target)) {
                    throw new InvalidArchiveException("Archive entry escapes target directory: " + name);
                }
                if (++count > maxFiles) {
                    throw new InvalidArchiveException("Archive contains more than " + maxFiles + " files");
                }
                Files.createDirectories(out.getParent());
                try (OutputStream os = Files.newOutputStream(out)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        total += read;
                        if (total > maxUncompressedBytes) {
                            throw new InvalidArchiveException(
                                    "Archive expands to more than " + (maxUncompressedBytes / (1024 * 1024)) + " MB");
                        }
                        os.write(buffer, 0, read);
                    }
                }
            }
        } catch (IllegalArgumentException e) {
            // Thrown by ZipInputStream for malformed entry names
            throw new InvalidArchiveException("Corrupt zip archive: " + e.getMessage());
        }

        if (count == 0) {
            throw new InvalidArchiveException("Archive is empty or is not a valid zip file");
        }

        Path siteRoot = findSiteRoot(target).orElseThrow(() -> new InvalidArchiveException(
                "No index.html found. Upload the build output folder (e.g. dist/ or build/) as a zip."));

        List<SiteFile> files = new ArrayList<>();
        long siteBytes = 0;
        try (Stream<Path> walk = Files.walk(siteRoot)) {
            for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                long size = Files.size(p);
                siteBytes += size;
                files.add(new SiteFile(siteRoot.relativize(p).toString().replace('\\', '/'), p, size));
            }
        }
        files.sort(Comparator.comparing(SiteFile::relativePath));
        return new ExtractedSite(siteRoot, files, siteBytes);
    }

    /**
     * index.html at the archive root wins; otherwise the shallowest index.html
     * (handles zips that wrap everything in a "dist/" or "my-app/build/" folder).
     */
    static Optional<Path> findSiteRoot(Path dir) throws IOException {
        if (Files.isRegularFile(dir.resolve("index.html"))) {
            return Optional.of(dir);
        }
        try (Stream<Path> walk = Files.walk(dir, 4)) {
            return walk.filter(p -> p.getFileName().toString().equals("index.html") && Files.isRegularFile(p))
                    .filter(p -> !p.toString().replace('\\', '/').contains("/node_modules/"))
                    .min(Comparator.comparingInt(Path::getNameCount))
                    .map(Path::getParent);
        }
    }

    private static boolean isJunk(String name) {
        return name.startsWith("__MACOSX/")
                || name.endsWith(".DS_Store")
                || name.endsWith("Thumbs.db")
                || name.contains("/.git/") || name.startsWith(".git/");
    }

    public static class InvalidArchiveException extends RuntimeException {
        public InvalidArchiveException(String message) {
            super(message);
        }
    }
}
