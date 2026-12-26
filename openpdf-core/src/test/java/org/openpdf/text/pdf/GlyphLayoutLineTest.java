package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.font.GlyphVector;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.GlyphLayoutFontManager.FontLoadException;
import org.openpdf.text.pdf.GlyphLayoutFontManager.FontOptions;
import org.openpdf.text.pdf.draw.LineSeparator;

/**
 * Lines with text of a {@link GlyphLayoutManager} are aligned, decorated and justified with the text as it is laid out,
 * not with the widths of its characters.
 */
class GlyphLayoutLineTest {

    private static final float SIZE = 12;
    private static final float LEFT = 50;
    private static final float RIGHT = PageSize.A4.getWidth() - LEFT;
    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";
    /**
     * Kerning makes it more than 10 points narrower.
     */
    private static final String KERNED = "AVAVAVAVAV To Ty We";
    private static final String KERNED_LINES = (KERNED + " ").repeat(8).trim();
    /**
     * The widths of the glyphs and the numbers in the content are rounded.
     */
    private static final Offset<Float> ROUNDING = within(0.3f);

    private GlyphLayoutManager layoutManager;
    private Font font;

    @BeforeEach
    void loadFont() throws FontLoadException {
        loadFont(new FontOptions().setKerningOn().setLigaturesOn());
    }

    @Test
    void rightAlignedLinesEndAtTheMargin() throws IOException {
        List<Line> lines = write(document -> document.add(paragraph(KERNED_LINES, Element.ALIGN_RIGHT)));

        assertThat(lines).hasSizeGreaterThan(1)
                .allSatisfy(line -> assertThat(line.end).isCloseTo(RIGHT, ROUNDING));
    }

    @Test
    void centeredLinesHaveTheSameSpaceOnBothSides() throws IOException {
        List<Line> lines = write(document -> document.add(paragraph(KERNED_LINES, Element.ALIGN_CENTER)));

        assertThat(lines).hasSizeGreaterThan(1)
                .allSatisfy(line -> assertThat(line.start - LEFT).isCloseTo(RIGHT - line.end, ROUNDING));
    }

    @Test
    void rightAlignedCellEndsAtItsPadding() throws IOException {
        List<Line> lines = write(document -> {
            PdfPCell cell = new PdfPCell(new Phrase(KERNED, font));
            cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            cell.setPadding(5);
            PdfPTable table = new PdfPTable(1);
            table.setWidthPercentage(100);
            table.addCell(cell);
            document.add(table);
        });

        assertThat(lines).singleElement()
                .satisfies(line -> assertThat(line.end).isCloseTo(RIGHT - 5, ROUNDING));
    }

    @Test
    void rightAlignedKhmerCellEndsAtItsPadding() throws IOException, FontLoadException {
        // The glyphs of a Khmer syllable are narrower than its characters, also without a layout manager.
        loadFont("/fonts/NotoSansKhmer/NotoSansKhmer-Regular.ttf", new FontOptions());
        List<Rectangle> areas = new ArrayList<>();
        String text = "\u1781\u17D2\u1789\u17BB\u17C6\u179F\u17D2\u179A\u179B\u17B6\u1789\u17CB";
        write((document, writer) -> {
            writer.setPageEvent(new AreaCollector(areas));
            Chunk tagged = new Chunk(text, font);
            tagged.setGenericTag("tag");
            PdfPCell cell = new PdfPCell(new Phrase(tagged));
            cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            cell.setPadding(5);
            PdfPTable table = new PdfPTable(1);
            table.setWidthPercentage(100);
            table.addCell(cell);
            document.add(table);
        });

        assertThat(areas).singleElement().satisfies(area -> {
            assertThat(area.getRight()).isCloseTo(RIGHT - 5, ROUNDING);
            assertThat(area.getWidth()).isCloseTo(layoutWidth(text), ROUNDING);
        });
    }

    @Test
    void showTextAlignedEndsAtThePosition() throws IOException {
        List<Line> lines = write((document, writer) -> {
            PdfContentByte canvas = writer.getDirectContent();
            canvas.beginText();
            canvas.setFontAndSize(font.getBaseFont(), SIZE);
            canvas.showTextAligned(Element.ALIGN_RIGHT, KERNED, 400, 300, 0);
            canvas.endText();
        });

        assertThat(lines).singleElement()
                .satisfies(line -> assertThat(line.end).isCloseTo(400, ROUNDING));
    }

    @Test
    void areaOfAChunkIsWhereItsTextIs() throws IOException {
        List<Rectangle> areas = new ArrayList<>();
        List<Line> lines = write((document, writer) -> {
            writer.setPageEvent(new AreaCollector(areas));
            Paragraph paragraph = paragraph(KERNED, Element.ALIGN_LEFT);
            Chunk tagged = new Chunk(KERNED, font);
            tagged.setGenericTag("tag");
            paragraph.add(tagged);
            document.add(paragraph);
        });

        float width = layoutWidth(KERNED);
        assertThat(lines).singleElement()
                .satisfies(line -> assertThat(line.end).isCloseTo(LEFT + 2 * width, ROUNDING));
        assertThat(areas).singleElement().satisfies(area -> {
            assertThat(area.getLeft()).isCloseTo(LEFT + width, ROUNDING);
            assertThat(area.getRight()).isCloseTo(LEFT + 2 * width, ROUNDING);
        });
    }

    @Test
    void textAfterATabStartsAtTheTab() throws IOException {
        List<Line> lines = write(document -> {
            Paragraph paragraph = paragraph(KERNED, Element.ALIGN_LEFT);
            paragraph.add(new Chunk(new LineSeparator(0, 0, null, Element.ALIGN_CENTER, 0), 300));
            paragraph.add(new Chunk(KERNED, font));
            document.add(paragraph);
        });

        assertThat(lines).singleElement()
                .satisfies(line -> assertThat(line.end).isCloseTo(LEFT + 300 + layoutWidth(KERNED), ROUNDING));
    }

    @Test
    void justifiedLinesEndAtTheMargin() throws IOException {
        for (float ratio : new float[]{PdfWriter.SPACE_CHAR_RATIO_DEFAULT, PdfWriter.NO_SPACE_CHAR_RATIO}) {
            List<Line> lines = write((document, writer) -> {
                writer.setSpaceCharRatio(ratio);
                document.add(paragraph(KERNED_LINES, Element.ALIGN_JUSTIFIED));
            });

            assertThat(lines).hasSizeGreaterThan(1);
            assertThat(lines.subList(0, lines.size() - 1)).allSatisfy(line -> {
                assertThat(line.start).isCloseTo(LEFT, ROUNDING);
                // The content has two decimals, so a line of a hundred characters can be off by half a point.
                assertThat(line.end).isCloseTo(RIGHT, within(0.5f));
            });
        }
    }

    @Test
    void justifiedTextIsLaidOut() throws IOException {
        List<Line> lines = write(document -> document.add(paragraph("office fi", Element.ALIGN_JUSTIFIED_ALL)));

        assertThat(lines).singleElement().satisfies(line -> {
            assertThat(line.glyphs).isEqualTo(glyphs("office fi"));
            assertThat(line.end).isCloseTo(RIGHT, within(0.5f));
        });
    }

    @Test
    void justifiedTextKeepsTheRunDirectionOfTheFont() throws IOException, FontLoadException {
        List<Integer> leftToRight = glyphs("abc def");
        loadFont(new FontOptions().setRunDirectionRtl());
        List<Line> lines = write(document -> document.add(paragraph("abc def", Element.ALIGN_JUSTIFIED_ALL)));

        assertThat(lines).singleElement().satisfies(line -> {
            assertThat(line.glyphs).isEqualTo(glyphs("abc def")).isNotEqualTo(leftToRight);
            assertThat(line.end).isCloseTo(RIGHT, within(0.5f));
        });
    }

    @Test
    void zeroWidthNonJoinerDoesNotRemoveTheTextAroundIt() throws IOException {
        String text = "AVA\u200CWe";
        List<Line> lines = write(document -> document.add(paragraph(text, Element.ALIGN_LEFT)));

        assertThat(lines).singleElement().satisfies(line -> {
            assertThat(line.glyphs).hasSize(5).isEqualTo(glyphs(text));
            assertThat(line.end).isCloseTo(LEFT + layoutWidth(text), ROUNDING);
        });
    }

    private void loadFont(FontOptions options) throws FontLoadException {
        loadFont(FONT, options);
    }

    private void loadFont(String path, FontOptions options) throws FontLoadException {
        layoutManager = new GlyphLayoutManager();
        font = layoutManager.loadFont(path, getClass().getResourceAsStream(path), SIZE, options);
    }

    private Paragraph paragraph(String text, int alignment) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setAlignment(alignment);
        return paragraph;
    }

    private float layoutWidth(String text) {
        GlyphVector layout = layoutManager.computeGlyphVector(font.getBaseFont(), SIZE, text);
        return (float) layout.getGlyphPosition(layout.getNumGlyphs()).getX();
    }

    /**
     * The glyphs of the text from left to right.
     */
    private List<Integer> glyphs(String text) {
        GlyphVector layout = layoutManager.computeGlyphVector(font.getBaseFont(), SIZE, text);
        List<Integer> glyphs = new ArrayList<>();
        for (int i = 0; i < layout.getNumGlyphs(); i++) {
            if (layout.getGlyphCode(i) < 0xFFFE) {
                glyphs.add(layout.getGlyphCode(i));
            }
        }
        return glyphs;
    }

    private List<Line> write(DocumentContent content) throws IOException {
        return write((document, writer) -> content.addTo(document));
    }

    private List<Line> write(WriterContent content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4, LEFT, LEFT, LEFT, LEFT)
                .setGlyphLayoutManager(layoutManager)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            content.addTo(document, writer);
        }
        return lines(out.toByteArray());
    }

    /**
     * Follows the text operators of the first page as a viewer does.
     *
     * @return the lines from the top to the bottom
     */
    private List<Line> lines(byte[] pdf) throws IOException {
        TrueTypeFontUnicode widths = (TrueTypeFontUnicode) font.getBaseFont();
        Map<Float, Line> lines = new TreeMap<>(Comparator.reverseOrder());
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfContentParser parser = new PdfContentParser(new PRTokeniser(reader.getPageContent(1)));
            float charSpacing = 0;
            float lineX = 0;
            float x = 0;
            float y = 0;
            for (List<PdfObject> op = parser.parse(null); !op.isEmpty(); op = parser.parse(op)) {
                switch (op.get(op.size() - 1).toString()) {
                    case "BT" -> {
                        lineX = 0;
                        x = 0;
                        y = 0;
                    }
                    case "Tc" -> charSpacing = number(op, 0);
                    case "Td" -> {
                        lineX += number(op, 0);
                        x = lineX;
                        y += number(op, 1);
                    }
                    case "Tm" -> {
                        lineX = number(op, 4);
                        x = lineX;
                        y = number(op, 5);
                    }
                    case "Tj", "TJ" -> {
                        Collection<PdfObject> parts = op.get(0) instanceof PdfArray array
                                ? array.getElements() : List.of(op.get(0));
                        for (PdfObject part : parts) {
                            if (part instanceof PdfNumber adjustment) {
                                x -= adjustment.floatValue() / 1000 * SIZE;
                                continue;
                            }
                            byte[] codes = part.getBytes();
                            for (int i = 0; i < codes.length; i += 2) {
                                int glyph = (codes[i] & 0xFF) << 8 | codes[i + 1] & 0xFF;
                                float start = x;
                                x += widths.getGlyphWidth(glyph) / 1000f * SIZE;
                                Line line = lines.computeIfAbsent(y, _ -> new Line(start));
                                line.glyphs.add(glyph);
                                line.end = x;
                                x += charSpacing;
                            }
                        }
                    }
                    default -> {
                        // Does not move the text.
                    }
                }
            }
        }
        return new ArrayList<>(lines.values());
    }

    private static float number(List<PdfObject> operands, int index) {
        return ((PdfNumber) operands.get(index)).floatValue();
    }

    private interface DocumentContent {

        void addTo(Document document);
    }

    private interface WriterContent {

        void addTo(Document document, PdfWriter writer);
    }

    private static final class AreaCollector extends PdfPageEventHelper {

        private final List<Rectangle> areas;

        private AreaCollector(List<Rectangle> areas) {
            this.areas = areas;
        }

        @Override
        public void onGenericTag(PdfWriter writer, Document document, Rectangle rect, String text) {
            areas.add(rect);
        }
    }

    private static final class Line {

        private final List<Integer> glyphs = new ArrayList<>();
        private final float start;
        private float end;

        private Line(float start) {
            this.start = start;
        }
    }
}
