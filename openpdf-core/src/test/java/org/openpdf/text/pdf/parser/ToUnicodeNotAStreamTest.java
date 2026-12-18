package org.openpdf.text.pdf.parser;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;

/**
 * A font's /ToUnicode entry is supposed to be a CMap stream, but some producers write a name such as
 * /Identity-H there, and a broken CMap stream is not unusual either. Text extraction must fall back to the
 * font's encoding instead of failing.
 */
class ToUnicodeNotAStreamTest {

    @Test
    void extractsTextWhenToUnicodeIsAName() throws Exception {
        try (PdfReader reader = new PdfReader(pdfWithToUnicode("/ToUnicode /Identity-H"))) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEqualTo("Hello");
        }
    }

    @Test
    void extractsTextWhenToUnicodeIsAReferenceToAName() throws Exception {
        try (PdfReader reader = new PdfReader(pdfWithToUnicode("/ToUnicode 6 0 R"))) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEqualTo("Hello");
        }
    }

    private static byte[] pdfWithToUnicode(String toUnicode) {
        String content = "BT /F1 12 Tf 10 10 Td (Hello) Tj ET";
        String[] objects = {
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 50] /Resources << /Font << /F1 4 0 R >> >>"
                        + " /Contents 5 0 R >>",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding " + toUnicode
                        + " >>",
                "<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream",
                "/Identity-H"};
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        int[] offsets = new int[objects.length];
        for (int i = 0; i < objects.length; i++) {
            offsets[i] = pdf.length();
            pdf.append(i + 1).append(" 0 obj\n").append(objects[i]).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objects.length + 1).append("\n0000000000 65535 f \n");
        for (int offset : offsets) {
            pdf.append(String.format("%010d 00000 n \n", offset));
        }
        pdf.append("trailer\n<< /Size ").append(objects.length + 1).append(" /Root 1 0 R >>\n")
                .append("startxref\n").append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(ISO_8859_1);
    }
}
