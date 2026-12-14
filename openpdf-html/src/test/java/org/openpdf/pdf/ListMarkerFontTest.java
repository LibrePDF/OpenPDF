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

/**
 * Tests that the marker of a list item is drawn in the font weight and font style of the list item. A bold or
 * an italic font that the font family does not have is emulated: bold by stroking the text (text rendering
 * mode 2), italic by a text matrix that slants the text.
 */
class ListMarkerFontTest {

    private static final Pattern TEXT_MATRIX =
            Pattern.compile("(-?[0-9.]+) (-?[0-9.]+) (-?[0-9.]+) (-?[0-9.]+) (-?[0-9.]+) (-?[0-9.]+) Tm");
    private static final Pattern FILL_AND_STROKE_TEXT = Pattern.compile("\\b2 Tr\\b");

    private static final String LIST = """
            <ol style="page-break-before: always">
              <li>First item</li>
              <li>Second item</li>
            </ol>
            """;

    @Test
    void markersAreNotBoldAfterAPageThatEndsWithBoldText() throws Exception {
        String list = contentOfPage(2, new ITextRenderer(), "<p><b>Bold text</b></p>" + LIST);

        assertThat(list).contains("(1.  )Tj", "(2.  )Tj");
        assertThat(count(FILL_AND_STROKE_TEXT, list)).isZero();
    }

    @Test
    void markersAreNotItalicAfterAPageThatEndsWithItalicText() throws Exception {
        String list = contentOfPage(2, new ITextRenderer(), "<p><i>Italic text</i></p>" + LIST);

        assertThat(list).contains("(1.  )Tj", "(2.  )Tj");
        assertThat(slants(list)).hasSize(4).containsOnly(0f);
    }

    @Test
    void markersOfABoldListAreBoldAsTheTextOfItsItems() throws Exception {
        String list = contentOfPage(1, rendererWithRegularFontOnly(), """
                <ol style="font-family: Arimo; font-weight: bold">
                  <li>First item</li>
                  <li>Second item</li>
                </ol>
                """);

        // two markers and the text of two items
        assertThat(count(FILL_AND_STROKE_TEXT, list)).isEqualTo(4);
    }

    @Test
    void markersOfAnItalicListAreItalicAsTheTextOfItsItems() throws Exception {
        String list = contentOfPage(1, rendererWithRegularFontOnly(), """
                <ol style="font-family: Arimo; font-style: italic">
                  <li>First item</li>
                  <li>Second item</li>
                </ol>
                """);

        assertThat(slants(list)).hasSize(4).doesNotContain(0f);
    }

    @Test
    void markersOfAListInANormalFontAfterBoldItems() throws Exception {
        String lists = contentOfPage(1, rendererWithRegularFontOnly(), """
                <ol style="font-family: Arimo; font-weight: bold"><li>Bold item</li></ol>
                <ol style="font-family: Arimo"><li>Normal item</li></ol>
                """);

        // the marker and the text of the bold item only
        assertThat(count(FILL_AND_STROKE_TEXT, lists)).isEqualTo(2);
    }

    /**
     * A renderer with a font family that has no bold and no italic font, so both are emulated.
     */
    private static ITextRenderer rendererWithRegularFontOnly() throws Exception {
        ITextRenderer renderer = new ITextRenderer();
        URL url = ListMarkerFontTest.class.getResource("fonts/arimo/Arimo-Regular.ttf");
        renderer.getFontResolver().addFont(Path.of(url.toURI()).toString(), BaseFont.IDENTITY_H, true);
        return renderer;
    }

    private static String contentOfPage(int page, ITextRenderer renderer, String body) throws Exception {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        renderer.setDocumentFromString("<html><head><style>@page { size: A6; margin: 1cm; } "
                + "body { font-family: serif; }</style></head><body>" + body + "</body></html>");
        renderer.layout();
        renderer.createPDF(pdf);

        try (PdfReader reader = new PdfReader(pdf.toByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(page);
            return new String(reader.getPageContent(page), ISO_8859_1);
        }
    }

    private static int count(Pattern pattern, String content) {
        int count = 0;
        Matcher matcher = pattern.matcher(content);
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * Returns the third number of every text matrix, which is not 0 for text that is slanted.
     */
    private static List<Float> slants(String content) {
        List<Float> result = new ArrayList<>();
        Matcher matcher = TEXT_MATRIX.matcher(content);
        while (matcher.find()) {
            result.add(Float.parseFloat(matcher.group(3)));
        }
        return result;
    }
}
