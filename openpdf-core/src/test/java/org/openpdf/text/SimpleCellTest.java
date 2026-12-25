package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

class SimpleCellTest {

    @Test
    void createPdfPCellAppliesDefaultZeroForNaNSpacingAndPadding() {
        SimpleCell row = new SimpleCell(SimpleCell.ROW);
        SimpleCell cell = new SimpleCell(SimpleCell.CELL);
        cell.setPadding_left(5f);
        cell.setSpacing_left(3f);
        cell.setPadding(2f);

        PdfPCell pdfPCell = cell.createPdfPCell(row);

        assertThat(pdfPCell.getPaddingLeft()).isEqualTo(8f);
        assertThat(pdfPCell.getPaddingRight()).isEqualTo(2f);
        assertThat(pdfPCell.getPaddingTop()).isEqualTo(2f);
        assertThat(pdfPCell.getPaddingBottom()).isEqualTo(2f);
    }

    @Test
    void addElementAcceptsValidContentAndRejectsInvalidElement() throws BadElementException {
        SimpleCell cell = new SimpleCell(SimpleCell.CELL);
        cell.addElement(new Paragraph("valid paragraph"));

        assertThat(cell.getContent()).hasSize(1);
        Table invalidElement = new Table(2);
        assertThatThrownBy(() -> cell.addElement(invalidElement))
                .isInstanceOf(BadElementException.class);
    }

    @Test
    void createdCellHasTheBorderWidthsOfTheSidesOfTheCell() throws BadElementException {
        SimpleCell cell = new SimpleCell(SimpleCell.CELL);
        cell.setBorderWidth(1f);
        cell.setBorderWidthLeft(7f);

        Cell created = cell.createCell(new SimpleCell(SimpleCell.ROW));

        assertThat(created.isUseVariableBorders()).isTrue();
        assertThat(created.getBorderWidthLeft()).isEqualTo(7f);
        assertThat(created.getBorderWidthRight()).isEqualTo(1f);
    }

    @Test
    void createdCellKeepsTheBorderWidthsOfTheSidesOfTheRow() throws BadElementException {
        SimpleCell row = new SimpleCell(SimpleCell.ROW);
        row.setBorderWidth(1f);
        row.setBorderWidthLeft(7f);

        Cell created = new SimpleCell(SimpleCell.CELL).createCell(row);

        assertThat(created.isUseVariableBorders()).isTrue();
        assertThat(created.getBorderWidthLeft()).isEqualTo(7f);
    }

    @Test
    void createdCellWithoutBorderWidthsOfSidesHasNoVariableBorders() throws BadElementException {
        Cell created = new SimpleCell(SimpleCell.CELL).createCell(new SimpleCell(SimpleCell.ROW));

        assertThat(created.isUseVariableBorders()).isFalse();
    }

    @Test
    void borderWidthOfASideIsDrawn() throws Exception {
        SimpleCell cell = new SimpleCell(SimpleCell.CELL);
        cell.setBorderWidth(1f);
        cell.setBorderWidthLeft(7f);
        cell.addElement(new Paragraph("text"));
        PdfPTable table = new PdfPTable(1);
        table.addCell(cell.createPdfPCell(new SimpleCell(SimpleCell.ROW)));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(table);
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            assertThat(content.lines()).contains("1 w", "7 w");
        }
    }
}
