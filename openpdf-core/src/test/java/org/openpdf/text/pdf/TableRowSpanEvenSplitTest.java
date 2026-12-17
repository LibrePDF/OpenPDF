package org.openpdf.text.pdf;

import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class TableRowSpanEvenSplitTest {

    @Test
    public void threeRowSpanTest() {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);
        PdfPTable table = new PdfPTable(2);
        PdfPCell cell = new PdfPCell();
        cell.setRowspan(3);
        cell.addElement(new Chunk("rowspan\nrowspan\nrowspan"));
        table.addCell(cell);

        table.addCell("row1");
        table.addCell("row2");
        table.addCell("row3");
        document.open();
        document.add(table);
        float heightRow1 = table.getRows().get(0).getMaxHeights();
        float heightRow2 = table.getRows().get(1).getMaxHeights();
        float heightRow3 = table.getRows().get(2).getMaxHeights();
        document.close();
        Assertions.assertEquals(heightRow1, heightRow2, 0.01);
        Assertions.assertEquals(heightRow3, heightRow2, 0.01);
    }

    @Test
    public void threeWithOneUnevenTest() {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);
        PdfPTable table = new PdfPTable(2);
        PdfPCell cell = new PdfPCell();
        cell.setRowspan(3);
        cell.addElement(new Chunk("rowspan\nrowspan\nrowspan"));
        table.addCell(cell);

        table.addCell("row1\nrow1");
        table.addCell("row2");
        table.addCell("row3");
        document.open();
        document.add(table);
        float heightRow1 = table.getRows().get(0).getMaxHeights();
        float heightRow2 = table.getRows().get(1).getMaxHeights();
        float heightRow3 = table.getRows().get(2).getMaxHeights();
        document.close();
        Assertions.assertEquals(heightRow2, heightRow3, 0.01);
        Assertions.assertNotEquals(heightRow1, heightRow2, 0.01);
    }

    @Test
    public void tableWithNullRow() {
        Assertions.assertDoesNotThrow(() -> {
            Document document = new Document(PageSize.A4);
            ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
            PdfWriter.getInstance(document, pdfOut);
            PdfPTable table = new PdfPTable(2);
            PdfPCell cell = new PdfPCell();
            cell.setRowspan(3);
            cell.addElement(new Chunk("rowspan\nrowspan\nrowspan"));
            table.addCell(cell);

            table.addCell("row1\nrow1");
            table.addCell("row2");
            table.addCell("row3");
            table.rows.add(null);
            document.open();
            document.add(table);
            document.close();
        });
    }

    @Test
    public void threeWithLargeRowspanCellHugeTableTest() {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);
        PdfPTable table = new PdfPTable(2);

        int rows = 9_000;

        for (int i = 0; i < rows; i += 3) {
            PdfPCell cell = new PdfPCell();
            cell.setRowspan(3);
            cell.addElement(new Chunk("rowspan1\nrowspan2\nrowspan3\nrowspan4\nrowspan5\nrowspan6\nrowspan7"));
            table.addCell(cell);

            table.addCell("row1");
            table.addCell("row2");
            table.addCell("row3");
        }

        document.open();
        document.add(table);
        for (int i = 0; i < rows; i += 3) {
            float heightRow1 = table.getRows().get(i).getMaxHeights();
            float heightRow2 = table.getRows().get(i + 1).getMaxHeights();
            float heightRow3 = table.getRows().get(i + 2).getMaxHeights();
            Assertions.assertEquals(heightRow2, heightRow3, 0.01);
            Assertions.assertEquals(heightRow1, heightRow2, 0.01);
        }
        document.close();
    }

    @Test
    public void threeWithLargeRowspanCellTest() {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);
        PdfPTable table = new PdfPTable(2);
        PdfPCell cell = new PdfPCell();
        cell.setRowspan(3);
        cell.addElement(new Chunk("rowspan\nrowspan\nrowspan\nrowspan\nrowspan\nrowspan\nrowspan"));
        table.addCell(cell);

        table.addCell("row1");
        table.addCell("row2");
        table.addCell("row3");
        document.open();
        document.add(table);
        float heightRow1 = table.getRows().get(0).getMaxHeights();
        float heightRow2 = table.getRows().get(1).getMaxHeights();
        float heightRow3 = table.getRows().get(2).getMaxHeights();
        document.close();
        Assertions.assertEquals(heightRow2, heightRow3, 0.01);
        Assertions.assertEquals(heightRow1, heightRow2, 0.01);

    }

    @Test
    public void threeWithLargeRowspanCellTestUnevenDistribution() {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);
        PdfPTable table = new PdfPTable(2);
        PdfPCell cell = new PdfPCell();
        cell.setRowspan(3);
        cell.addElement(new Chunk("rowspan\nrowspan\nrowspan\nrowspan\nrowspan\nrowspan\nrowspan"));
        table.addCell(cell);

        table.addCell("row1\nrow1\nrow1\nrow1\nrow1\nrow1");
        table.addCell("row2");
        table.addCell("row3");
        document.open();
        document.add(table);
        float heightRow1 = table.getRows().get(0).getMaxHeights();
        float heightRow2 = table.getRows().get(1).getMaxHeights();
        float heightRow3 = table.getRows().get(2).getMaxHeights();
        document.close();
        Assertions.assertEquals(heightRow2, heightRow3, 0.01);
        Assertions.assertNotEquals(heightRow1, heightRow2, 0.01);
        Assertions.assertTrue(heightRow1 > heightRow2);
    }

    @Test
    public void threeRowsLockedWidth() {
        Document document = new Document(PageSize.A4, 10, 10, 10, 10);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);

        float width = document.getPageSize().getWidth() - 20;

        float[] columns = {33.3F, 33.3F, 33.3F};
        PdfPTable table = new PdfPTable(columns);
        table.setTotalWidth(width * 0.5f);
        table.setLockedWidth(true);
        table.setHeaderRows(1);

        PdfPCell cell = new PdfPCell();
        cell.addElement(new Phrase("ITEM NO."));
        table.addCell(cell);
        cell = new PdfPCell();
        cell.addElement(new Phrase("PART"));
        table.addCell(cell);
        cell = new PdfPCell();
        cell.addElement(new Phrase("PROCESS"));
        table.addCell(cell);

        cell = new PdfPCell();
        cell.setRowspan(6);
        cell.addElement(new Phrase("item 1"));
        table.addCell(cell);

        cell = new PdfPCell();
        cell.setRowspan(3);
        cell.setMinimumHeight(30);
        cell.addElement(new Phrase("part 1"));
        table.addCell(cell);

        cell = new PdfPCell();
        cell.setRowspan(2);
        cell.setMinimumHeight(20);
        cell.addElement(new Phrase("process 1"));
        table.addCell(cell);

        cell = new PdfPCell();
        cell.setRowspan(2);
        cell.setMinimumHeight(20);
        cell.addElement(new Phrase("process 2"));
        table.addCell(cell);

        cell = new PdfPCell();
        cell.setRowspan(3);
        cell.setMinimumHeight(30);
        cell.addElement(new Phrase("part 2"));
        table.addCell(cell);

        cell = new PdfPCell();
        cell.setRowspan(2);
        cell.setMinimumHeight(20);
        cell.addElement(new Phrase("process 3"));
        table.addCell(cell);

        System.out.println("COLS");
        document.open();
        document.add(table);
        document.close();

        for (int i = 1; i < 6; i++) {
            System.out.println(table.rows.get(i).getMaxHeights() + ", " + i);
            Assertions.assertTrue(table.rows.get(i).getMaxHeights() > 5f, "Row " + i + " is too small");
            Assertions.assertEquals(table.rows.get(i).getMaxHeights(), table.rows.get(i + 1).getMaxHeights(), 0.01);
        }
    }

    /**
     * A cell with a rowspan that starts on one page and ends on the next one shows all of its lines (issue #1021).
     * The rows of the rowspan share the height of the cell, but the first page only shows the lines that fit there
     * completely, so the rows on the next page need more height for the rest of the lines.
     */
    @Test
    public void rowspanCellOverPageBreakKeepsAllLines() throws IOException {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);
        PdfPTable table = new PdfPTable(2);

        int groups = 100;
        for (int i = 0; i < groups; i++) {
            PdfPCell cell = new PdfPCell();
            cell.setRowspan(3);
            cell.addElement(new Chunk("rowspan1\nrowspan2\nrowspan3\nrowspan4\nrowspan5\nrowspan6\nrowspan7"));
            table.addCell(cell);

            table.addCell("row1");
            table.addCell("row2");
            table.addCell("row3");
        }

        document.open();
        document.add(table);
        document.close();

        PdfReader reader = new PdfReader(pdfOut.toByteArray());
        Assertions.assertTrue(reader.getNumberOfPages() > 1);
        PdfTextExtractor extractor = new PdfTextExtractor(reader);
        StringBuilder text = new StringBuilder();
        for (int page = 1; page <= reader.getNumberOfPages(); page++) {
            text.append(extractor.getTextFromPage(page)).append('\n');
        }
        reader.close();
        for (int line = 1; line <= 7; line++) {
            Assertions.assertEquals(groups, count(text.toString(), "rowspan" + line), "rowspan" + line);
        }
    }

    /**
     * With {@code setSplitLate(false)} a row in a rowspan is split at the end of the page. The cell with the rowspan
     * shows each of its lines once, whether the row it starts in or a later row of the rowspan is split, and whether
     * the rows have the same height or not.
     */
    @Test
    public void rowspanCellInSplitRowsKeepsAllLinesOnce() throws IOException {
        Document document = new Document(PageSize.A4);
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, pdfOut);
        PdfPTable table = new PdfPTable(2);
        table.setSplitLate(false);
        table.addCell("header 1");
        table.addCell("header 2");
        table.setHeaderRows(1);

        int groups = 20;
        int lines = 11;
        for (int group = 0; group < groups; group++) {
            StringBuilder content = new StringBuilder();
            for (int line = 0; line < lines; line++) {
                content.append(line == 0 ? "" : "\n").append("cell").append(group).append("line").append(line)
                        .append('.');
            }
            PdfPCell cell = new PdfPCell();
            cell.setRowspan(3);
            cell.setPadding(7);
            cell.addElement(new Chunk(content.toString()));
            table.addCell(cell);

            table.addCell("row1\nrow1");
            table.addCell("row2");
            table.addCell("row3");
        }

        document.open();
        document.add(table);
        document.close();

        PdfReader reader = new PdfReader(pdfOut.toByteArray());
        Assertions.assertTrue(reader.getNumberOfPages() > 1);
        PdfTextExtractor extractor = new PdfTextExtractor(reader);
        StringBuilder text = new StringBuilder();
        for (int page = 1; page <= reader.getNumberOfPages(); page++) {
            text.append(extractor.getTextFromPage(page)).append('\n');
        }
        reader.close();
        for (int group = 0; group < groups; group++) {
            for (int line = 0; line < lines; line++) {
                String word = "cell" + group + "line" + line + ".";
                Assertions.assertEquals(1, count(text.toString(), word), word);
            }
        }
    }

    private static int count(String text, String word) {
        int count = 0;
        int index = text.indexOf(word);
        while (index >= 0) {
            count++;
            index = text.indexOf(word, index + word.length());
        }
        return count;
    }
}
