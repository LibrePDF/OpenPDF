package org.openpdf.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class Html2PdfTest {

    @Test
    void htmlThatIsNotXmlIsRendered(@TempDir Path folder) throws Exception {
        Path html = folder.resolve("page.html");
        Files.writeString(html, "<html><body><p>first<br>second<p>third &nbsp; <img src=missing.png></body>");

        byte[] pdf = Html2Pdf.fromUrl(html.toUri().toURL());

        try (PdfReader reader = new PdfReader(pdf)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("first", "second", "third");
        }
    }
}
