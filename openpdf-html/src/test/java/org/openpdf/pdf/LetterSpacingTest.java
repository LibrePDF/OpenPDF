package org.openpdf.pdf;

import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Tests the CSS property letter-spacing, see issue 1417.
 */
class LetterSpacingTest {

    private static final Pattern CHARACTER_SPACING = Pattern.compile("(-?[0-9.]+) Tc");
    private static final Pattern TEXT_POSITION = Pattern.compile("(-?[0-9.]+) (-?[0-9.]+) Tm");

    @Test
    void letterSpacingIsWrittenAsCharacterSpacing() throws IOException {
        String content = contentOf("<p style=\"letter-spacing: 3pt\">spaced</p>");

        assertThat(characterSpacings(content)).containsExactly(3f, 0f);
        assertThat(content).contains("(spaced)Tj");
    }

    @Test
    void letterSpacingInEmIsRelativeToTheFontSize() throws IOException {
        String content = contentOf("<p style=\"font-size: 12pt; letter-spacing: 0.5em\">spaced</p>");

        assertThat(characterSpacings(content)).containsExactly(6f, 0f);
    }

    @Test
    void negativeLetterSpacingIsWrittenAsCharacterSpacing() throws IOException {
        String content = contentOf("<p style=\"letter-spacing: -1.5pt\">tight</p>");

        assertThat(characterSpacings(content)).containsExactly(-1.5f, 0f);
    }

    @Test
    void letterSpacingIsInherited() throws IOException {
        String content = contentOf("<div style=\"letter-spacing: 3pt\"><p>one</p><p>two</p></div>");

        assertThat(characterSpacings(content)).containsExactly(3f, 0f, 3f, 0f);
    }

    @Test
    void noCharacterSpacingWithoutLetterSpacing() throws IOException {
        String content = contentOf("<p>plain</p>"
                + "<p style=\"letter-spacing: normal\">normal</p>"
                + "<p style=\"letter-spacing: 0\">zero</p>");

        assertThat(characterSpacings(content)).isEmpty();
    }

    @Test
    void letterSpacingMovesTheTextThatFollows() throws IOException {
        float plain = xOfSecondText(contentOf("<p><span>abcd</span><span>X</span></p>"));
        float spaced = xOfSecondText(
                contentOf("<p><span style=\"letter-spacing: 6pt\">abcd</span><span>X</span></p>"));

        // four characters, each followed by 6pt
        assertThat(spaced - plain).isCloseTo(24f, within(0.1f));
    }

    @Test
    void letterSpacingWidensATableColumn() throws IOException {
        float plain = xOfSecondText(contentOf("<table><tr><td>abcdef</td><td>X</td></tr></table>"));
        float spaced = xOfSecondText(contentOf(
                "<table><tr><td style=\"letter-spacing: 6pt\">abcdef</td><td>X</td></tr></table>"));

        // six characters, each followed by 6pt
        assertThat(spaced - plain).isCloseTo(36f, within(0.5f));
    }

    @Test
    void letterSpacingIsAppliedToJustifiedText() throws IOException {
        String text = "The quick brown fox jumps over the lazy dog. ".repeat(6);
        String content = contentOf(
                "<p style=\"width: 200pt; text-align: justify; letter-spacing: 3pt\">" + text + "</p>");

        assertThat(content).contains("]TJ");
        assertThat(characterSpacings(content)).containsOnly(3f, 0f);
        assertThat(characterSpacings(content).getLast()).isZero();
    }

    @Test
    void letterSpacingBreaksLinesEarlier() throws IOException {
        String text = "The quick brown fox jumps over the lazy dog. ".repeat(6);
        int plainLines = textPositions(contentOf("<p style=\"width: 200pt\">" + text + "</p>")).size();
        int spacedLines = textPositions(
                contentOf("<p style=\"width: 200pt; letter-spacing: 3pt\">" + text + "</p>")).size();

        assertThat(spacedLines).isGreaterThan(plainLines);
    }

    @Test
    void letterSpacedLinesStayInsideTheirBlock() throws IOException {
        String text = "The quick brown fox jumps over the lazy dog. ".repeat(6);
        String content = contentOf(
                "<p style=\"width: 200pt; text-align: right; letter-spacing: 3pt\">" + text + "</p>");

        // a line that is aligned to the right starts further right the shorter it is, and never left of the block
        float left = xOfFirstText(contentOf("<p style=\"width: 200pt\">" + text + "</p>"));
        assertThat(textPositions(content)).allSatisfy(position -> assertThat(position[0]).isGreaterThanOrEqualTo(left));
    }

    private static String contentOf(String body) throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString("<html><body>" + body + "</body></html>");
        renderer.layout();
        renderer.createPDF(pdf);

        PdfReader reader = new PdfReader(pdf.toByteArray());
        try {
            return new String(reader.getPageContent(1), ISO_8859_1);
        } finally {
            reader.close();
        }
    }

    private static List<Float> characterSpacings(String content) {
        List<Float> result = new ArrayList<>();
        Matcher matcher = CHARACTER_SPACING.matcher(content);
        while (matcher.find()) {
            result.add(Float.parseFloat(matcher.group(1)));
        }
        return result;
    }

    /**
     * Returns the x and y position of every text that is shown on the page.
     */
    private static List<float[]> textPositions(String content) {
        List<float[]> result = new ArrayList<>();
        Matcher matcher = TEXT_POSITION.matcher(content);
        while (matcher.find()) {
            result.add(new float[]{Float.parseFloat(matcher.group(1)), Float.parseFloat(matcher.group(2))});
        }
        return result;
    }

    private static float xOfFirstText(String content) {
        return textPositions(content).getFirst()[0];
    }

    private static float xOfSecondText(String content) {
        return textPositions(content).get(1)[0];
    }
}
