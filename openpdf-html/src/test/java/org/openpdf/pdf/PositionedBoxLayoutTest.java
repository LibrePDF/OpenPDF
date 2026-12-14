package org.openpdf.pdf;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Tests the layout of boxes with the position absolute or fixed. In print such a box is laid out by its layer,
 * after the content around it, and it is not in the block formatting context of another box.
 */
class PositionedBoxLayoutTest {

    private static final Pattern TEXT_POSITION = Pattern.compile("(-?[0-9.]+) (-?[0-9.]+) Tm");

    @ParameterizedTest
    @ValueSource(strings = {"absolute", "fixed"})
    void tableWithCollapsedBordersAtTheTopOfThePage(String position) throws IOException {
        byte[] positioned = pdfOf("<body><p>text</p><table border=\"1\" style=\"position: " + position
                + "; top: 0; left: 0; border-collapse: collapse\"><tr><td>cell</td></tr></table></body>");
        byte[] inFlow = pdfOf("<body style=\"margin: 0\"><table border=\"1\" style=\"border-collapse: collapse\">"
                + "<tr><td>cell</td></tr></table></body>");

        assertThat(textOf(positioned)).contains("cell");
        // the table is moved down by the half of its top border that is outside of it, as a table in the flow is
        float[] expected = positionOf("cell", inFlow);
        float[] actual = positionOf("cell", positioned);
        assertThat(actual[0]).isCloseTo(expected[0], within(0.5f));
        assertThat(actual[1]).isCloseTo(expected[1], within(0.5f));
    }

    @Test
    void absolutelyPositionedTableWithCollapsedBordersInAnEmptyCell() throws IOException {
        byte[] pdf = pdfOf("<body style=\"margin: 0\"><div><table border=\"1\" style=\"position: absolute; "
                + "border-collapse: collapse\"><tr><td></td></tr></table></div><p>text</p></body>");

        assertThat(textOf(pdf)).contains("text");
    }

    @ParameterizedTest
    @ValueSource(strings = {"absolute", "fixed"})
    void positionedBoxWithClear(String position) throws IOException {
        byte[] pdf = pdfOf("<body><div style=\"float: left; height: 100pt\">float</div>"
                + "<div style=\"position: " + position + "; top: 0; left: 200pt; clear: both\">cleared</div>"
                + "<p>text</p></body>");

        assertThat(textOf(pdf)).contains("float", "cleared", "text");
        // the box is out of the flow, so it is not moved below the float
        assertThat(positionOf("cleared", pdf)[1]).isCloseTo(positionOf("float", pdf)[1], within(8f));
    }

    @Test
    void positionedTableWithClear() throws IOException {
        byte[] pdf = pdfOf("<body><div style=\"float: left\">float</div>"
                + "<table style=\"position: absolute; clear: both\"><tr><td>cell</td></tr></table></body>");

        assertThat(textOf(pdf)).contains("float", "cell");
    }

    @Test
    void rootWithClear() throws IOException {
        byte[] pdf = pdfOf("<body style=\"clear: both\"><p>text</p></body>", "clear: both");

        assertThat(textOf(pdf)).contains("text");
    }

    private static byte[] pdfOf(String body) throws IOException {
        return pdfOf(body, "");
    }

    private static byte[] pdfOf(String body, String styleOfRoot) throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString("<html style=\"" + styleOfRoot + "\">" + body + "</html>");
        renderer.layout();
        renderer.createPDF(pdf);
        return pdf.toByteArray();
    }

    private static String textOf(byte[] pdf) throws IOException {
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            return new PdfTextExtractor(reader).getTextFromPage(1);
        }
    }

    /**
     * Returns the x and y position of the given text on the first page.
     */
    private static float[] positionOf(String text, byte[] pdf) throws IOException {
        String content;
        try (PdfReader reader = new PdfReader(pdf)) {
            content = new String(reader.getPageContent(1), ISO_8859_1);
        }
        int shown = content.indexOf("(" + text + ")Tj");
        assertThat(shown).as("%s is shown in %s", text, content).isPositive();
        Matcher matcher = TEXT_POSITION.matcher(content.substring(0, shown));
        float[] position = null;
        while (matcher.find()) {
            position = new float[]{Float.parseFloat(matcher.group(1)), Float.parseFloat(matcher.group(2))};
        }
        assertThat(position).isNotNull();
        return position;
    }
}
