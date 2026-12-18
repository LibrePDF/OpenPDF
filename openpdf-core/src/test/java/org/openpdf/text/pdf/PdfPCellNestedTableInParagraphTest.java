package org.openpdf.text.pdf;

import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for <a href="https://github.com/LibrePDF/OpenPDF/issues/856">issue #856</a>:
 * a {@link PdfPTable} nested inside a {@link Paragraph} that is added to a cell was silently
 * dropped, because ColumnText composite mode flattens a paragraph into its chunks and a table
 * contributes none.
 */
public class PdfPCellNestedTableInParagraphTest {

    private static String extract(byte[] pdf) throws Exception {
        PdfReader reader = new PdfReader(pdf);
        try {
            return new PdfTextExtractor(reader).getTextFromPage(1);
        } finally {
            reader.close();
        }
    }

    /**
     * Test scenario: the reproducer from the issue. An inner table wrapped in a Paragraph and
     * added to a cell of an outer table must keep its content.
     */
    @Test
    public void nestedTableInParagraphInCellIsRendered() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, baos);
        document.open();

        PdfPTable outer = new PdfPTable(2);
        PdfPTable inner = new PdfPTable(1);
        inner.addCell(new Paragraph("1111111111111111111111"));
        Paragraph wrapper = new Paragraph();
        wrapper.add(inner);
        outer.addCell(new PdfPCell(new Paragraph("222222222222")));
        outer.addCell(wrapper);
        document.add(outer);
        document.close();

        String text = extract(baos.toByteArray());
        assertTrue(text.contains("222222222222"), "sibling cell content should be present");
        assertTrue(text.contains("1111111111111111111111"), "inner table content was dropped");
    }

    /**
     * Test scenario: a paragraph with text before and after the nested table. All three pieces
     * must be rendered, in source order.
     */
    @Test
    public void nestedTableKeepsOrderWithSurroundingText() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, baos);
        document.open();

        PdfPTable inner = new PdfPTable(1);
        inner.addCell(new Paragraph("middle"));
        Paragraph wrapper = new Paragraph("before");
        wrapper.add(inner);
        wrapper.add(" after");
        PdfPTable outer = new PdfPTable(1);
        outer.addCell(wrapper);
        document.add(outer);
        document.close();

        String text = extract(baos.toByteArray());
        int before = text.indexOf("before");
        int middle = text.indexOf("middle");
        int after = text.indexOf("after");
        assertTrue(before >= 0, "text before the table was dropped");
        assertTrue(middle > before, "table content was dropped or out of order");
        assertTrue(after > middle, "text after the table was dropped or out of order");
    }
}
