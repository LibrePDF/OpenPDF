package org.openpdf.pdf;

import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfReader;

import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Tests the position and the thickness of the line of <code>text-decoration: underline</code> and
 * <code>line-through</code>. A font gives them in its own units, of which most TrueType fonts have 2048 in the
 * font size and not 1000.
 */
class TextDecorationTest {

    /** The units of Arimo in the font size, from its table 'head'. */
    private static final float ARIMO_UNITS_PER_EM = 2048f;
    /** The top of the underline of Arimo below the baseline and its thickness, from its table 'post'. */
    private static final float ARIMO_UNDERLINE_POSITION = 217f;
    private static final float ARIMO_UNDERLINE_THICKNESS = 150f;
    /** The top of the strikeout of Arimo above the baseline and its thickness, from its table 'OS/2'. */
    private static final float ARIMO_STRIKEOUT_POSITION = 530f;
    private static final float ARIMO_STRIKEOUT_SIZE = 102f;

    private static final float FONT_SIZE = 20f;
    /** The layout rounds a position and a thickness to a twentieth of a point. */
    private static final float TOLERANCE = 0.06f;

    private static final Pattern TEXT_POSITION = Pattern.compile("(-?[0-9.]+) (-?[0-9.]+) Tm");
    private static final Pattern POINT = Pattern.compile("(-?[0-9.]+) (-?[0-9.]+) [ml]");

    @Test
    void underlineOfATrueTypeFont() throws Exception {
        Line line = decorationOf("<p style=\"font-family: Arimo; text-decoration: underline\">underlined</p>");

        assertThat(line.baseline() - line.top())
                .isCloseTo(ARIMO_UNDERLINE_POSITION / ARIMO_UNITS_PER_EM * FONT_SIZE, within(TOLERANCE));
        assertThat(line.thickness())
                .isCloseTo(ARIMO_UNDERLINE_THICKNESS / ARIMO_UNITS_PER_EM * FONT_SIZE, within(TOLERANCE));
    }

    @Test
    void lineThroughOfATrueTypeFont() throws Exception {
        Line line = decorationOf("<p style=\"font-family: Arimo; text-decoration: line-through\">struck</p>");

        assertThat(line.top() - line.baseline())
                .isCloseTo(ARIMO_STRIKEOUT_POSITION / ARIMO_UNITS_PER_EM * FONT_SIZE, within(TOLERANCE));
        assertThat(line.thickness())
                .isCloseTo(ARIMO_STRIKEOUT_SIZE / ARIMO_UNITS_PER_EM * FONT_SIZE, within(TOLERANCE));
    }

    @Test
    void lineThroughOfATrueTypeFontCrossesTheLowerCaseLetters() throws Exception {
        Line line = decorationOf("<p style=\"font-family: Arimo; text-decoration: line-through\">struck</p>");

        // the lower case letters of Arimo are 1082 units high
        float xHeight = 1082f / ARIMO_UNITS_PER_EM * FONT_SIZE;
        assertThat(line.top() - line.baseline()).isBetween(0f, xHeight);
    }

    @Test
    void underlineOfABuiltInFont() throws Exception {
        Line line = decorationOf("<p style=\"font-family: sans-serif; text-decoration: underline\">underlined</p>");

        // a built-in font has an underline of 50 thousandths of the font size, that far below the baseline
        assertThat(line.baseline() - line.top()).isCloseTo(0.05f * FONT_SIZE, within(TOLERANCE));
        assertThat(line.thickness()).isCloseTo(0.05f * FONT_SIZE, within(TOLERANCE));
    }

    /**
     * Returns the only line that is drawn on the page as a filled rectangle, and the baseline of the text.
     */
    private static Line decorationOf(String body) throws Exception {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        ITextRenderer renderer = new ITextRenderer();
        URL url = TextDecorationTest.class.getResource("fonts/arimo/Arimo-Regular.ttf");
        renderer.getFontResolver().addFont(Path.of(url.toURI()).toString(), BaseFont.IDENTITY_H, true);
        renderer.setDocumentFromString("<html><body style=\"font-size: " + FONT_SIZE + "pt\">" + body
                + "</body></html>");
        renderer.layout();
        renderer.createPDF(pdf);

        String content;
        try (PdfReader reader = new PdfReader(pdf.toByteArray())) {
            content = new String(reader.getPageContent(1), ISO_8859_1);
        }

        Matcher baseline = TEXT_POSITION.matcher(content);
        assertThat(baseline.find()).as("text in %s", content).isTrue();

        List<float[]> filled = filledPaths(content);
        assertThat(filled).as("filled paths in %s", content).hasSize(1);
        return new Line(Float.parseFloat(baseline.group(2)), filled.getFirst()[1], filled.getFirst()[0]);
    }

    /**
     * Returns the lowest and the highest y position of every path that is filled.
     */
    private static List<float[]> filledPaths(String content) {
        List<float[]> result = new ArrayList<>();
        float bottom = Float.MAX_VALUE;
        float top = -Float.MAX_VALUE;
        for (String operation : content.split("\\R")) {
            Matcher point = POINT.matcher(operation);
            if (point.matches()) {
                float y = Float.parseFloat(point.group(2));
                bottom = Math.min(bottom, y);
                top = Math.max(top, y);
            } else if (operation.equals("f")) {
                result.add(new float[]{bottom, top});
            }
            if (operation.equals("f") || operation.equals("n") || operation.equals("S")) {
                bottom = Float.MAX_VALUE;
                top = -Float.MAX_VALUE;
            }
        }
        return result;
    }

    /**
     * A line of a text decoration, with y positions that grow upwards as on a PDF page.
     */
    private record Line(float baseline, float top, float bottom) {
        float thickness() {
            return top - bottom;
        }
    }
}
