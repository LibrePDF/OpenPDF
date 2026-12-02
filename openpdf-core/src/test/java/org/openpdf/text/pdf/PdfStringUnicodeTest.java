package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;

/**
 * Tests decoding of text strings: PDFDocEncoding, UTF-16BE and UTF-8 (PDF 2.0, ISO 32000-2, 7.9.2.2).
 */
class PdfStringUnicodeTest {

    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final String TEXT = "Grüße – ไฮไลต์ 😀";

    @Test
    void utf8TextStringIsDecoded() {
        PdfString string = new PdfString(utf8WithBom(TEXT));

        assertThat(string.toUnicodeString()).isEqualTo(TEXT);
    }

    @Test
    void utf8ByteOrderMarkAloneIsEmptyText() {
        assertThat(new PdfString(UTF8_BOM).toUnicodeString()).isEmpty();
    }

    @Test
    void utf16BeTextStringIsStillDecoded() {
        PdfString string = new PdfString(TEXT, PdfObject.TEXT_UNICODE);

        assertThat(new PdfString(string.getBytes()).toUnicodeString()).isEqualTo(TEXT);
    }

    @Test
    void pdfDocEncodedTextStringIsStillDecoded() {
        byte[] bytes = "Café".getBytes(StandardCharsets.ISO_8859_1);

        assertThat(new PdfString(bytes).toUnicodeString()).isEqualTo("Café");
    }

    @Test
    void bytesThatOnlyStartLikeTheUtf8ByteOrderMarkArePdfDocEncoding() {
        byte[] bytes = {(byte) 0xEF, (byte) 0xBB};

        assertThat(PdfString.isUnicodeText(bytes)).isFalse();
        assertThat(new PdfString(bytes).toUnicodeString()).hasSize(2);
    }

    @Test
    void utf8DocumentInfoIsReadFromAPdf() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPdfVersion(PdfWriter.VERSION_2_0);
            document.open();
            document.add(new Paragraph("UTF-8 title"));
            writer.getInfo().put(PdfName.TITLE, new PdfString(utf8WithBom(TEXT)));
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getInfo()).containsEntry("Title", TEXT);
        }
    }

    private static byte[] utf8WithBom(String text) {
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[UTF8_BOM.length + utf8.length];
        System.arraycopy(UTF8_BOM, 0, bytes, 0, UTF8_BOM.length);
        System.arraycopy(utf8, 0, bytes, UTF8_BOM.length, utf8.length);
        return bytes;
    }
}
