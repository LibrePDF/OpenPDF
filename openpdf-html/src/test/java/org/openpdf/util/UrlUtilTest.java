package org.openpdf.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class UrlUtilTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "http://example.com",
            "https://example.com/a/b.css?x=1&y=2#top",
            "file:/C:/dir/page.html",
            "file:///tmp/page.html",
            "jar:file:/lib/a.jar!/css/style.css",
            "http://[::1]:8080/index.html",
            "https://example.com/a%20b.png"})
    @SuppressWarnings("deprecation")
    void validUrlsAreTheSameAsWithTheUrlConstructor(String spec) throws MalformedURLException {
        assertThat(UrlUtil.toURL(spec).toExternalForm()).isEqualTo(new URL(spec).toExternalForm());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "http://example.com/dir/page.html | image.png",
            "http://example.com/dir/page.html | ../image.png",
            "http://example.com/dir/page.html | /image.png",
            "http://example.com/dir/page.html | //cdn.example.com/x.css",
            "http://example.com/dir/page.html | ?page=2",
            "http://example.com/dir/page.html | #section",
            "http://example.com/dir/page.html | https://other.example.com/a.css",
            "file:/C:/dir/page.html | style.css",
            "jar:file:/lib/a.jar!/css/style.css | images/bg.png",
            "jar:file:/lib/a.jar!/css/style.css | ../images/bg.png",
            "jar:file:/lib/a.jar!/css/style.css | /fonts/a.ttf"})
    @SuppressWarnings("deprecation")
    void relativeUrlsResolveAsWithTheUrlConstructor(String base, String spec) throws MalformedURLException {
        assertThat(UrlUtil.resolve(base, spec).toExternalForm())
                .isEqualTo(new URL(new URL(base), spec).toExternalForm());
    }

    @Test
    void emptyUrlResolvesToTheBase() throws MalformedURLException {
        assertThat(UrlUtil.resolve("http://example.com/dir/page.html", "").toExternalForm())
                .isEqualTo("http://example.com/dir/page.html");
    }

    @Test
    void unsafeCharactersArePercentEncoded() throws MalformedURLException {
        assertThat(UrlUtil.toURL("http://example.com/my images/a b.png").toExternalForm())
                .isEqualTo("http://example.com/my%20images/a%20b.png");
        assertThat(UrlUtil.toURL("http://example.com/a|b{c}.png").toExternalForm())
                .isEqualTo("http://example.com/a%7Cb%7Bc%7D.png");
        assertThat(UrlUtil.toURL("http://example.com/100%.html").toExternalForm())
                .isEqualTo("http://example.com/100%25.html");
        // URI accepts non-ASCII characters, as the URL constructor did
        assertThat(UrlUtil.toURL("http://example.com/ä.png").toExternalForm())
                .isEqualTo("http://example.com/ä.png");
        assertThat(UrlUtil.toURL("http://example.com/ä b.png").toExternalForm())
                .isEqualTo("http://example.com/%C3%A4%20b.png");
        assertThat(UrlUtil.resolve("http://example.com/dir/", "a b.png").toExternalForm())
                .isEqualTo("http://example.com/dir/a%20b.png");
    }

    @Test
    void fileWithSpaceInThePathCanBeRead(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(Files.createDirectory(dir.resolve("my dir")).resolve("a b.css"), "p {}");
        String spec = "file:" + file.toAbsolutePath().toString().replace('\\', '/');
        if (!spec.startsWith("file:/")) {
            spec = "file:/" + spec.substring("file:".length());
        }
        try (InputStream in = UrlUtil.toURL(spec).openStream()) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("p {}");
        }
    }

    @Test
    void relativeUrlInAJarCanBeRead(@TempDir Path dir) throws IOException {
        Path jar = dir.resolve("styles.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry("css/style.css"));
            out.write("p {}".getBytes(StandardCharsets.UTF_8));
            out.putNextEntry(new JarEntry("images/bg.png"));
            out.write(new byte[]{1, 2, 3});
        }
        URL base = UrlUtil.toURL("jar:" + jar.toUri() + "!/css/style.css");
        URL image = UrlUtil.resolve(base, "../images/bg.png");

        assertThat(image.toExternalForm()).endsWith("styles.jar!/images/bg.png");
        URLConnection connection = image.openConnection();
        // the JDK keeps a cached jar file open, which would lock it on Windows
        connection.setUseCaches(false);
        try (InputStream in = connection.getInputStream()) {
            assertThat(in.readAllBytes()).containsExactly(1, 2, 3);
        }
    }

    @Test
    void relativeOrUnknownUrlsAreRejected() {
        assertThatThrownBy(() -> UrlUtil.toURL("images/bg.png")).isInstanceOf(MalformedURLException.class);
        assertThatThrownBy(() -> UrlUtil.toURL("")).isInstanceOf(MalformedURLException.class);
        assertThatThrownBy(() -> UrlUtil.toURL("unknownprotocol://x")).isInstanceOf(MalformedURLException.class);
        assertThatThrownBy(() -> UrlUtil.resolve("mailto:someone@example.com", "x.png"))
                .isInstanceOf(MalformedURLException.class);
    }

    @Test
    void encodeUnsafeCharactersKeepsValidCharactersAndTheHost() {
        assertThat(UrlUtil.encodeUnsafeCharacters("http://[::1]/a[1].png#x#y"))
                .isEqualTo("http://[::1]/a%5B1%5D.png#x%23y");
        assertThat(UrlUtil.encodeUnsafeCharacters("http://example.com/a%20b.png")).isEqualTo(
                "http://example.com/a%20b.png");
    }
}
