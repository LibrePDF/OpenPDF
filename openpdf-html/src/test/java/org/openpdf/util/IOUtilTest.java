package org.openpdf.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IOUtilTest {

    @Test
    void readBytesReadsTheWholeStream() throws IOException {
        byte[] data = new byte[100_000];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) i;
        }
        assertThat(IOUtil.readBytes(new ByteArrayInputStream(data))).isEqualTo(data);
        assertThat(IOUtil.readBytes(new ByteArrayInputStream(new byte[0]))).isEmpty();
    }

    @Test
    void readBytesReadsAFile(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve("a.txt"), "Hello");
        assertThat(IOUtil.readBytes(file)).isEqualTo("Hello".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void copyFileCopiesIntoTheDirectoryAndReplacesAnExistingFile(@TempDir Path dir) throws IOException {
        Path source = Files.writeString(dir.resolve("page.html"), "<p>new</p>");
        Path outputDir = Files.createDirectory(dir.resolve("out"));
        Files.writeString(outputDir.resolve("page.html"), "<p>old content that is longer</p>");

        IOUtil.copyFile(source.toFile(), outputDir.toFile());

        assertThat(outputDir.resolve("page.html")).hasContent("<p>new</p>");
    }
}
