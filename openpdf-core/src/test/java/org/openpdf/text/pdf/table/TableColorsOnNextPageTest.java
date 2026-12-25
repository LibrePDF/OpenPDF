package org.openpdf.text.pdf.table;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Cell;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Phrase;
import org.openpdf.text.Table;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.CMYKColor;
import org.openpdf.text.pdf.PatternColor;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfPatternPainter;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfShading;
import org.openpdf.text.pdf.PdfShadingPattern;
import org.openpdf.text.pdf.PdfSpotColor;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.ShadingColor;
import org.openpdf.text.pdf.SpotColor;

/**
 * The colors of the cells of a {@link Table} that continues on the next page.
 */
class TableColorsOnNextPageTest {

    private static final int ROWS = 80;

    @Test
    void spotColorOfBorderIsUsedOnEveryPage() throws Exception {
        PdfSpotColor spotColor = new PdfSpotColor("Corporate Blue", new CMYKColor(1f, 0.5f, 0f, 0.3f));
        byte[] pdf = createPdf(writer -> cell -> cell.setBorderColor(new SpotColor(spotColor, 0.8f)));

        assertEveryPageUses(pdf, PdfName.COLORSPACE, " CS 0.8 SCN");
    }

    @Test
    void spotColorOfBackgroundIsUsedOnEveryPage() throws Exception {
        PdfSpotColor spotColor = new PdfSpotColor("Corporate Blue", new CMYKColor(1f, 0.5f, 0f, 0.3f));
        byte[] pdf = createPdf(writer -> cell -> cell.setBackgroundColor(new SpotColor(spotColor, 0.8f)));

        assertEveryPageUses(pdf, PdfName.COLORSPACE, " cs 0.8 scn");
    }

    @Test
    void patternOfBackgroundIsUsedOnEveryPage() throws Exception {
        byte[] pdf = createPdf(writer -> {
            PdfPatternPainter painter = writer.getDirectContent().createPattern(4, 4);
            painter.setColorFill(Color.RED);
            painter.rectangle(0, 0, 2, 2);
            painter.fill();
            return cell -> cell.setBackgroundColor(new PatternColor(painter));
        });

        assertEveryPageUses(pdf, PdfName.PATTERN, "/Pattern cs");
    }

    @Test
    void shadingOfBackgroundIsUsedOnEveryPage() throws Exception {
        byte[] pdf = createPdf(writer -> {
            PdfShading shading = PdfShading.simpleAxial(writer, 0, 0, 500, 500, Color.RED, Color.BLUE);
            return cell -> cell.setBackgroundColor(new ShadingColor(new PdfShadingPattern(shading)));
        });

        assertEveryPageUses(pdf, PdfName.PATTERN, "/Pattern cs");
    }

    @Test
    void rgbColorOnNextPageIsRejectedInPdfX1a() throws Exception {
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
        writer.setPDFXConformance(PdfWriter.PDFX1A2001);
        document.open();
        BaseFont baseFont = BaseFont.createFont("fonts/liberation/LiberationSerif-Regular.ttf", BaseFont.WINANSI,
                BaseFont.EMBEDDED);
        Font font = new Font(baseFont, 12, Font.NORMAL, new CMYKColor(0f, 0f, 0f, 1f));
        Table table = createTable(font,
                cell -> cell.setBorderColor(new CMYKColor(1f, 0f, 0f, 0f)));
        Cell lastCell = new Cell(new Phrase("Last row", font));
        lastCell.setBorderColor(Color.RED);
        table.addCell(lastCell);

        assertThatThrownBy(() -> document.add(table)).hasMessageContaining("RGB");
    }

    private static byte[] createPdf(StyleFactory styleFactory) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        document.add(createTable(new Font(), styleFactory.create(writer)));
        document.close();
        return out.toByteArray();
    }

    private static Table createTable(Font font, CellStyle style) throws Exception {
        Table table = new Table(1);
        for (int i = 0; i < ROWS; i++) {
            Cell cell = new Cell(new Phrase("Row " + i, font));
            style.apply(cell);
            table.addCell(cell);
        }
        return table;
    }

    private static void assertEveryPageUses(byte[] pdf, PdfName resourceType, String operators) throws Exception {
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isGreaterThan(1);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                PdfDictionary resources = reader.getPageN(page).getAsDict(PdfName.RESOURCES);
                assertThat(resources.getAsDict(resourceType)).as("%s of page %d", resourceType, page).isNotNull();
                assertThat(new String(reader.getPageContent(page), StandardCharsets.ISO_8859_1))
                        .as("content of page %d", page).contains(operators);
            }
        }
    }

    private interface StyleFactory {

        CellStyle create(PdfWriter writer) throws Exception;
    }

    private interface CellStyle {

        void apply(Cell cell);
    }
}
