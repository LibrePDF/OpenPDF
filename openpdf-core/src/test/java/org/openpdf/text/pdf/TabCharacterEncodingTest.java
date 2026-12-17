package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;

/**
 * Tests for <a href="https://github.com/LibrePDF/OpenPDF/issues/1531">issue #1531</a>: a tab character in a chunk
 * rendered with a standard font has no glyph in WinAnsiEncoding, so the raw byte 0x09 was written to the content
 * stream, which some viewers render as an ampersand. The tab is encoded as a space instead.
 */
class TabCharacterEncodingTest {

    @Test
    void tabInChunkIsEncodedAsSpaceInContentStream() throws Exception {
        String content = contentOfDocumentWithTab();
        assertThat(content).contains("(Hello World)Tj").doesNotContain("Hello\\tWorld");
    }

    @Test
    void winansiEncodingConvertsTabToSpace() {
        byte[] bytes = PdfEncodings.convertToBytes("Hello\tWorld", BaseFont.WINANSI);
        assertThat(bytes).doesNotContain((byte) 9);
        assertThat(PdfEncodings.convertToBytes('\t', BaseFont.WINANSI)).containsExactly((byte) ' ');
    }

    @Test
    void tabWidthEqualsSpaceWidthWithStandardFont() throws IOException {
        BaseFont font = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        assertThat(font.getWidth('\t')).isEqualTo(font.getWidth(' '));
        assertThat(font.getWidth("Hello\tWorld")).isEqualTo(font.getWidth("Hello World"));
    }

    private static String contentOfDocumentWithTab() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph(new Chunk("Hello\tWorld")));
            document.close();
        }
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            return new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
        }
    }
}
