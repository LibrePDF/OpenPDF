package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Image;
import org.openpdf.text.List;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;

/**
 * {@link ColumnText#showTextAligned} writes a line with an image that is higher than the line, for example the image
 * symbol of a list.
 */
class ColumnTextShowTextAlignedImageTest {

    /**
     * The baseline of the first line on a page with a margin of 36 points, a line of 12 point text is 18 points high.
     */
    private static final float FIRST_BASELINE = PageSize.A4.getHeight() - 36 - 18;

    @Test
    void imageListSymbolIsDrawnOnTheBaselineOfItsItem() throws Exception {
        List list = new List();
        list.setListSymbol(new Chunk(image(), 0, 0, true));
        list.setAutoindent(true);
        list.add("item one");
        list.add("item two");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(list);
        document.close();

        assertThat(drawnImages(out.toByteArray())).containsExactly(
                new float[]{6, 0, 0, 6, 36, FIRST_BASELINE},
                new float[]{6, 0, 0, 6, 36, FIRST_BASELINE - 18});
    }

    @Test
    void imageListSymbolIsDrawnInATableCell() throws Exception {
        List list = new List();
        list.setListSymbol(new Chunk(image(), 0, 0, true));
        list.add("item one");
        list.add("item two");
        PdfPCell cell = new PdfPCell();
        cell.addElement(list);
        PdfPTable table = new PdfPTable(1);
        table.addCell(cell);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(table);
        document.close();

        assertThat(drawnImages(out.toByteArray())).hasSize(2);
    }

    @Test
    void imageIsDrawnOnTheReferencePosition() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_LEFT, new Phrase(new Chunk(image(), 0, 0)),
                100, 500, 0);
        document.close();

        assertThat(drawnImages(out.toByteArray())).containsExactly(new float[]{6, 0, 0, 6, 100, 500});
    }

    @Test
    void imageIsDrawnWhenTheLineIsRotated() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_LEFT, new Phrase(new Chunk(image(), 0, 0)),
                100, 500, 90);
        document.close();

        // the position is moved to the reference position by the rotation, before the image is drawn
        assertThat(drawnImages(out.toByteArray())).containsExactly(new float[]{6, 0, 0, 6, 0, 0});
    }

    @Test
    void textIsStillWrittenOnTheReferencePosition() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_LEFT, new Phrase("first line\nsecond line"),
                100, 500, 0);
        document.close();

        PdfReader reader = new PdfReader(out.toByteArray());
        String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
        reader.close();
        assertThat(content).contains("1 0 0 1 100 500 Tm").contains("(first line)Tj").doesNotContain("second line");
    }

    private static Image image() throws IOException {
        Image image = Image.getInstance(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), null, false);
        image.scaleAbsolute(6, 6);
        return image;
    }

    /**
     * Returns the matrix of every image drawn on the first page, the last matrix set before the image is drawn.
     */
    private static java.util.List<float[]> drawnImages(byte[] pdf) throws IOException {
        PdfReader reader = new PdfReader(pdf);
        PdfContentParser parser = new PdfContentParser(new PRTokeniser(reader.getPageContent(1)));
        java.util.List<PdfObject> operands = new ArrayList<>();
        java.util.List<float[]> images = new ArrayList<>();
        float[] matrix = new float[6];
        while (!parser.parse(operands).isEmpty()) {
            String operator = operands.getLast().toString();
            if ("cm".equals(operator)) {
                for (int i = 0; i < 6; i++) {
                    matrix[i] = ((PdfNumber) operands.get(i)).floatValue();
                }
            } else if ("Do".equals(operator)) {
                images.add(matrix.clone());
            }
        }
        reader.close();
        return images;
    }
}
