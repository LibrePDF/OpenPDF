package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * A paragraph nested in another paragraph contributes a line break chunk after its text. When such a line break
 * falls at the end of a page, the following page received no visible content but was still treated as non-empty,
 * so the next page break materialized a completely empty page (issue #1125).
 */
class PdfDocumentEmptyPageTest {

    private static final int LOOPS = 24;

    private static Paragraph nestedParagraphs(int loops) {
        Paragraph outer = new Paragraph();
        for (int i = 0; i < loops; i++) {
            Paragraph nested = new Paragraph();
            nested.setFont(new Font(Font.HELVETICA, 8));
            nested.setSpacingBefore(2.5f);
            nested.setKeepTogether(true);
            nested.add(new Paragraph("arbitrary text", new Font(Font.HELVETICA, 8)));
            outer.add(nested);
        }
        return outer;
    }

    private static byte[] twoSections(int loops) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter.getInstance(document, output);
        document.open();
        document.add(nestedParagraphs(loops));
        document.newPage();
        document.add(nestedParagraphs(loops));
        document.close();
        return output.toByteArray();
    }

    @Test
    void nestedParagraphsAtAPageBoundaryDoNotLeaveEmptyPages() throws Exception {
        byte[] pdf = twoSections(LOOPS);

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                String text = new PdfTextExtractor(reader).getTextFromPage(page);
                assertThat(text).contains("arbitrary text");
            }
        }
    }

    @Test
    void contentThatOverflowsAPageStillStartsANewPage() throws Exception {
        byte[] pdf = twoSections(LOOPS + 8);

        try (PdfReader reader = new PdfReader(pdf)) {
            // the first section no longer fits on one page, so the document must have more than two pages
            assertThat(reader.getNumberOfPages()).isGreaterThan(2);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                String text = new PdfTextExtractor(reader).getTextFromPage(page);
                assertThat(text).contains("arbitrary text");
            }
        }
    }
}
