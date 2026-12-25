package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;

/**
 * Every line of a justified paragraph but the last one ends at the right margin, whatever the character spacing and the
 * horizontal scaling of the chunks on it.
 */
class JustifiedChunkSpacingTest {

    private static final float MARGIN = 50;
    private static final float RIGHT = PageSize.A4.getWidth() - MARGIN;
    private static final String WORDS = "some words of a paragraph that is long enough to need a few lines ";

    @Test
    void plainChunksEndAtTheMargin() throws IOException {
        assertJustified(chunk(WORDS), chunk(WORDS), chunk(WORDS));
    }

    @Test
    void chunkWithCharacterSpacingAfterAnotherChunkEndsAtTheMargin() throws IOException {
        // The spacing of the last character of a line is a part of the line.
        assertLineEnds(RIGHT - 1.5f, chunk("A start "), chunk(WORDS + WORDS + WORDS).setCharacterSpacing(1.5f));
    }

    @Test
    void chunksWithDifferentCharacterSpacingEndAtTheMargin() throws IOException {
        assertJustified(chunk("One ").setCharacterSpacing(1), chunk("two ").setCharacterSpacing(2), chunk("three "),
                chunk("four ").setCharacterSpacing(3), chunk(WORDS + WORDS));
    }

    @Test
    void chunkWithHorizontalScalingAfterAnotherChunkEndsAtTheMargin() throws IOException {
        assertJustified(chunk("A start "), chunk("scaled words ").setHorizontalScaling(0.5f), chunk(WORDS + WORDS));
        assertJustified(chunk("A start "), chunk("scaled words ").setHorizontalScaling(2), chunk(WORDS + WORDS));
    }

    @Test
    void characterSpacingIsNotScaledWithTheText() throws IOException {
        for (float scaling : new float[]{0.5f, 2}) {
            assertJustified(chunk("A start "), chunk("scaled words ").setHorizontalScaling(scaling).setCharacterSpacing(3),
                    chunk(WORDS + WORDS));
        }
    }

    @Test
    void trimmedSpaceTakesItsCharacterSpacingAlong() throws IOException {
        String longWord = "x".repeat(70);
        assertLineEnds(RIGHT - 5, chunk("A start "), chunk("spaced ").setCharacterSpacing(5), chunk(longWord));
    }

    @Test
    void columnDoesNotTakeTheCharacterSpacingOfTheContentAroundIt() throws IOException {
        Paragraph justified = new Paragraph(chunk("Hello world"));
        justified.setAlignment(Element.ALIGN_JUSTIFIED);
        Paragraph unspaced = new Paragraph(chunk("Hello world").setCharacterSpacing(0));
        float width = new Chunk("Hello world", new Font(Font.HELVETICA, 12)).getWidthPoint();
        for (Paragraph paragraph : List.of(justified, unspaced)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document document = new Document(PageSize.A4);
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            writer.getDirectContent().setCharacterSpacing(2);
            ColumnText column = new ColumnText(writer.getDirectContent());
            column.setSimpleColumn(MARGIN, MARGIN, RIGHT, 700);
            column.addElement(paragraph);
            column.go();
            document.close();

            assertThat(lineEnds(out.toByteArray())).singleElement()
                    .satisfies(end -> assertThat(end).isCloseTo(MARGIN + width, within(0.1f)));
        }
    }

    private static Chunk chunk(String text) {
        return new Chunk(text, new Font(Font.HELVETICA, 12));
    }

    private static void assertJustified(Chunk... chunks) throws IOException {
        assertLineEnds(RIGHT, chunks);
    }

    private static void assertLineEnds(float expected, Chunk... chunks) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, MARGIN, MARGIN, MARGIN, MARGIN);
        PdfWriter.getInstance(document, out);
        document.open();
        Paragraph paragraph = new Paragraph();
        paragraph.setAlignment(Element.ALIGN_JUSTIFIED);
        for (Chunk chunk : chunks) {
            paragraph.add(chunk);
        }
        document.add(paragraph);
        document.close();

        List<Float> ends = lineEnds(out.toByteArray());
        assertThat(ends).hasSizeGreaterThan(1);
        assertThat(ends.subList(0, ends.size() - 1))
                // The content has two decimals, so a line of a hundred characters can be off by half a point.
                .allSatisfy(end -> assertThat(end).isCloseTo(expected, within(0.5f)));
    }

    /**
     * Where the last visible character of every line of the first page ends, from the top to the bottom.
     */
    private static List<Float> lineEnds(byte[] pdf) throws IOException {
        BaseFont font = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        Map<Float, Float> ends = new TreeMap<>((a, b) -> Float.compare(b, a));
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfContentParser parser = new PdfContentParser(new PRTokeniser(reader.getPageContent(1)));
            float size = 0;
            float charSpacing = 0;
            float wordSpacing = 0;
            float scale = 1;
            float lineX = 0;
            float y = 0;
            float x = 0;
            for (List<PdfObject> op = parser.parse(null); !op.isEmpty(); op = parser.parse(op)) {
                switch (op.get(op.size() - 1).toString()) {
                    case "BT" -> {
                        scale = 1;
                        lineX = 0;
                        y = 0;
                        x = 0;
                    }
                    case "Tf" -> size = number(op, 1);
                    case "Tc" -> charSpacing = number(op, 0);
                    case "Tw" -> wordSpacing = number(op, 0);
                    case "Td" -> {
                        lineX += number(op, 0) * scale;
                        y += number(op, 1);
                        x = lineX;
                    }
                    case "Tm" -> {
                        scale = number(op, 0);
                        lineX = number(op, 4);
                        y = number(op, 5);
                        x = lineX;
                    }
                    case "Tj", "TJ" -> {
                        List<PdfObject> parts = op.get(0) instanceof PdfArray array
                                ? array.getElements() : List.of(op.get(0));
                        for (PdfObject part : parts) {
                            if (part instanceof PdfNumber adjustment) {
                                x -= adjustment.floatValue() / 1000 * size * scale;
                                continue;
                            }
                            for (char c : part.toString().toCharArray()) {
                                x += font.getWidthPoint(c, size) * scale;
                                if (c != ' ') {
                                    ends.merge(y, x, Math::max);
                                }
                                x += (charSpacing + (c == ' ' ? wordSpacing : 0)) * scale;
                            }
                        }
                    }
                    default -> {
                        // Does not move the text.
                    }
                }
            }
        }
        return new ArrayList<>(ends.values());
    }

    private static float number(List<PdfObject> operands, int index) {
        return ((PdfNumber) operands.get(index)).floatValue();
    }
}
