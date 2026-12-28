package org.openpdf.text.html.simpleparser;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Element;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPRow;
import org.openpdf.text.pdf.PdfPTable;

/**
 * Tables whose rows do not all have the same number of cells.
 */
class HTMLWorkerTableTest {

    @Test
    void shorterRowKeepsTheCellsOfTheFollowingRows() throws IOException {
        PdfPTable table = parseTable("<table><tr><td>A1</td><td>A2</td></tr><tr><td>B1</td></tr>"
                + "<tr><td>C1</td><td>C2</td></tr></table>");

        assertThat(rowTexts(table)).containsExactly("A1|A2", "B1|", "C1|C2");
    }

    @Test
    void shorterLastRowIsKept() throws IOException {
        PdfPTable table = parseTable("<table><tr><td>A1</td><td>A2</td></tr><tr><td>B1</td></tr></table>");

        assertThat(rowTexts(table)).containsExactly("A1|A2", "B1|");
    }

    @Test
    void longerLaterRowAddsColumns() throws IOException {
        PdfPTable table = parseTable("<table><tr><td>A1</td></tr><tr><td>B1</td><td>B2</td></tr></table>");

        assertThat(table.getNumberOfColumns()).isEqualTo(2);
        assertThat(rowTexts(table)).containsExactly("A1|", "B1|B2");
    }

    @Test
    void largeColspanAtTheEndOfALaterRowDoesNotAddColumns() throws IOException {
        PdfPTable table = parseTable("<table><tr><td>A1</td><td>A2</td></tr>"
                + "<tr><td colspan=\"100\">B1</td></tr></table>");

        assertThat(table.getNumberOfColumns()).isEqualTo(2);
        assertThat(rowTexts(table)).containsExactly("A1|A2", "B1");
    }

    @Test
    void largeColspanOfATitleRowDoesNotAddColumns() throws IOException {
        PdfPTable table = parseTable("<table><tr><td colspan=\"100\">A1</td></tr>"
                + "<tr><td>B1</td><td>B2</td></tr></table>");

        assertThat(table.getNumberOfColumns()).isEqualTo(2);
        assertThat(rowTexts(table)).containsExactly("A1", "B1|B2");
    }

    @Test
    void columnsTakenByARowspanAreCounted() throws IOException {
        PdfPTable table = parseTable("<table><tr><td rowspan=\"2\">A1</td><td>A2</td></tr>"
                + "<tr><td>B1</td><td>B2</td></tr></table>");

        assertThat(table.getNumberOfColumns()).isEqualTo(3);
        assertThat(rowTexts(table)).containsExactly("A1|A2|", "-|B1|B2");
    }

    @Test
    void addedCellsHaveNoBorderAndTheDefaultCellIsUnchanged() throws IOException {
        PdfPTable table = parseTable("<table border=\"1\"><tr><td>A1</td><td>A2</td></tr>"
                + "<tr><td>B1</td></tr></table>");

        assertThat(table.getRow(1).getCells()[1].getBorder()).isEqualTo(Rectangle.NO_BORDER);
        assertThat(table.getDefaultCell().getBorder()).isEqualTo(new PdfPTable(1).getDefaultCell().getBorder());
    }

    private static PdfPTable parseTable(String html) throws IOException {
        List<Element> elements = HTMLWorker.parseToList(new StringReader(html), null);
        assertThat(elements).hasSize(1);
        return (PdfPTable) elements.get(0);
    }

    /**
     * One string for each row, with its cells separated by '|'. A position covered by a cell above is '-'.
     */
    private static List<String> rowTexts(PdfPTable table) {
        List<String> rows = new ArrayList<>();
        for (PdfPRow row : table.getRows()) {
            List<String> cells = new ArrayList<>();
            PdfPCell[] rowCells = row.getCells();
            for (int i = 0; i < rowCells.length; i++) {
                if (rowCells[i] == null) {
                    cells.add("-");
                } else {
                    cells.add(text(rowCells[i]));
                    i += rowCells[i].getColspan() - 1;
                }
            }
            rows.add(String.join("|", cells));
        }
        return rows;
    }

    private static String text(PdfPCell cell) {
        StringBuilder text = new StringBuilder();
        if (cell.getCompositeElements() != null) {
            for (Object element : cell.getCompositeElements()) {
                for (Element chunk : ((Element) element).getChunks()) {
                    text.append(((Chunk) chunk).getContent());
                }
            }
        }
        return text.toString();
    }
}
