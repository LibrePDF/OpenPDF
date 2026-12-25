package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * A cell in the header rows whose rowspan reaches into the body must not be split at the end of the header rows, see
 * issue #1529.
 */
class TableHeaderRowspanTest {

    @ParameterizedTest
    @ValueSource(strings = {"rowspan", "rowspanrowspanrowspanrowspanrowspanrowspanrowspanrowspanrowspanrowspan"})
    void headerRowWithRowspanIntoBodyIsDrawnAsWithoutHeader(String text) throws IOException {
        byte[] withHeader = createTable(1, text);
        byte[] withoutHeader = createTable(0, text);

        try (PdfReader readerWithHeader = new PdfReader(withHeader);
                PdfReader readerWithoutHeader = new PdfReader(withoutHeader)) {
            String extracted = new PdfTextExtractor(readerWithHeader).getTextFromPage(1).replaceAll("\\s", "");
            assertTrue(extracted.contains(text), extracted);
            // on the first page, the header rows directly precede the body, so they must be drawn the same way
            assertArrayEquals(readerWithoutHeader.getPageContent(1), readerWithHeader.getPageContent(1));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"rowspan", "rowspan rowspan rowspan rowspan rowspan rowspan rowspan rowspan"})
    void repeatedHeaderRowKeepsTextOfCellWithRowspanIntoBody(String text) throws IOException {
        byte[] pdf = createTableOnSmallPages(1, 0, text);

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isGreaterThan(1);
            String expected = text.replace(" ", "");
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                String extracted = new PdfTextExtractor(reader).getTextFromPage(page).replaceAll("\\s", "");
                assertThat(extracted).as("page %d", page).contains(expected).contains("header");
            }
        }
    }

    @Test
    void headerRowBeforeFooterRowKeepsTextOfCellWithRowspan() throws IOException {
        byte[] pdf = createTableOnSmallPages(2, 1, "rowspan");

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isGreaterThan(1);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                String extracted = new PdfTextExtractor(reader).getTextFromPage(page).replaceAll("\\s", "");
                assertThat(extracted).as("page %d", page).contains("rowspan").contains("header");
            }
        }
    }

    @Test
    void repeatedHeaderRowsWithoutRowspanIntoBodyAreNotExtended() throws IOException {
        PdfPTable table = new PdfPTable(2);
        table.setTotalWidth(280);
        PdfPCell cell = new PdfPCell();
        cell.setRowspan(2);
        cell.addElement(new Chunk("rowspan"));
        table.addCell(cell);
        table.addCell("header");
        table.addCell("row2");
        table.calculateHeights(true);

        assertThat(table.getHeaderRowspanOverflow(2)).isZero();
        assertThat(table.getHeaderRowspanOverflow(1)).isPositive();
        assertThat(table.getHeaderRows(1, 5f).getFirst().getMaxHeights())
                .isEqualTo(table.getRowHeight(0) + 5f);
    }

    private static byte[] createTableOnSmallPages(int headerRows, int footerRows, String text) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try (Document document = new Document(new Rectangle(300, 160), 10, 10, 10, 10)) {
            PdfWriter.getInstance(document, outputStream);
            document.open();
            PdfPTable table = new PdfPTable(2);
            table.setTotalWidth(280);
            table.setLockedWidth(true);
            table.setHeaderRows(headerRows);
            table.setFooterRows(footerRows);
            PdfPCell cell = new PdfPCell();
            cell.setRowspan(2);
            cell.addElement(new Chunk(text));
            table.addCell(cell);
            table.addCell("header");
            table.addCell(footerRows > 0 ? "footer" : "row2");
            for (int i = 0; i < 20; i++) {
                table.addCell("cell" + i);
            }
            document.add(table);
        }
        return outputStream.toByteArray();
    }

    private static byte[] createTable(int headerRows, String text) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4, 10, 10, 10, 10)) {
            PdfWriter.getInstance(document, outputStream);
            document.open();
            PdfPTable table = new PdfPTable(new float[] {50f, 50f});
            table.setTotalWidth(document.getPageSize().getWidth() - 20);
            table.setLockedWidth(true);
            table.setHeaderRows(headerRows);
            PdfPCell cell = new PdfPCell();
            cell.setRowspan(2);
            cell.addElement(new Chunk(text));
            table.addCell(cell);
            table.addCell("row1");
            table.addCell("row2");
            document.add(table);
        }
        return outputStream.toByteArray();
    }
}
