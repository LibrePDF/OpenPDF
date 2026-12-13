package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * {@link PdfPTable#setSkipFirstHeader(boolean)} for a table that is not added to the document directly.
 */
class SkipFirstHeaderTest {

    @Test
    void headerOfTableInCellIsSkippedOnFirstPage() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter.getInstance(document, out);
        document.open();
        PdfPTable parentTable = new PdfPTable(1);
        parentTable.setWidthPercentage(100);
        parentTable.setSplitLate(false);
        PdfPCell cell = new PdfPCell(tableWithHeader(100, true));
        cell.setBorder(Rectangle.NO_BORDER);
        parentTable.addCell(cell);
        document.add(parentTable);
        document.close();

        List<String> pages = textOfPages(out.toByteArray());

        assertThat(pages).hasSizeGreaterThan(1);
        assertThat(pages.getFirst()).contains("ROW 0").doesNotContain("HEADER");
        assertThat(pages.subList(1, pages.size())).allSatisfy(page -> assertThat(page).contains("HEADER 1", "HEADER 2"));
        assertThat(pages.getLast()).contains("ROW 99");
    }

    @Test
    void headerOfTableInCellIsKeptWithoutSkipFirstHeader() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter.getInstance(document, out);
        document.open();
        PdfPTable parentTable = new PdfPTable(1);
        parentTable.setSplitLate(false);
        parentTable.addCell(new PdfPCell(tableWithHeader(100, false)));
        document.add(parentTable);
        document.close();

        List<String> pages = textOfPages(out.toByteArray());

        assertThat(pages).hasSizeGreaterThan(1);
        assertThat(pages).allSatisfy(page -> assertThat(page).contains("HEADER 1", "HEADER 2"));
    }

    @Test
    void headerOfFirstTableInColumnIsSkipped() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        ColumnText column = new ColumnText(writer.getDirectContent());
        column.addElement(tableWithHeader(100, true));
        int status = ColumnText.NO_MORE_COLUMN;
        while (ColumnText.hasMoreText(status)) {
            column.setSimpleColumn(36, 36, 559, 806);
            status = column.go();
            if (ColumnText.hasMoreText(status)) {
                document.newPage();
            }
        }
        document.close();

        List<String> pages = textOfPages(out.toByteArray());

        assertThat(pages).hasSizeGreaterThan(1);
        assertThat(pages.getFirst()).contains("ROW 0").doesNotContain("HEADER");
        assertThat(pages.subList(1, pages.size())).allSatisfy(page -> assertThat(page).contains("HEADER 1", "HEADER 2"));
        assertThat(pages.getLast()).contains("ROW 99");
    }

    private static PdfPTable tableWithHeader(int rows, boolean skipFirstHeader) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        table.setHeaderRows(2);
        table.setSkipFirstHeader(skipFirstHeader);
        table.setSplitLate(false);
        table.addCell(new PdfPCell(new Phrase("HEADER 1")));
        table.addCell(new PdfPCell(new Phrase("HEADER 2")));
        for (int i = 0; i < rows; i++) {
            table.addCell(new PdfPCell(new Phrase("ROW " + i)));
        }
        return table;
    }

    private static List<String> textOfPages(byte[] pdf) throws IOException {
        List<String> pages = new ArrayList<>();
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                pages.add(extractor.getTextFromPage(page));
            }
        }
        return pages;
    }
}
