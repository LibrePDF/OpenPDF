package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import org.openpdf.text.error_messages.MessageLocalization;

class PdfPTableTest {

    @Test
    void whenAddCellWithSelf_shouldThrowException() {
        PdfPTable table = new PdfPTable(1);
        assertThatThrownBy(() -> table.addCell(table))
                .isInstanceOf(DocumentException.class)
                .hasMessage("Unable to add self to table contents.");
    }

    @Test
    void whenAddCellWithSelf_shouldThrowException_pt() throws IOException {
        MessageLocalization.setLanguage("pt", null);
        PdfPTable table = new PdfPTable(1);
        assertThatThrownBy(() -> table.addCell(table))
                .isInstanceOf(DocumentException.class)
                .hasMessage("Não é possível adicionar a si mesmo ao conteúdo da tabela.");
        MessageLocalization.setLanguage("en", null);
    }

    @Test
    void rowspanInPageHeaderHasSameHeightAsInBody() throws DocumentException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        List<Float> heights = new ArrayList<>();
        PdfPTable table = new PdfPTable(5);
        PdfPCell cell = new PdfPCell(new Phrase("Gets truncated"));
        cell.setRowspan(5);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(1);
        cell.setCellEvent((c, position, canvases) -> heights.add(position.getHeight()));
        table.addCell(cell);
        for (int i = 0; i < 5; i++) {
            PdfPCell rowCell = new PdfPCell(new Phrase("Row " + (i + 1)));
            rowCell.setColspan(4);
            rowCell.setFixedHeight(20f);
            table.addCell(rowCell);
        }
        table.setTotalWidth(500f);
        table.setLockedWidth(true);
        try (Document document = new Document(PageSize.A4, 36, 36, 156, 36)) {
            PdfWriter writer = PdfWriter.getInstance(document, outputStream);
            writer.setPageEvent(new PdfPageEventHelper() {
                @Override
                public void onEndPage(PdfWriter writer, Document page) {
                    table.writeSelectedRows(0, -1, page.left(), page.top() + 110f,
                            writer.getDirectContent());
                }
            });
            document.open();
            document.add(table);
        }
        assertThat(heights).containsExactly(100f, 100f);
    }

    @Test
    void repeatedHeaderRowspanStopsAtHeaderBoundary() throws DocumentException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        List<Float> heights = new ArrayList<>();
        PdfPTable table = new PdfPTable(2);
        table.setHeaderRows(1);
        table.setSplitRows(false);
        table.getDefaultCell().setFixedHeight(20f);
        PdfPCell span = new PdfPCell(new Phrase("S"));
        span.setRowspan(2);
        span.setCellEvent((c, p, layers) -> heights.add(p.getHeight()));
        table.addCell(span);
        table.addCell("H");
        table.addCell("A");
        table.addCell("B");
        table.addCell("C");
        try (Document document = new Document(PageSize.A4, 36, 36, 156, 36)) {
            PdfWriter writer = PdfWriter.getInstance(document, outputStream);
            document.open();
            ColumnText ct = new ColumnText(writer.getDirectContent());
            ct.addElement(table);
            ct.setSimpleColumn(36, 700, 236, 745);
            ct.go();
            ct.setSimpleColumn(260, 700, 460, 745);
            ct.go();
        }
        assertThat(heights).containsExactly(40f, 20f);
    }

}