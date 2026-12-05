package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Verifies the documented behaviour of {@link PdfStamper} with and without the {@code append} flag (issue #1598).
 * With {@code append = true} the stamper writes the changes as an incremental revision after the original bytes,
 * so only new and modified objects are written. Without it the whole document is rewritten.
 */
class PdfStamperAppendModeTest {

    private static final String STAMPED_TEXT = "stamped in append mode";

    @Test
    void appendModeWritesChangesAsIncrementalRevision() throws Exception {
        byte[] original = createTwoPageDocument();
        byte[] stamped = stamp(original, true);

        assertThat(stamped.length).isGreaterThan(original.length);
        // the original revision is kept, unchanged, at the start of the output
        assertThat(Arrays.copyOf(stamped, original.length)).isEqualTo(original);
        // and the output is a readable document that contains the added content
        try (PdfReader reader = new PdfReader(stamped)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains(STAMPED_TEXT);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(2)).contains("second page");
        }
    }

    @Test
    void defaultModeRewritesTheWholeDocument() throws Exception {
        byte[] original = createTwoPageDocument();
        byte[] stamped = stamp(original, false);

        // the whole document is rewritten, not an incremental revision after the original bytes
        assertThat(stamped.length >= original.length
                && Arrays.equals(Arrays.copyOf(stamped, original.length), original)).isFalse();
        try (PdfReader reader = new PdfReader(stamped)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains(STAMPED_TEXT);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(2)).contains("second page");
        }
    }

    private byte[] createTwoPageDocument() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, baos);
        document.open();
        document.add(new Paragraph("first page"));
        document.newPage();
        document.add(new Paragraph("second page"));
        document.close();
        return baos.toByteArray();
    }

    private byte[] stamp(byte[] original, boolean append) throws Exception {
        PdfReader reader = new PdfReader(original);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PdfStamper stamper = append
                ? new PdfStamper(reader, output, "\0", true)
                : new PdfStamper(reader, output);
        PdfContentByte content = stamper.getOverContent(1);
        content.beginText();
        content.setFontAndSize(BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED), 12);
        content.setTextMatrix(50, 800);
        content.showText(STAMPED_TEXT);
        content.endText();
        stamper.close();
        return output.toByteArray();
    }
}
