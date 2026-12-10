package org.openpdf.text.pdf;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The ranges in the ToUnicode CMap of a Type0 font describe many mappings in a few bytes, so they are read up to a
 * limit.
 */
@Timeout(value = 30, unit = TimeUnit.SECONDS)
class DocumentFontToUnicodeRangeTest {

    private static final String ALL_CODES = "<0000> <FFFF> <0000>\n";
    /**
     * Maps the character a to the CID 65, which is the only CID with a width of 600.
     */
    private static final String LETTER_A = "<0041> <0041> <0061>\n";

    @Test
    void rangeOverAllTwoByteCodesIsRead() throws Exception {
        try (PdfReader reader = new PdfReader(pdfWithToUnicode("1 beginbfrange\n" + ALL_CODES + "endbfrange"))) {
            DocumentFont font = new DocumentFont(new PRIndirectReference(reader, 4));

            assertThat(font.getWidth(0x41)).isEqualTo(600);
            assertThat(font.getWidth(0x61)).isEqualTo(1000);
            assertThat(font.getWidth(0xFFFF)).isEqualTo(1000);
        }
    }

    @Test
    void rangeAfterAFewRangesOverAllCodesIsRead() throws Exception {
        String ranges = ALL_CODES.repeat(4) + LETTER_A;

        try (PdfReader reader = new PdfReader(pdfWithToUnicode("5 beginbfrange\n" + ranges + "endbfrange"))) {
            DocumentFont font = new DocumentFont(new PRIndirectReference(reader, 4));

            assertThat(font.getWidth(0x61)).isEqualTo(600);
        }
    }

    @Test
    void rangesAreReadUpToTheLimit() throws Exception {
        int count = 100_000;
        String ranges = ALL_CODES.repeat(count) + LETTER_A;
        String cmap = (count + 1) + " beginbfrange\n" + ranges + "endbfrange\n"
                + "1 beginbfchar <0041> <0062> endbfchar";

        try (PdfReader reader = new PdfReader(pdfWithToUnicode(cmap))) {
            DocumentFont font = new DocumentFont(new PRIndirectReference(reader, 4));

            // the first ranges are read, the range after the limit is not, and other mappings still are
            assertThat(font.getWidth(0x41)).isEqualTo(600);
            assertThat(font.getWidth(0x61)).isEqualTo(1000);
            assertThat(font.getWidth(0x62)).isEqualTo(600);
        }
    }

    private static byte[] pdfWithToUnicode(String cmap) {
        String[] objects = {
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 10 10] /Resources << /Font << /F1 4 0 R >> >> >>",
                "<< /Type /Font /Subtype /Type0 /BaseFont /Test /Encoding /Identity-H /DescendantFonts [5 0 R]"
                        + " /ToUnicode 6 0 R >>",
                "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /Test /DW 1000 /W [65 [600]] >>",
                "<< /Length " + cmap.length() + " >>\nstream\n" + cmap + "\nendstream"};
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
