package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;

/**
 * The resource dictionary {@code DR} of the variable content of fields belongs to the interactive form, ISO 32000-2,
 * 2020, Table 145. Neither a field nor a widget annotation has a {@code DR} entry of its own. OpenPDF used to write
 * the resources of the appearance templates of a field into a {@code DR} of the field; the same resources are merged
 * into the {@code DR} of the interactive form anyway, both for a written document ({@code PdfAcroForm#isValid}) and
 * for a stamped document ({@code PdfStamperImp#addFieldResources}). The appearance streams carry their own
 * {@code /Resources}, so viewers that draw an existing appearance need no field {@code DR}, and viewers that rebuild
 * an appearance read the {@code DR} of the interactive form. OpenPDF itself reads it there too: {@code AcroFields}
 * merges the dictionary of the interactive form into the merged dictionary of every field.
 */
class FormFieldResourceDictionaryTest {

    private static final String FONT_RESOURCE = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @Test
    void writtenFieldsHaveNoResourceDictionaryButTheFormHas() throws Exception {
        byte[] pdf = formDocument(true, false);

        PdfReader reader = new PdfReader(pdf);
        PdfDictionary field = firstField(reader);
        assertThat(field.getAsDict(PdfName.DR)).as("the field must not carry a DR entry").isNull();

        PdfDictionary fonts = formFontDictionary(reader);
        assertThat(fonts).as("the interactive form keeps the resources of the appearance").isNotNull();
        assertThat(fonts.getKeys()).isNotEmpty();
    }

    @Test
    void radioWidgetsHaveNoResourceDictionaryButTheFormHas() throws Exception {
        byte[] pdf = formDocument(false, true);

        PdfReader reader = new PdfReader(pdf);
        PdfDictionary field = firstField(reader);
        assertThat(field.getAsDict(PdfName.DR)).as("the radio group has no templates").isNull();

        PdfArray kids = field.getAsArray(PdfName.KIDS);
        PdfDictionary kid = (PdfDictionary) PdfReader.getPdfObject(kids.getPdfObject(0));
        assertThat(kid.getAsDict(PdfName.DR)).as("the widget of a radio button must not carry a DR entry").isNull();

        PdfDictionary fonts = formFontDictionary(reader);
        assertThat(fonts).as("the interactive form keeps the resources of the appearance").isNotNull();
        assertThat(fonts.getKeys()).isNotEmpty();
    }

    @Test
    void stampedFieldsHaveNoResourceDictionaryButTheFormHas() throws Exception {
        byte[] pdf = stampedDocument(true, false);

        PdfReader reader = new PdfReader(pdf);
        PdfDictionary field = firstField(reader);
        assertThat(field.getAsDict(PdfName.DR)).as("the field must not carry a DR entry").isNull();

        PdfDictionary fonts = formFontDictionary(reader);
        assertThat(fonts).as("the interactive form keeps the resources of the appearance").isNotNull();
        assertThat(fonts.getKeys()).isNotEmpty();
    }

    @Test
    void fillingAFieldResolvesItsFontFromTheFormResources() throws Exception {
        byte[] pdf = formDocument(true, false);

        PdfReader reader = new PdfReader(pdf);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(reader, out);
        stamper.getAcroFields().setField("name", "filled");
        stamper.close();

        PdfReader filled = new PdfReader(out.toByteArray());
        String appearance = appearanceContent(firstField(filled));
        assertThat(appearance).as("the field font is still used for the appearance")
                .contains("LiberationSerif");
    }

    @Test
    void copyingFieldsKeepsTheFormResources() throws Exception {
        byte[] pdf = formDocument(true, false);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfCopyFields copy = new PdfCopyFields(out);
        copy.addDocument(new PdfReader(pdf));
        copy.close();

        PdfReader copied = new PdfReader(out.toByteArray());
        assertThat(firstField(copied).getAsDict(PdfName.DR)).isNull();
        PdfDictionary fonts = formFontDictionary(copied);
        assertThat(fonts).as("the copied interactive form keeps the resources of the appearance").isNotNull();
        assertThat(fonts.getKeys()).isNotEmpty();
    }

    @Test
    void settingTheTextFontRegistersItInTheFormResources() throws Exception {
        byte[] pdf = stampedDocument(true, true);

        BaseFont font = BaseFont.createFont(FONT_RESOURCE, BaseFont.IDENTITY_H, true);
        PdfReader reader = new PdfReader(pdf);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(reader, out);
        AcroFields acroFields = stamper.getAcroFields();
        acroFields.setFieldProperty("stamp", "textfont", font, null);
        stamper.close();

        PdfReader changed = new PdfReader(out.toByteArray());
        assertThat(firstField(changed).getAsDict(PdfName.DR)).as("the field must not carry a DR entry").isNull();

        PdfDictionary fonts = formFontDictionary(changed);
        assertThat(fonts).as("the interactive form registers the new font").isNotNull();
        assertThat(fonts.getKeys()).isNotEmpty();

        PdfString da = firstField(changed).getAsString(PdfName.DA);
        assertThat(da).as("the default appearance references the new font").isNotNull();
        assertThat(da.toString()).contains("LiberationSerif");
    }

    /**
     * A written document with a text field, or with a radio group of one button.
     */
    private static byte[] formDocument(boolean textField, boolean radioGroup) throws Exception {
        BaseFont font = BaseFont.createFont(FONT_RESOURCE, BaseFont.IDENTITY_H, true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        if (textField) {
            TextField name = new TextField(writer, new Rectangle(100, 700, 300, 720), "name");
            name.setFont(font);
            name.setText("OpenPDF");
            writer.addAnnotation(name.getTextField());
        }
        if (radioGroup) {
            RadioCheckField one = new RadioCheckField(writer, new Rectangle(100, 580, 115, 595), "radio", "one");
            one.setChecked(true);
            PdfFormField group = one.getRadioGroup(true, false);
            group.addKid(one.getKidField());
            writer.addAnnotation(group);
        }
        document.close();
        return out.toByteArray();
    }

    /**
     * A stamped document, with a text field added to an existing page, optionally with the font set through
     * {@code AcroFields} semantics before it is added.
     */
    private static byte[] stampedDocument(boolean withField, boolean withText) throws Exception {
        BaseFont font = BaseFont.createFont(FONT_RESOURCE, BaseFont.IDENTITY_H, true);
        ByteArrayOutputStream base = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, base);
        document.open();
        document.add(new Paragraph("Page."));
        document.close();

        PdfReader reader = new PdfReader(base.toByteArray());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(reader, out);
        if (withField) {
            TextField stamp = new TextField(stamper.getWriter(), new Rectangle(100, 700, 300, 720), "stamp");
            stamp.setFont(font);
            if (withText) {
                stamp.setText("Stamped");
            }
            stamper.addAnnotation(stamp.getTextField(), 1);
        }
        stamper.close();
        return out.toByteArray();
    }

    private static PdfDictionary firstField(PdfReader reader) {
        PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
        assertThat(acroForm).isNotNull();
        PdfArray fields = acroForm.getAsArray(PdfName.FIELDS);
        assertThat(fields).isNotNull();
        assertThat(fields.size()).isGreaterThan(0);
        return (PdfDictionary) PdfReader.getPdfObject(fields.getPdfObject(0));
    }

    private static PdfDictionary formFontDictionary(PdfReader reader) {
        PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
        PdfDictionary dr = acroForm.getAsDict(PdfName.DR);
        return dr == null ? null : dr.getAsDict(PdfName.FONT);
    }

    private static String appearanceContent(PdfDictionary field) throws Exception {
        PdfDictionary ap = field.getAsDict(PdfName.AP);
        assertThat(ap).isNotNull();
        PdfObject streamRef = ap.get(PdfName.N);
        PdfStream stream = (PdfStream) PdfReader.getPdfObject(streamRef);
        return new String(PdfReader.getStreamBytes((PRStream) stream));
    }
}
