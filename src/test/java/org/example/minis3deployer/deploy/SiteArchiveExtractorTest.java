package org.example.minis3deployer.deploy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SiteArchiveExtractorTest {

    @TempDir
    Path tmp;

    private final SiteArchiveExtractor extractor = new SiteArchiveExtractor(100, 10_000);

    @Test
    void extractsSiteAtArchiveRoot() throws IOException {
        var site = extractor.extract(zip(Map.of(
                "index.html", "<h1>hi</h1>",
                "assets/app.js", "console.log(1)")), tmp);

        assertThat(site.siteRoot()).isEqualTo(tmp.toAbsolutePath().normalize());
        assertThat(site.files()).extracting(SiteArchiveExtractor.SiteFile::relativePath)
                .containsExactly("assets/app.js", "index.html");
    }

    @Test
    void unwrapsSingleBuildFolder() throws IOException {
        var site = extractor.extract(zip(Map.of(
                "my-app/dist/index.html", "<h1>hi</h1>",
                "my-app/dist/assets/a.css", "body{}",
                "__MACOSX/my-app/._index.html", "junk")), tmp);

        assertThat(site.siteRoot().getFileName().toString()).isEqualTo("dist");
        assertThat(site.files()).extracting(SiteArchiveExtractor.SiteFile::relativePath)
                .containsExactly("assets/a.css", "index.html");
    }

    @Test
    void rejectsArchiveWithoutIndexHtml() {
        assertThatThrownBy(() -> extractor.extract(zip(Map.of("readme.md", "x")), tmp))
                .isInstanceOf(SiteArchiveExtractor.InvalidArchiveException.class)
                .hasMessageContaining("index.html");
    }

    @Test
    void rejectsZipSlip() {
        assertThatThrownBy(() -> extractor.extract(zip(Map.of("../../evil.sh", "rm -rf /")), tmp))
                .isInstanceOf(SiteArchiveExtractor.InvalidArchiveException.class)
                .hasMessageContaining("escapes");
    }

    @Test
    void rejectsZipBomb() {
        String big = "a".repeat(20_000);
        assertThatThrownBy(() -> extractor.extract(zip(Map.of("index.html", big)), tmp))
                .isInstanceOf(SiteArchiveExtractor.InvalidArchiveException.class)
                .hasMessageContaining("expands");
    }

    @Test
    void rejectsNonZip() {
        assertThatThrownBy(() -> extractor.extract(
                new ByteArrayInputStream("not a zip".getBytes()), tmp))
                .isInstanceOf(SiteArchiveExtractor.InvalidArchiveException.class);
    }

    static ByteArrayInputStream zip(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (var e : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
