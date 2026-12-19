package org.openpdf.text.pdf.table;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Cell;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.Table;
import org.openpdf.text.alignment.HorizontalAlignment;
import org.openpdf.text.alignment.VerticalAlignment;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentParser;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfString;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.PRTokeniser;

/**
 * An image in a cell of a Table is drawn inside the cell, whatever its vertical alignment is.
 */
class TableImageCellTest {

    /**
     * Top of the text area of a page, the page has a margin of 36 points.
     */
    private static final float PAGE_TOP = PageSize.A4.getHeight() - 36;
    /**
     * Height of the first row of the table, a row with a line of 12 point text.
     */
    private static final float TEXT_ROW_HEIGHT = 18;
    /**
     * Width of a column of the table, the table fills the width of the page.
     */
    private static final float COLUMN_WIDTH = (PageSize.A4.getWidth() - 72) / 2;
    private static final Font FONT = font();

    @Test
    void imageIsDrawnInsideTheCell() throws Exception {
        PageGeometry page = PageGeometry.of(documentWithImageCells(150, 150, VerticalAlignment.CENTER));

        // the image cells form the second row of the table, each as high as its image
        Assertions.assertThat(page.imageBottom(centeredImageX(36, 150))).isCloseTo(PAGE_TOP - TEXT_ROW_HEIGHT - 150,
                Assertions.within(0.01f));
        Assertions.assertThat(page.imageTop(centeredImageX(36, 150))).isCloseTo(PAGE_TOP - TEXT_ROW_HEIGHT,
                Assertions.within(0.01f));
        Assertions.assertThat(page.imageBottom(centeredImageX(36 + COLUMN_WIDTH, 150))).isCloseTo(
                PAGE_TOP - TEXT_ROW_HEIGHT - 150, Assertions.within(0.01f));
        Assertions.assertThat(page.imageTop(centeredImageX(36 + COLUMN_WIDTH, 150))).isCloseTo(
                PAGE_TOP - TEXT_ROW_HEIGHT, Assertions.within(0.01f));
    }

    @ParameterizedTest
    @CsvSource({
            "TOP, 638, 788",
            "CENTER, 613, 763",
            "BOTTOM, 588, 738",
    })
    void imageKeepsItsVerticalAlignmentInsideTheCell(VerticalAlignment alignment, float expectedBottom,
            float expectedTop) throws Exception {
        // the image in the right cell is 50 points taller, so the row is higher than the image in the left cell
        PageGeometry page = PageGeometry.of(documentWithImageCells(150, 200, alignment));

        Assertions.assertThat(page.imageBottom(centeredImageX(36, 150))).isCloseTo(expectedBottom,
                Assertions.within(0.01f));
        Assertions.assertThat(page.imageTop(centeredImageX(36, 150))).isCloseTo(expectedTop,
                Assertions.within(0.01f));
    }

    @Test
    void textIsNotMoved() throws Exception {
        PageGeometry page = PageGeometry.of(documentWithImageCells(150, 150, VerticalAlignment.CENTER));

        // the text of the first row has its baseline at the bottom of its line, moved up by the room for the descender
        Assertions.assertThat(page.baselineOf("Picture left:")).isCloseTo(PAGE_TOP + 5 - TEXT_ROW_HEIGHT,
                Assertions.within(0.01f));
        // the paragraph after the table starts below the table
        Assertions.assertThat(page.baselineOf("After the table")).isCloseTo(AFTER_TABLE_BASELINE,
                Assertions.within(0.01f));
    }

    /**
     * Baseline of the first line of the paragraph after the table, as it is drawn by the current code.
     */
    private static final float AFTER_TABLE_BASELINE = PAGE_TOP - TEXT_ROW_HEIGHT - 150 - 18;

    private static Font font() {
        try {
            return new Font(BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, false), 12);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static float centeredImageX(float columnLeft, float width) {
        return columnLeft + (COLUMN_WIDTH - width) / 2;
    }

    /**
     * A table with a row of two text cells and a row of two image cells, followed by a paragraph.
     *
     * @param leftImageHeight   the height of the square image in the left cell
     * @param rightImageHeight  the height of the square image in the right cell
     * @param verticalAlignment the vertical alignment of the image in the left cell
     */
    private static byte[] documentWithImageCells(float leftImageHeight, float rightImageHeight,
            VerticalAlignment verticalAlignment) throws Exception {
        Image leftImage = Image.getInstance(png((int) leftImageHeight));
        Image rightImage = Image.getInstance(png((int) rightImageHeight));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter.getInstance(document, out);
        document.open();
        Table table = new Table(2);
        table.setWidth(100);
        table.getDefaultCell().setBorder(0);
        Cell leftText = new Cell(new Paragraph("Picture left:", FONT));
        Cell rightText = new Cell(new Paragraph("Picture right:", FONT));
        Cell leftCell = new Cell(leftImage);
        Cell rightCell = new Cell(rightImage);
        for (Cell cell : new Cell[]{leftCell, rightCell}) {
            cell.setHorizontalAlignment(HorizontalAlignment.CENTER);
            cell.setVerticalAlignment(VerticalAlignment.CENTER);
            cell.setBorder(Rectangle.TOP);
        }
        leftCell.setVerticalAlignment(verticalAlignment);
        table.addCell(leftText);
        table.addCell(rightText);
        table.addCell(leftCell);
        table.addCell(rightCell);
        document.add(table);
        document.add(new Paragraph("After the table", FONT));
        document.close();
        return out.toByteArray();
    }

    private static byte[] png(int size) throws IOException {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /**
     * Where the images and the text of the first page are drawn.
     */
    private static final class PageGeometry {

        private final List<float[]> images = new ArrayList<>();
        private final List<String> texts = new ArrayList<>();
        private final List<Float> baselines = new ArrayList<>();

        static PageGeometry of(byte[] document) throws IOException {
            PdfReader reader = new PdfReader(document);
            PdfDictionary xObjects = reader.getPageN(1).getAsDict(PdfName.RESOURCES).getAsDict(PdfName.XOBJECT);
            PageGeometry page = new PageGeometry();
            PdfContentParser parser = new PdfContentParser(new PRTokeniser(reader.getPageContent(1)));
            List<PdfObject> operands = new ArrayList<>();
            float[] cm = {1, 0, 0, 1, 0, 0};
            float lineMatrixX = 0;
            float lineMatrixY = 0;
            while (parser.parse(operands).size() > 0) {
                String operator = operands.getLast().toString();
                switch (operator) {
                    case "cm" -> {
                        for (int i = 0; i < 6; i++) {
                            cm[i] = ((PdfNumber) operands.get(i)).floatValue();
                        }
                    }
                    case "Do" -> {
                        PdfDictionary xObject = (PdfDictionary) PdfReader.getPdfObject(
                                xObjects.get((PdfName) operands.get(0)));
                        if (PdfName.IMAGE.equals(xObject.get(PdfName.SUBTYPE))) {
                            page.images.add(cm.clone());
                        }
                    }
                    case "BT" -> {
                        lineMatrixX = 0;
                        lineMatrixY = 0;
                    }
                    case "Td", "TD" -> {
                        lineMatrixX += ((PdfNumber) operands.get(0)).floatValue();
                        lineMatrixY += ((PdfNumber) operands.get(1)).floatValue();
                    }
                    case "Tm" -> {
                        lineMatrixX = ((PdfNumber) operands.get(4)).floatValue();
                        lineMatrixY = ((PdfNumber) operands.get(5)).floatValue();
                    }
                    case "Tj", "TJ" -> {
                        page.texts.add(text(operands));
                        page.baselines.add(lineMatrixY);
                    }
                    default -> {
                        // the other operators do not place anything this test looks at
                    }
                }
            }
            reader.close();
            return page;
        }

        private static String text(List<PdfObject> operands) {
            StringBuilder text = new StringBuilder();
            for (PdfObject operand : operands) {
                if (operand instanceof PdfString string) {
                    text.append(string.toUnicodeString());
                }
            }
            return text.toString();
        }

        float imageBottom(float x) {
            float[] image = imageAt(x);
            return image[5];
        }

        float imageTop(float x) {
            float[] image = imageAt(x);
            return image[5] + image[3];
        }

        private float[] imageAt(float x) {
            List<float[]> candidates = images.stream().filter(image -> Math.abs(image[4] - x) < 1).toList();
            Assertions.assertThat(candidates).hasSize(1);
            return candidates.get(0);
        }

        float baselineOf(String text) {
            int index = texts.indexOf(text);
            Assertions.assertThat(index).isNotNegative();
            return baselines.get(index);
        }
    }
}
