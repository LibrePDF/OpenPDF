package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.openpdf.text.Element;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * A page of these documents has room for 10 rows.
 */
class PdfPTableKeepRowsTogetherTest {

    private static final float ROW_HEIGHT = 30;

    private PdfWriter writer;

    @Test
    void rowsAreSplitByDefault() throws Exception {
        assertThat(pages(table(15))).containsExactly(rows(0, 10), rows(10, 15));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void groupMovesToTheNextPage(boolean splitLate) throws Exception {
        PdfPTable table = table(15);
        table.setSplitLate(splitLate);
        table.keepRowsTogether(8, 12);

        assertThat(pages(table)).containsExactly(rows(0, 8), rows(8, 15));
    }

    @Test
    void groupMovesWhenItsFirstRowDoesNotFit() throws Exception {
        PdfPTable table = table(15);
        table.setSplitLate(false);
        table.getRow(9).getCells()[0].setFixedHeight(2 * ROW_HEIGHT);
        table.keepRowsTogether(9, 12);

        assertThat(pages(table)).containsExactly(rows(0, 9), rows(9, 15));
    }

    @Test
    void groupThatFitsStaysOnThePage() throws Exception {
        PdfPTable table = table(15);
        table.keepRowsTogether(6, 10);

        assertThat(pages(table)).containsExactly(rows(0, 10), rows(10, 15));
    }

    @Test
    void adjacentGroupsAreSeparate() throws Exception {
        PdfPTable table = table(15);
        for (int start = 0; start < 15; start += 3) {
            table.keepRowsTogether(start, start + 3);
        }

        assertThat(pages(table)).containsExactly(rows(0, 9), rows(9, 15));
    }

    @Test
    void rowNumbersThatFollowEachOtherAreOneGroup() throws Exception {
        PdfPTable table = table(15);
        table.keepRowsTogether(new int[]{10, 2, 9, 3, 11});

        assertThat(IntStream.range(0, 15).filter(row -> table.getRow(row).isMayNotBreak())).containsExactly(3, 10, 11);
        assertThat(pages(table)).containsExactly(rows(0, 9), rows(9, 15));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void groupThatIsHigherThanAPageIsSplit(boolean splitLate) throws Exception {
        PdfPTable table = table(28);
        table.setSplitLate(splitLate);
        table.keepRowsTogether(3, 25);

        assertThat(pages(table)).containsExactly(rows(0, 3), rows(3, 13), rows(13, 23), rows(23, 28));
    }

    @Test
    void groupAtTheStartOfTheTableMovesWithTheHeader() throws Exception {
        PdfPTable table = table(8);
        table.setHeaderRows(1);
        table.keepRowsTogether(1, 6);
        Paragraph text = new Paragraph("text");
        text.setSpacingAfter(4 * ROW_HEIGHT);

        assertThat(pages(text, table)).containsExactly(List.of(), rows(0, 8));
    }

    @Test
    void headerAndFooterAreRepeated() throws Exception {
        PdfPTable table = table(17);
        table.setHeaderRows(2);
        table.setFooterRows(1);
        table.keepRowsTogether(8, 12);

        assertThat(pages(table)).containsExactly(
                List.of("r0", "r2", "r3", "r4", "r5", "r6", "r7", "r1"),
                List.of("r0", "r8", "r9", "r10", "r11", "r12", "r13", "r14", "r15", "r1"),
                List.of("r0", "r16", "r1"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void headerIsRepeatedWhenAPartOfTheTableMoves(boolean copied) throws Exception {
        PdfPTable firstPart = table(7);
        firstPart.setHeaderRows(1);
        firstPart.setComplete(false);

        List<List<String>> pages = pages(document -> {
            document.add(firstPart);
            PdfPTable table = copied ? new PdfPTable(firstPart) : firstPart;
            for (int row = 7; row < 12; row++) {
                table.addCell(cell(row));
            }
            table.keepRowsTogether(1, 6);
            table.setComplete(true);
            document.add(table);
        });

        assertThat(pages).containsExactly(rows(0, 7), List.of("r0", "r7", "r8", "r9", "r10", "r11"));
    }

    @Test
    void groupInANestedTableStaysTogether() throws Exception {
        PdfPTable nested = table(15);
        nested.keepRowsTogether(8, 12);

        assertThat(pages(nest(nested))).containsExactly(rows(0, 8), rows(8, 15));
    }

    @Test
    void copyOfATableKeepsTheGroup() throws Exception {
        PdfPTable table = table(15);
        table.keepRowsTogether(8, 12);

        assertThat(pages(new PdfPTable(table))).containsExactly(rows(0, 8), rows(8, 15));
    }

    @ParameterizedTest
    @CsvSource({"7, true, false", "7, false, false", "6, true, false", "6, false, false", "6, false, true"})
    void cellWithARowspanContinuesAfterTheGroupMoved(int spanRow, boolean splitLate, boolean nested) throws Exception {
        PdfPTable table = rowspanTable(25, spanRow, 4, 6);
        table.setSplitLate(splitLate);
        table.keepRowsTogether(8, 13);

        List<List<String>> pages = pages(nested ? nest(table) : table);

        assertThat(pages.get(0)).contains("r7").doesNotContain("r8");
        assertComplete(pages, 25, 6);
    }

    @Test
    void cellWithARowspanContinuesOverSeveralPages() throws Exception {
        PdfPTable table = rowspanTable(25, 4, 16, 28);
        table.setSplitLate(false);
        table.keepRowsTogether(8, 12);
        table.keepRowsTogether(16, 20);

        assertComplete(pages(table), 25, 28);
    }

    @Test
    void cellWithARowspanContinuesAfterAGroupMovedInASplitTable() throws Exception {
        PdfPTable table = rowspanTable(28, 17, 4, 6);
        table.setSplitLate(false);
        table.keepRowsTogether(18, 23);

        assertComplete(pages(table), 28, 6);
    }

    @Test
    void cellWithARowspanContinuesInAColumnWithoutFirstLineAdjustment() throws Exception {
        PdfPTable table = rowspanTable(25, 7, 4, 6);
        table.setSplitLate(false);
        table.keepRowsTogether(8, 24);

        assertComplete(columnPages(table), 25, 6);
    }

    @Test
    void groupIsMovedOnlyOnceInAColumn() throws Exception {
        PdfPTable table = table(15);
        table.keepRowsTogether(0, 15);

        assertThat(columnPages(table).stream().flatMap(List::stream)).containsExactlyElementsOf(rows(0, 15));
    }

    @Test
    void deletingTheFirstRowOfAGroupKeepsGroupsSeparate() {
        PdfPTable table = table(15);
        table.keepRowsTogether(4, 8);
        table.keepRowsTogether(8, 12);

        table.deleteRow(8);

        assertThat(IntStream.range(0, 14).filter(row -> table.getRow(row).isMayNotBreak()))
                .containsExactly(5, 6, 7, 9, 10);
    }

    @Test
    void rowsMustExist() {
        PdfPTable table = table(3);

        assertThatThrownBy(() -> table.keepRowsTogether(1, 4)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> table.keepRowsTogether(new int[]{-1})).isInstanceOf(IndexOutOfBoundsException.class);
    }

    private static PdfPTable table(int rows) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        for (int row = 0; row < rows; row++) {
            table.addCell(cell(row));
        }
        return table;
    }

    /**
     * Creates a table whose first column has a cell with a rowspan and the lines r100, r101 and so on.
     */
    private static PdfPTable rowspanTable(int rows, int spanRow, int rowspan, int lines) {
        PdfPTable table = new PdfPTable(2);
        for (int row = 0; row < rows; row++) {
            if (row == spanRow) {
                PdfPCell cell = new PdfPCell(new Phrase(String.join("\n", rows(100, 100 + lines))));
                cell.setRowspan(rowspan);
                table.addCell(cell);
            } else if (row < spanRow || row >= spanRow + rowspan) {
                table.addCell("");
            }
            table.addCell(cell(row));
        }
        return table;
    }

    private static void assertComplete(List<List<String>> pages, int rows, int lines) {
        assertThat(pages.stream().flatMap(List::stream)).containsExactlyInAnyOrderElementsOf(
                Stream.concat(rows(0, rows).stream(), rows(100, 100 + lines).stream()).toList());
    }

    private static PdfPTable nest(PdfPTable nested) {
        PdfPCell cell = new PdfPCell(nested);
        cell.setPadding(0);
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        table.addCell(cell);
        return table;
    }

    private static PdfPCell cell(int row) {
        PdfPCell cell = new PdfPCell(new Phrase("r" + row));
        cell.setFixedHeight(ROW_HEIGHT);
        return cell;
    }

    private static List<String> rows(int start, int end) {
        return IntStream.range(start, end).mapToObj(row -> "r" + row).toList();
    }

    private List<List<String>> columnPages(PdfPTable table) throws Exception {
        return pages(document -> {
            ColumnText column = new ColumnText(writer.getDirectContent());
            column.setAdjustFirstLine(false);
            column.addElement(table);
            for (int page = 0; page < 6; page++) {
                column.setSimpleColumn(10, 10, 290, 10 * ROW_HEIGHT + 11);
                if (!ColumnText.hasMoreText(column.go())) {
                    break;
                }
                document.newPage();
            }
        });
    }

    private List<List<String>> pages(Element... elements) throws Exception {
        return pages(document -> {
            for (Element element : elements) {
                document.add(element);
            }
        });
    }

    /**
     * Gets the rows on each page, from top to bottom.
     */
    private List<List<String>> pages(Consumer<Document> content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(new Rectangle(300, 10 * ROW_HEIGHT + 21), 10, 10, 10, 10)) {
            writer = PdfWriter.getInstance(document, out);
            document.open();
            content.accept(document);
        }
        List<List<String>> pages = new ArrayList<>();
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                pages.add(Stream.of(extractor.getTextFromPage(page).split("\\s+")).filter(s -> s.matches("r\\d+"))
                        .toList());
            }
        }
        return pages;
    }
}
