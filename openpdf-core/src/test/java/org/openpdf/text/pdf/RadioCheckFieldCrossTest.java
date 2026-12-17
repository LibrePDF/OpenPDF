package org.openpdf.text.pdf;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Rectangle;

/**
 * Tests the appearance of a check box of type cross, see issue 1261.
 */
class RadioCheckFieldCrossTest {

    private static final Rectangle BOX = new Rectangle(100, 600, 150, 650);
    private static final String BLACK_BORDER = "0 0 0 RG 1 w 0.5 0.5 49 49 re S ";
    private static final String CROSS = "2 48 m 48 2 l 48 48 m 2 2 l S ";

    private static final Set<String> PATH_CONSTRUCTION = Set.of("m", "l", "c", "v", "y", "h", "re");
    private static final Set<String> CLIPPING = Set.of("W", "W*");
    private static final Set<String> PATH_PAINTING = Set.of("S", "s", "f", "F", "f*", "B", "B*", "b", "b*", "n");

    @Test
    void borderIsDrawnInBothStatesOfTheFieldFromTheIssue() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        document.newPage();

        RadioCheckField checkField = new RadioCheckField(writer, BOX, "field", "on");
        checkField.setCheckType(RadioCheckField.TYPE_CROSS);
        checkField.setBorderStyle(PdfBorderDictionary.STYLE_SOLID);
        checkField.setBorderColor(Color.BLACK);
        checkField.setBorderWidth(1);
        writer.addAnnotation(checkField.getFullField());
        document.close();

        PdfReader reader = new PdfReader(out.toByteArray());
        try {
            PdfDictionary widget = reader.getPageN(1).getAsArray(PdfName.ANNOTS).getAsDict(0);
            PdfDictionary normal = widget.getAsDict(PdfName.AP).getAsDict(PdfName.N);
            String on = contentOf(normal.getAsStream(new PdfName("on")));
            String off = contentOf(normal.getAsStream(PdfName.Off));

            assertThat(on).contains(BLACK_BORDER).contains(CROSS);
            assertThat(off).contains(BLACK_BORDER).doesNotContain(" m ");
            assertPathsArePainted(on);
            assertPathsArePainted(off);
        } finally {
            reader.close();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {PdfBorderDictionary.STYLE_SOLID, PdfBorderDictionary.STYLE_DASHED,
            PdfBorderDictionary.STYLE_BEVELED, PdfBorderDictionary.STYLE_INSET, PdfBorderDictionary.STYLE_UNDERLINE})
    void everyPathIsPaintedWithEveryBorderStyle(int borderStyle) {
        for (boolean on : new boolean[]{true, false}) {
            assertPathsArePainted(appearance(on, borderStyle, 2, Color.BLUE, Color.RED, Color.YELLOW));
            assertPathsArePainted(appearance(on, borderStyle, 2, null, null, null));
        }
    }

    @Test
    void dashedBorderIsDashed() {
        assertThat(appearance(false, PdfBorderDictionary.STYLE_DASHED, 1, null, Color.BLACK, null))
                .contains("[3] 0 d ");
    }

    @Test
    void backgroundIsFilledInBothStates() {
        String background = "1 1 0 rg 0 0 50 50 re f ";

        assertThat(appearance(true, PdfBorderDictionary.STYLE_SOLID, 1, null, Color.BLACK, Color.YELLOW))
                .contains(background);
        assertThat(appearance(false, PdfBorderDictionary.STYLE_SOLID, 1, null, Color.BLACK, Color.YELLOW))
                .contains(background);
    }

    @Test
    void crossHasTheTextColor() {
        String content = appearance(true, PdfBorderDictionary.STYLE_SOLID, 1, Color.BLUE, Color.RED, null);

        assertThat(content).contains("1 0 0 RG 1 w 0.5 0.5 49 49 re S ");
        assertThat(content).contains("0 0 1 RG " + CROSS);
    }

    @Test
    void crossHasTheBorderColorWithoutATextColor() {
        String content = appearance(true, PdfBorderDictionary.STYLE_SOLID, 1, null, Color.RED, null);

        assertThat(content).contains("1 0 0 RG " + CROSS);
    }

    @Test
    void crossIsDrawnWithoutABorder() {
        String content = appearance(true, PdfBorderDictionary.STYLE_SOLID, 1, null, null, null);

        assertThat(content).contains(CROSS).doesNotContain("re");
        assertThat(appearance(false, PdfBorderDictionary.STYLE_SOLID, 1, null, null, null)).doesNotContain(" m ");
    }

    @Test
    void crossWithTheOldSignatureHasASolidBorder() {
        String content = normalize(
                RadioCheckField.getAppearanceRadioCross(true, openWriter(), BOX, 0, null, 1, Color.BLACK, null));

        assertThat(content).contains(BLACK_BORDER).contains(CROSS);
        assertPathsArePainted(content);
    }

    private static String appearance(boolean on, int borderStyle, float borderWidth, Color textColor,
            Color borderColor, Color backgroundColor) {
        return normalize(RadioCheckField.getAppearance(on, openWriter(), RadioCheckField.TYPE_CROSS, 0, borderStyle,
                BOX, borderWidth, 0, "8", textColor, backgroundColor, borderColor, null));
    }

    private static PdfWriter openWriter() {
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
        document.open();
        return writer;
    }

    private static String contentOf(PdfStream stream) throws IOException {
        return normalize(new String(PdfReader.getStreamBytes((PRStream) stream), ISO_8859_1));
    }

    /**
     * Returns the content with one space after every operand and operator.
     */
    private static String normalize(Object content) {
        return content.toString().trim().replaceAll("\\s+", " ") + " ";
    }

    /**
     * Checks that a path is painted or ended before any operator that does not construct or clip a path, which is
     * what makes a path a valid path object.
     */
    private static void assertPathsArePainted(String content) {
        boolean inPath = false;
        for (String token : content.trim().split("\\s+")) {
            if (!token.matches("[A-Za-z*]+")) {
                continue; // an operand
            }
            if (PATH_CONSTRUCTION.contains(token)) {
                inPath = true;
            } else if (CLIPPING.contains(token)) {
                assertThat(inPath).as("%s without a path in: %s", token, content).isTrue();
            } else if (PATH_PAINTING.contains(token)) {
                inPath = false;
            } else {
                assertThat(inPath).as("%s inside a path in: %s", token, content).isFalse();
            }
        }
        assertThat(inPath).as("unpainted path at the end of: %s", content).isFalse();
    }
}
