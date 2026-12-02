package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Rectangle;

class TextFieldRunDirectionTest {

    private static final String HEBREW = "\u05E9\u05DC\u05D5\u05DD";
    private static final String ARABIC = "\u0645\u0631\u062D\u0628\u0627";

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Hello", "Hello, world 123.", "\u00C6\u00D8\u00C5 \u4E2D\u6587"})
    void textWithoutRightToLeftCharactersNeedsNoBidi(String text) {
        assertThat(TextField.textRunDirection(text)).isEqualTo(PdfWriter.RUN_DIRECTION_NO_BIDI);
    }

    @ParameterizedTest
    @ValueSource(strings = {HEBREW, ARABIC, HEBREW + " " + HEBREW + ".", ARABIC + " " + ARABIC})
    void rightToLeftTextRunsFromRightToLeft(String text) {
        assertThat(TextField.textRunDirection(text)).isEqualTo(PdfWriter.RUN_DIRECTION_RTL);
    }

    @Test
    void mixedTextThatIsMostlyLeftToRightRunsFromLeftToRight() {
        assertThat(TextField.textRunDirection("The Hebrew word " + HEBREW + " means peace"))
                .isEqualTo(PdfWriter.RUN_DIRECTION_LTR);
    }

    @Test
    void mixedTextThatIsMostlyRightToLeftRunsFromRightToLeft() {
        assertThat(TextField.textRunDirection(HEBREW + " " + HEBREW + " " + HEBREW + " abc"))
                .isEqualTo(PdfWriter.RUN_DIRECTION_RTL);
    }

    @Test
    void textFieldWithRightToLeftTextIsWritten() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        TextField field = new TextField(writer, new Rectangle(50, 700, 300, 730), "name");
        field.setText(HEBREW + " abc");
        writer.addAnnotation(field.getTextField());
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getAcroFields().getField("name")).isEqualTo(HEBREW + " abc");
        }
    }
}
