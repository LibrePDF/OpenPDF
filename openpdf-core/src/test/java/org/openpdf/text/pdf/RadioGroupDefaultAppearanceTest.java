package org.openpdf.text.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;

/**
 * The root of a radio group carries the keys of the field itself, without the widget keys of its kids. Its
 * {@code DA} entry is inheritable, and the Arlington PDF Model of ISO 32000 requires it for radio fields, so
 * the group announces the same default appearance as the kids draw with.
 */
public class RadioGroupDefaultAppearanceTest {

    private static final Rectangle BOX = new Rectangle(100, 700, 130, 715);

    private static byte[] documentWithRadioGroup(boolean setTextColor) throws IOException, DocumentException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, baos);
        document.open();
        document.add(new Paragraph("A radio group."));

        RadioCheckField field = new RadioCheckField(writer, BOX, "radio", "one");
        field.setChecked(true);
        if (setTextColor) {
            field.setTextColor(java.awt.Color.RED);
        }
        PdfFormField group = field.getRadioGroup(true, false);
        PdfFormField kid = field.getKidField();
        group.addKid(kid);
        writer.addAnnotation(group);
        document.close();
        return baos.toByteArray();
    }

    @Test
    void radioGroupAnnouncesTheSameDefaultAppearanceAsItsKid() throws IOException, DocumentException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, baos);
        document.open();

        RadioCheckField field = new RadioCheckField(writer, BOX, "radio", "one");
        PdfFormField group = field.getRadioGroup(true, false);
        PdfFormField kid = field.getKidField();
        group.addKid(kid);

        PdfString groupDa = (PdfString) group.get(PdfName.DA);
        assertNotNull(groupDa, "The radio group has a default appearance string");
        PdfString kidDa = (PdfString) kid.get(PdfName.DA);
        assertNotNull(kidDa, "The kid has a default appearance string");
        assertEquals(kidDa.toString(), groupDa.toString(), "The group announces the default appearance of its kid");
    }

    @Test
    void writtenDocumentHasTheDefaultAppearanceOnTheRadioGroup() throws IOException, DocumentException {
        try (PdfReader reader = new PdfReader(new ByteArrayInputStream(documentWithRadioGroup(false)))) {
            PdfDictionary radioField = findField(reader, "radio");
            assertNotNull(radioField, "The written document has the radio group field");
            assertNotNull(radioField.get(PdfName.DA), "The radio group in the document has a /DA entry");
        }
    }

    @Test
    void radioGroupWithTextColorAnnouncesTheSameDefaultAppearanceAsItsKid()
            throws IOException, DocumentException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, baos);
        document.open();

        RadioCheckField field = new RadioCheckField(writer, BOX, "radio", "one");
        field.setTextColor(java.awt.Color.RED);
        PdfFormField group = field.getRadioGroup(true, false);
        PdfFormField kid = field.getKidField();
        group.addKid(kid);

        PdfString groupDa = (PdfString) group.get(PdfName.DA);
        assertNotNull(groupDa);
        PdfString kidDa = (PdfString) kid.get(PdfName.DA);
        assertNotNull(kidDa);
        assertEquals(kidDa.toString(), groupDa.toString());
    }

    @Test
    void defaultAppearanceOfACheckboxIsNotChanged() throws IOException, DocumentException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, baos);
        document.open();

        RadioCheckField field = new RadioCheckField(writer, BOX, "check", "Yes");
        PdfFormField checkbox = field.getFullField();

        PdfString da = (PdfString) checkbox.get(PdfName.DA);
        assertNotNull(da);
        assertEquals("/ZaDb 0 Tf 0 g ", da.toString(), "The checkbox default appearance stays as it is");
    }

    private static PdfDictionary findField(PdfReader reader, String name) {
        PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
        if (acroForm == null) {
            return null;
        }
        PdfArray fields = acroForm.getAsArray(PdfName.FIELDS);
        for (int i = 0; i < fields.size(); i++) {
            PdfDictionary field = fields.getAsDict(i);
            PdfString title = field.getAsString(PdfName.T);
            if (title != null && name.equals(title.toString())) {
                return field;
            }
        }
        return null;
    }
}
