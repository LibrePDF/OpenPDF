package org.openpdf.text.pdf.parser;

import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A line whose words are drawn as several absolutely positioned BT/ET blocks in an order that differs from
 * the visual order must be extracted in reading order, and runs drawn far apart must not be concatenated
 * into one word. Reports https://github.com/LibrePDF/OpenPDF/issues/833 (a line of styled runs extracted as
 * "two  five six onethree fourseven" instead of "one two three four five six seven").
 */
class PdfTextExtractorOutOfOrderLineTest {

    private static final float FONT_SIZE = 10.67f;

    /**
     * Draws single runs at absolute positions in the content stream, in stream order.
     */
    private byte[] pdfWithRunsAtPositions(String[] runs, float[] xPositions, float y) throws Exception {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, baos);
        document.open();
        PdfContentByte cb = writer.getDirectContent();
        BaseFont plain = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.EMBEDDED);
        BaseFont bold = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, BaseFont.EMBEDDED);
        for (int i = 0; i < runs.length; i++) {
            BaseFont font = i % 2 == 0 ? bold : plain;
            cb.beginText();
            cb.setFontAndSize(font, FONT_SIZE);
            cb.setTextMatrix(xPositions[i], y);
            cb.showText(runs[i]);
            cb.endText();
        }
        document.close();
        writer.close();
        return baos.toByteArray();
    }

    @Test
    void outOfOrderRunsOnOneLineAreExtractedInReadingOrder() throws Exception {
        // Same geometry as the issue: five styled runs of one line, stream order != visual order.
        String[] runs = {" two ", " five six ", "one", "three four", "seven"};
        float[] x = {57.33f, 121.33f, 41.33f, 78.67f, 158.67f};
        String text = extract(pdfWithRunsAtPositions(runs, x, 740.67f), 1);
        assertTrue(text.contains("one two three four five six seven"),
                "line extracted in reading order, got: [" + text + "]");
    }

    @Test
    void runsFarApartOnOneLineAreNotConcatenatedIntoOneWord() throws Exception {
        // Two complete words drawn as separate runs with a gap many times the width of a space.
        String[] runs = {"alpha", "beta"};
        float[] x = {72f, 72f + 120f};
        String text = extract(pdfWithRunsAtPositions(runs, x, 700f), 1);
        assertTrue(text.contains("alpha") && text.contains("beta") && !text.contains("alphabeta"),
                "runs must stay separate words, got: [" + text + "]");
    }

    @Test
    void runInsideTheTrailingSpaceAdvanceKeepsItsWordBoundary() throws Exception {
        // "next" starts 1.6 pt after the visible end of "three four", well within one space width
        // but more than a third of it behind the text: the word boundary the gap records must
        // survive the merge of the neighbouring runs, as "four next", not "fournext".
        BaseFont bold = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, BaseFont.EMBEDDED);
        String[] runs = {"three four", "next"};
        float[] x = {100f, 100f + bold.getWidthPoint("three four", FONT_SIZE) + 1.6f};
        String text = extract(pdfWithRunsAtPositions(runs, x, 700f), 1);
        assertTrue(text.contains("four next") && !text.contains("fournext"),
                "boundary inside the space advance preserved, got: [" + text + "]");
    }

    @Test
    void lineDrawnInNaturalOrderIsExtractedUnchanged() throws Exception {
        // A line drawn left-to-right in one run must not change.
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, baos);
        document.open();
        PdfContentByte cb = writer.getDirectContent();
        BaseFont font = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.EMBEDDED);
        cb.beginText();
        cb.setFontAndSize(font, FONT_SIZE);
        cb.setTextMatrix(72f, 700f);
        cb.showText("one two three four five six seven");
        cb.endText();
        document.close();
        writer.close();
        String text = extract(baos.toByteArray(), 1);
        assertTrue(text.contains("one two three four five six seven"),
                "natural order preserved, got: [" + text + "]");
    }

    @Test
    void monotoneRightToLeftLineKeepsContentStreamOrder() throws Exception {
        // A line drawn strictly right-to-left (e.g. RTL script) is monotone: the extractor keeps the
        // content-stream order and does not reorder it by x position.
        String[] runs = {"beta", "alpha"};
        float[] x = {192f, 72f};
        String text = extract(pdfWithRunsAtPositions(runs, x, 700f), 1);
        assertTrue(text.contains("beta alpha") || text.contains("beta  alpha"),
                "content-stream order kept for monotone right-to-left line, got: [" + text + "]");
    }

    private String extract(byte[] pdfBytes, int page) throws IOException {
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            return new PdfTextExtractor(reader).getTextFromPage(page);
        }
    }
}
