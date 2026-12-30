package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * A table that is added to a document in parts, with {@link PdfPTable#setComplete(boolean)}, has the same pages as one
 * that is added at once. A page of these documents has exactly the height of 10 rows.
 */
class PdfPTableInPartsTest {

    private static final float ROW_HEIGHT = 30;

    private PdfWriter writer;

    @ParameterizedTest
    @CsvSource({
            "0, 0, true, true", "0, 0, false, true", "0, 0, true, false",
            "1, 0, true, true", "1, 0, false, true", "1, 0, true, false",
            "1, 1, true, true", "1, 1, false, true", "1, 1, true, false",
            "2, 1, true, true", "2, 1, false, true", "2, 1, true, false"})
    void partsHaveTheSamePagesAsTheWholeTable(int header, int footer, boolean splitLate, boolean splitRows)
            throws Exception {
        for (int textHeight = 0; textHeight <= 60; textHeight += 20) {
            float spacing = (float) textHeight;
            List<List<String>> expected = null;
            for (int partSize = 36; partSize > 0; partSize--) {
                PdfPTable table = table(header, footer);
                table.setSplitLate(splitLate);
                table.setSplitRows(splitRows);
                table.setSpacingBefore(5);
                table.setSpacingAfter(5);
                int size = partSize;
                List<List<String>> pages = pages(document -> {
                    if (spacing > 0) {
                        document.add(text(spacing));
                    }
                    addInParts(document, table, 36, size);
                });
                expected = expected == null ? pages : expected;

                assertThat(pages).as("text of %f, parts of %d rows", spacing, partSize).isEqualTo(expected);
            }
        }
    }

    @Test
    void headerIsRepeatedAfterANewPageBetweenParts() throws Exception {
        PdfPTable table = table(1, 0);
        List<List<String>> pages = pages(document -> {
            table.setComplete(false);
            document.add(rows(table, 0, 2));
            document.newPage();
            table.setComplete(true);
            document.add(rows(table, 2, 4));
        });

        assertThat(pages).containsExactly(List.of("h0", "r0", "r1"), List.of("h0", "r2", "r3"));
    }

    @Test
    void emptyFirstPartDoesNotCount() throws Exception {
        PdfPTable table = table(1, 1);
        List<List<String>> pages = pages(document -> {
            document.add(text(20));
            table.setComplete(false);
            document.add(table);
            table.setComplete(true);
            document.add(rows(table, 0, 2));
        });

        assertThat(pages).containsExactly(List.of("h0", "r0", "r1", "f0"));
    }

    @Test
    void phraseAfterAPartStaysOnThePage() throws Exception {
        PdfPTable table = table(0, 0);
        List<List<String>> pages = pages(document -> {
            table.setComplete(false);
            document.add(rows(table, 0, 10));
            document.add(new Phrase("r10"));
        });

        assertThat(pages).containsExactly(names(0, 10), names(10, 11));
    }

    @Test
    void footerIsOmittedWhenOtherContentTookItsRoom() throws Exception {
        PdfPTable table = table(1, 1);
        List<List<String>> pages = pages(document -> {
            document.add(text(5));
            table.setComplete(false);
            document.add(rows(table, 0, 2));
            document.add(rows(table(0, 0), 20, 26));
            table.setComplete(true);
            document.add(rows(table, 2, 3));
        });

        assertThat(pages).containsExactly(
                List.of("h0", "r0", "r1", "r20", "r21", "r22", "r23", "r24", "r25"),
                List.of("h0", "r2", "f0"));
    }

    @Test
    void simulationDoesNotChangeTheTable() throws Exception {
        PdfPTable table = rows(table(1, 1), 0, 1);
        table.flushContent();
        pages(document -> {
            ColumnText column = new ColumnText(writer.getDirectContent());
            column.setSimpleColumn(10, 10, 290, 10 + 1.5f * ROW_HEIGHT);
            column.addElement(text(20));
            column.addElement(rows(table, 1, 2));

            assertThat(column.go(true)).isEqualTo(ColumnText.NO_MORE_COLUMN);
            assertThat(table.isSkipFirstHeader()).isTrue();
            document.add(new Phrase("text"));
        });
    }

    @Test
    void tableWithoutItsBodyRowsStartsAgain() {
        PdfPTable table = rows(table(1, 1), 0, 1);
        table.flushContent();
        assertThat(table.isFlushed()).isTrue();

        table.deleteBodyRows();

        assertThat(table.isFlushed()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void partsInAColumnTextKeepTheirRows(int footer) throws Exception {
        PdfPTable table = table(1, footer);
        List<List<String>> pages = pages(document -> {
            ColumnText column = new ColumnText(writer.getDirectContent());
            column.setSimpleColumn(10, 10, 290, 10 + 10 * ROW_HEIGHT);
            table.setComplete(false);
            for (int row = 0; row < 12; row += 2) {
                column.addElement(rows(table, row, row + 2));
                while (ColumnText.hasMoreText(column.go())) {
                    document.newPage();
                    column.setSimpleColumn(10, 10, 290, 10 + 10 * ROW_HEIGHT);
                }
                table.flushContent();
            }
        });

        assertThat(bodyRows(pages)).containsExactlyElementsOf(names(0, 12));
    }

    @Test
    void partsInAMultiColumnTextKeepTheirRows() throws Exception {
        PdfPTable table = table(1, 0);
        List<List<String>> pages = pages(document -> {
            table.setComplete(false);
            for (int row = 0; row < 15; row += 5) {
                MultiColumnText columns = new MultiColumnText();
                columns.addRegularColumns(10, 290, 10, 2);
                columns.addElement(rows(table, row, row + 5));
                document.add(columns);
                table.flushContent();
            }
        });

        assertThat(bodyRows(pages)).containsExactlyElementsOf(names(0, 15));
    }

    @Test
    void headerIsNotRepeatedOnTheSamePage() throws Exception {
        List<List<String>> pages = pages(document -> addInParts(document, table(1, 1), 6, 2));

        assertThat(pages).containsExactly(List.of("h0", "r0", "r1", "r2", "r3", "r4", "r5", "f0"));
    }

    @Test
    void groupOfRowsMovesAfterTheFooter() throws Exception {
        PdfPTable table = table(1, 1);
        List<List<String>> pages = pages(document -> {
            table.setComplete(false);
            document.add(rows(table, 0, 5));
            rows(table, 5, 10).keepRowsTogether(2, 7);
            table.setComplete(true);
            document.add(table);
        });

        assertThat(pages).containsExactly(
                List.of("h0", "r0", "r1", "r2", "r3", "r4", "f0"),
                List.of("h0", "r5", "r6", "r7", "r8", "r9", "f0"));
    }

    @Test
    void tableWithoutRoomForItsFirstRowStartsOnTheNextPage() throws Exception {
        List<List<String>> pages = pages(document -> {
            document.add(text(8.5f * ROW_HEIGHT));
            addInParts(document, table(1, 1), 4, 2);
        });

        assertThat(pages).containsExactly(List.of(), List.of("h0", "r0", "r1", "r2", "r3", "f0"));
    }

    @Test
    void footerFitsOnThePageWhenTheFirstHeaderIsSkipped() throws Exception {
        PdfPTable table = rows(table(1, 1), 0, 12);
        table.setSkipFirstHeader(true);

        assertThat(pages(document -> document.add(table))).containsExactly(
                List.of("r0", "r1", "r2", "r3", "r4", "r5", "r6", "r7", "r8", "f0"),
                List.of("h0", "r9", "r10", "r11", "f0"));
    }

    private static List<String> names(int start, int end) {
        return IntStream.range(start, end).mapToObj(row -> "r" + row).toList();
    }

    private static List<String> bodyRows(List<List<String>> pages) {
        return pages.stream().flatMap(List::stream).filter(name -> name.startsWith("r")).toList();
    }

    private static Paragraph text(float height) {
        Paragraph text = new Paragraph(height, "text");
        text.setSpacingAfter(3);
        return text;
    }

    private static PdfPTable table(int header, int footer) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        IntStream.range(0, header).forEach(row -> table.addCell(cell("h" + row)));
        IntStream.range(0, footer).forEach(row -> table.addCell(cell("f" + row)));
        table.setHeaderRows(header + footer);
        table.setFooterRows(footer);
        return table;
    }

    private static PdfPTable rows(PdfPTable table, int start, int end) {
        IntStream.range(start, end).forEach(row -> table.addCell(cell("r" + row)));
        return table;
    }

    private static PdfPCell cell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text));
        cell.setFixedHeight(ROW_HEIGHT);
        return cell;
    }

    private static void addInParts(Document document, PdfPTable table, int rows, int partSize) {
        table.setComplete(false);
        for (int start = 0; start < rows; start += partSize) {
            int end = Math.min(start + partSize, rows);
            rows(table, start, end);
            table.setComplete(end == rows);
            document.add(table);
        }
    }

    /**
     * Gets the rows on each page, from top to bottom.
     */
    private List<List<String>> pages(Consumer<Document> content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(new Rectangle(300, 10 * ROW_HEIGHT + 20), 10, 10, 10, 10)) {
            writer = PdfWriter.getInstance(document, out);
            document.open();
            content.accept(document);
        }
        List<List<String>> pages = new ArrayList<>();
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                pages.add(Stream.of(extractor.getTextFromPage(page).split("\\s+"))
                        .filter(text -> text.matches("[hrf]\\d+")).toList());
            }
        }
        return pages;
    }
}
