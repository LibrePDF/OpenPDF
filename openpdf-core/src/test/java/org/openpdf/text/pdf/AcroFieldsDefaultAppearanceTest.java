package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.openpdf.text.Document;
import org.openpdf.text.Rectangle;

/**
 * The default appearance string {@code DA} is an entry of a field with variable text, which its widget annotations
 * inherit. {@link AcroFields#setFieldProperty(String, String, Object, int[])} used to write a changed string to the
 * widgets, so the field kept the old font, size and color.
 */
class AcroFieldsDefaultAppearanceTest {

    private static final String FIELD = "name";
    private static final String FIELD_DA = "/Helv 8 Tf 0 0 1 rg";

    static Stream<Arguments> textProperties() throws Exception {
        return Stream.of(
                Arguments.of("textfont", timesRoman(), "/TiRo 8 Tf 0 0 1 rg"),
                Arguments.of("textsize", 12f, "/Helv 12 Tf 0 0 1 rg"),
                Arguments.of("textcolor", Color.RED, "/Helv 8 Tf 1 0 0 rg"));
    }

    @ParameterizedTest
    @MethodSource("textProperties")
    void aPropertyOfAllWidgetsIsWrittenToTheField(String property, Object value, String expected) throws Exception {
        PdfDictionary field = changedField(formDocument(null), property, value, null, false);

        assertThat(defaultAppearance(field)).isEqualTo(expected);
        assertThat(defaultAppearance(widget(field, 0))).as("the widget inherits the string").isNull();
        assertThat(defaultAppearance(widget(field, 1))).as("the widget inherits the string").isNull();
    }

    @Test
    void aPropertyIsWrittenToTheFieldWhenEveryWidgetIsSelected() throws Exception {
        PdfDictionary field = changedField(formDocument(null), "textsize", 12f, new int[]{0, 1}, false);

        assertThat(defaultAppearance(field)).isEqualTo("/Helv 12 Tf 0 0 1 rg");
        assertThat(defaultAppearance(widget(field, 0))).isNull();
        assertThat(defaultAppearance(widget(field, 1))).isNull();
    }

    @Test
    void aPropertyOfOneWidgetDoesNotChangeTheOthers() throws Exception {
        PdfDictionary field = changedField(formDocument(null), "textsize", 12f, new int[]{0}, false);

        assertThat(defaultAppearance(widget(field, 0))).isEqualTo("/Helv 12 Tf 0 0 1 rg");
        assertThat(defaultAppearance(widget(field, 1))).isNull();
        assertThat(defaultAppearance(field)).isEqualTo(FIELD_DA);
    }

    @Test
    void aWidgetWithItsOwnStringKeepsItsOtherProperties() throws Exception {
        PdfDictionary field = changedField(formDocument("/Helv 14 Tf 0 0 1 rg"), "textfont", timesRoman(), null, false);

        assertThat(defaultAppearance(widget(field, 0))).isEqualTo("/TiRo 14 Tf 0 0 1 rg");
        assertThat(defaultAppearance(widget(field, 1))).isNull();
        assertThat(defaultAppearance(field)).isEqualTo("/TiRo 8 Tf 0 0 1 rg");
    }

    @Test
    void theFieldIsWrittenInAppendMode() throws Exception {
        PdfDictionary field = changedField(formDocument(null), "textfont", timesRoman(), null, true);

        assertThat(defaultAppearance(field)).isEqualTo("/TiRo 8 Tf 0 0 1 rg");
    }

    private static BaseFont timesRoman() throws Exception {
        return BaseFont.createFont(BaseFont.TIMES_ROMAN, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
    }

    /**
     * Creates a document with a text field that has two widgets, which inherit the default appearance of the field.
     *
     * @param firstWidgetDA the default appearance of the first widget, or {@code null} to inherit that of the field
     */
    private static byte[] formDocument(String firstWidgetDA) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        PdfFormField field = PdfFormField.createTextField(writer, false, false, 0);
        field.setFieldName(FIELD);
        field.put(PdfName.DA, new PdfString(FIELD_DA));
        for (int i = 0; i < 2; i++) {
            Rectangle box = new Rectangle(100, 700 - i * 50, 300, 720 - i * 50);
            PdfFormField widget = PdfFormField.createEmpty(writer);
            widget.setWidget(box, PdfAnnotation.HIGHLIGHT_INVERT);
            widget.setAppearance(PdfAnnotation.APPEARANCE_NORMAL, new TextField(writer, box, null).getAppearance());
            if (i == 0 && firstWidgetDA != null) {
                widget.put(PdfName.DA, new PdfString(firstWidgetDA));
            }
            field.addKid(widget);
        }
        writer.addAnnotation(field);
        document.close();
        return out.toByteArray();
    }

    private static PdfDictionary changedField(byte[] pdf, String property, Object value, int[] instances,
            boolean append) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(new PdfReader(pdf), out, null, append);
        assertThat(stamper.getAcroFields().setFieldProperty(FIELD, property, value, instances)).isTrue();
        stamper.close();

        PdfDictionary form = new PdfReader(out.toByteArray()).getCatalog().getAsDict(PdfName.ACROFORM);
        return form.getAsArray(PdfName.FIELDS).getAsDict(0);
    }

    private static PdfDictionary widget(PdfDictionary field, int index) {
        return field.getAsArray(PdfName.KIDS).getAsDict(index);
    }

    private static String defaultAppearance(PdfDictionary dictionary) {
        PdfString da = dictionary.getAsString(PdfName.DA);
        return da == null ? null : da.toString().trim();
    }
}
