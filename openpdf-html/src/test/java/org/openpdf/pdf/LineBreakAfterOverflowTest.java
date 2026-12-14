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
 * Tests that a line break after a line that its content overflows ends that line, and adds no empty line.
 */
class LineBreakAfterOverflowTest {

    private static final Pattern SHOWN_TEXT = Pattern.compile("(-?[0-9.]+) (-?[0-9.]+) Tm\\R\\((.*)\\)Tj");
    private static final String LONG_WORD = "Supercalifragilisticexpialidocious";

    @Test
    void lineBreakAfterALineThatFits() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 200pt\">first<br/>second<br/>third</div>");

        assertThat(lines).extracting(ShownText::text).containsExactly("first", "second", "third");
        assertThat(distances(lines)).containsExactly(1, 1);
    }

    @Test
    void lineBreakAfterANowrapLineThatOverflows() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt; white-space: nowrap\">"
                + "a first line that is too long<br/>second<br/>third</div>");

        assertThat(lines).extracting(ShownText::text)
                .containsExactly("a first line that is too long", "second", "third");
        assertThat(distances(lines)).containsExactly(1, 1);
    }

    @Test
    void lineBreakAfterAWordThatIsWiderThanItsLine() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt\">" + LONG_WORD + "<br/>second<br/>third</div>");

        assertThat(lines).extracting(ShownText::text).containsExactly(LONG_WORD, "second", "third");
        assertThat(distances(lines)).containsExactly(1, 1);
    }

    @Test
    void lineBreakAfterAWordThatIsWiderThanItsLineAndASpace() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt\">" + LONG_WORD + " <br/>second</div>");

        assertThat(lines).extracting(text -> text.text().strip()).containsExactly(LONG_WORD, "second");
        assertThat(distances(lines)).containsExactly(1);
    }

    @Test
    void lineBreakAfterAWordThatIsWiderThanItsLineInAnInlineElement() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt\"><span style=\"color: #333\">" + LONG_WORD
                + "</span><br/>second<br/>third</div>");

        assertThat(lines).extracting(ShownText::text).containsExactly(LONG_WORD, "second", "third");
        assertThat(distances(lines)).containsExactly(1, 1);
    }

    @Test
    void lineBreakAfterAWordThatIsWiderThanItsLineAndFollowsOtherWords() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt\">short " + LONG_WORD + "<br/>second</div>");

        assertThat(lines).extracting(text -> text.text().strip()).containsExactly("short", LONG_WORD, "second");
        assertThat(distances(lines)).containsExactly(1, 1);
    }

    @Test
    void twoLineBreaksAfterAWordThatIsWiderThanItsLineLeaveOneEmptyLine() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt\">" + LONG_WORD + "<br/><br/>third</div>");

        assertThat(lines).extracting(ShownText::text).containsExactly(LONG_WORD, "third");
        assertThat(distances(lines)).containsExactly(2);
    }

    @Test
    void textAfterAWordThatIsWiderThanItsLineStartsTheNextLine() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt\">" + LONG_WORD
                + "<span style=\"color: #333\">tail</span></div><div>after</div>");

        assertThat(lines).extracting(ShownText::text).containsExactly(LONG_WORD, "tail", "after");
        assertThat(distances(lines)).containsExactly(1, 1);
    }

    @Test
    void blockAfterAWordThatIsWiderThanItsLine() throws IOException {
        List<ShownText> lines = linesOf("<div style=\"width: 50pt\">" + LONG_WORD + "</div><div>after</div>");

        assertThat(lines).extracting(ShownText::text).containsExactly(LONG_WORD, "after");
        assertThat(distances(lines)).containsExactly(1);
    }

    /**
     * Returns the texts of the first page in the order in which they are shown.
     */
    private static List<ShownText> linesOf(String body) throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString(
                "<html><body style=\"margin: 0; font: 12pt sans-serif\">" + body + "</body></html>");
        renderer.layout();
        renderer.createPDF(pdf);

        String content;
        try (PdfReader reader = new PdfReader(pdf.toByteArray())) {
            content = new String(reader.getPageContent(1), ISO_8859_1);
        }
        List<ShownText> result = new ArrayList<>();
        Matcher matcher = SHOWN_TEXT.matcher(content);
        while (matcher.find()) {
            result.add(new ShownText(matcher.group(3), Float.parseFloat(matcher.group(2))));
        }
        return result;
    }

    /**
     * Returns the distance of every text to the text before it, in lines.
     */
    private static List<Integer> distances(List<ShownText> lines) throws IOException {
        List<ShownText> reference = linesOf("<div>one</div><div>two</div>");
        float lineHeight = reference.get(0).y() - reference.get(1).y();

        List<Integer> result = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            float distance = lines.get(i - 1).y() - lines.get(i).y();
            int distanceInLines = Math.round(distance / lineHeight);
            assertThat(distance).as("a distance of whole lines")
                    .isCloseTo(distanceInLines * lineHeight, within(0.1f));
            result.add(distanceInLines);
        }
        return result;
    }

    private record ShownText(String text, float y) {
    }
}
