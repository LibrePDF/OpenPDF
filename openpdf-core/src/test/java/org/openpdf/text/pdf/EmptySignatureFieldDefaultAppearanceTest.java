package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

/**
 * Verifies that creating an empty signature field retains its normal appearance stream without adding unnecessary
 * {@code /DA} or {@code /DR} entries (or unembedded standard fonts) to the interactive form dictionary.
 */
class EmptySignatureFieldDefaultAppearanceTest {

    private static final String FONT_RESOURCE = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @Test
    void stampedEmptySignatureFieldHasAppearanceAndNoDefaultAppearanceOrResources() throws Exception {
        byte[] base = simplePdf();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(base);
                PdfStamper stamper = new PdfStamper(reader, out)) {
            stamper.addSignature("sig1", 1, 36, 700, 200, 740);
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).as("signature-only AcroForm must not carry /DA").isNull();
            assertThat(acroForm.get(PdfName.DR)).as("signature-only AcroForm must not carry /DR").isNull();

            PdfDictionary field = firstField(acroForm);
            assertThat(field.getAsName(PdfName.FT)).isEqualTo(PdfName.SIG);
            assertThat(field.getAsDict(PdfName.AP)).isNotNull();
            assertThat(field.getAsDict(PdfName.AP).get(PdfName.N))
                    .as("signature field must keep its normal appearance stream")
                    .isNotNull();
        }
    }

    @Test
    void writtenEmptySignatureFieldHasAppearanceAndNoDefaultAppearanceOrResources() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("Unsigned document"));
        writer.getAcroForm().addSignature("sig1", 36, 700, 200, 740);
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).as("signature-only AcroForm must not carry /DA").isNull();
            assertThat(acroForm.get(PdfName.DR)).as("signature-only AcroForm must not carry /DR").isNull();

            PdfDictionary field = firstField(acroForm);
            assertThat(field.getAsName(PdfName.FT)).isEqualTo(PdfName.SIG);
            assertThat(field.getAsDict(PdfName.AP)).isNotNull();
            assertThat(field.getAsDict(PdfName.AP).get(PdfName.N)).isNotNull();
        }
    }

    @Test
    void stampedEmptySignatureFieldOnPdfAPreservesVeraPdfCompliance() throws Exception {
        byte[] pdfa = createPdfA2b();
        assertThat(validatePdfA2b(pdfa)).as("base PDF/A-2b document must be valid").isEmpty();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(pdfa);
                PdfStamper stamper = new PdfStamper(reader, out)) {
            stamper.addSignature("sig1", 1, 36, 700, 200, 740);
        }

        byte[] stamped = out.toByteArray();
        assertThat(validatePdfA2b(stamped))
                .as("adding an empty signature field must not break PDF/A-2b compliance")
                .isEmpty();
    }

    @Test
    void stampedParentKidSignatureFieldAddedViaWriterHasNoDaOrDr() throws Exception {
        byte[] base = simplePdf();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(base);
                PdfStamper stamper = new PdfStamper(reader, out)) {
            PdfWriter writer = stamper.getWriter();
            PdfFormField parent = PdfFormField.createSignature(writer);
            parent.setFieldName("sigParent");
            PdfFormField kid = PdfFormField.createEmpty(writer);
            kid.setWidget(new Rectangle(36, 700, 200, 740), PdfAnnotation.HIGHLIGHT_INVERT);
            kid.setFlags(PdfAnnotation.FLAGS_PRINT);
            kid.setPlaceInPage(1);
            stamper.getWriter().getAcroForm().drawSignatureAppearences(kid, 36, 700, 200, 740);
            parent.addKid(kid);
            writer.addAnnotation(parent);
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).isNull();
            assertThat(acroForm.get(PdfName.DR)).isNull();
            PdfDictionary field = firstField(acroForm);
            assertThat(field.getAsName(PdfName.FT)).isEqualTo(PdfName.SIG);
        }
    }

    @Test
    void stampedSignatureAlongsideTextFieldStillAddsDaAndDr() throws Exception {
        byte[] base = simplePdf();
        BaseFont font = BaseFont.createFont(FONT_RESOURCE, BaseFont.IDENTITY_H, true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(base);
                PdfStamper stamper = new PdfStamper(reader, out)) {
            stamper.addSignature("sig1", 1, 36, 700, 200, 740);
            TextField textField = new TextField(stamper.getWriter(), new Rectangle(36, 650, 200, 670), "txt1");
            textField.setFont(font);
            textField.setText("hello");
            stamper.addAnnotation(textField.getTextField(), 1);
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).isNotNull();
            assertThat(acroForm.getAsDict(PdfName.DR)).isNotNull();
            assertThat(acroForm.getAsDict(PdfName.DR).getAsDict(PdfName.FONT)).isNotNull();
        }
    }

    @Test
    void stampedSignaturePreservesExistingAcroFormDaAndDr() throws Exception {
        ByteArrayOutputStream baseOut = new ByteArrayOutputStream();
        Document doc = new Document();
        PdfWriter writer = PdfWriter.getInstance(doc, baseOut);
        doc.open();
        BaseFont font = BaseFont.createFont(FONT_RESOURCE, BaseFont.IDENTITY_H, true);
        TextField textField = new TextField(writer, new Rectangle(36, 650, 200, 670), "txt1");
        textField.setFont(font);
        textField.setText("existing");
        writer.addAnnotation(textField.getTextField());
        doc.close();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(baseOut.toByteArray());
                PdfStamper stamper = new PdfStamper(reader, out)) {
            stamper.addSignature("sig1", 1, 36, 700, 200, 740);
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).isNotNull();
            assertThat(acroForm.getAsDict(PdfName.DR)).isNotNull();
            assertThat(acroForm.getAsArray(PdfName.FIELDS).size()).isEqualTo(2);
        }
    }

    @Test
    void writtenParentKidSignatureFieldHasNoDaOrDr() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("Unsigned document with parent/kid signature"));
        PdfFormField parent = PdfFormField.createSignature(writer);
        parent.setFieldName("sigParent");
        PdfFormField kid = PdfFormField.createEmpty(writer);
        kid.setWidget(new Rectangle(36, 700, 200, 740), PdfAnnotation.HIGHLIGHT_INVERT);
        kid.setFlags(PdfAnnotation.FLAGS_PRINT);
        writer.getAcroForm().drawSignatureAppearences(kid, 36, 700, 200, 740);
        parent.addKid(kid);
        writer.addAnnotation(parent);
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DR)).isNull();
            assertThat(acroForm.get(PdfName.DA)).isNull();
            PdfDictionary field = firstField(acroForm);
            assertThat(field.getAsName(PdfName.FT)).isEqualTo(PdfName.SIG);
        }
    }

    @Test
    void stampedEmptySignatureFieldOnPdfA1bPreservesVeraPdfCompliance() throws Exception {
        byte[] pdfa = createPdfA(PdfWriter.PDFA1B);
        assertThat(validatePdfA(pdfa, PDFAFlavour.PDFA_1_B)).as("base PDF/A-1b document must be valid").isEmpty();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(pdfa);
                PdfStamper stamper = new PdfStamper(reader, out)) {
            stamper.addSignature("sig1", 1, 36, 700, 200, 740);
        }

        byte[] stamped = out.toByteArray();
        assertThat(validatePdfA(stamped, PDFAFlavour.PDFA_1_B))
                .as("adding an empty signature field must not break PDF/A-1b compliance")
                .isEmpty();
    }

    @Test
    void nonSignatureFieldsWithoutTemplatesOrAlreadyUsedStillWork() throws Exception {
        byte[] base = simplePdf();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(base);
                PdfStamper stamper = new PdfStamper(reader, out)) {
            PdfWriter writer = stamper.getWriter();
            PdfFormField plain1 = PdfFormField.createTextField(writer, false, false, 0);
            plain1.setFieldName("plain1");
            plain1.setWidget(new Rectangle(36, 620, 200, 640), PdfAnnotation.HIGHLIGHT_INVERT);
            stamper.addAnnotation(plain1, 1);

            PdfFormField plain2 = PdfFormField.createTextField(writer, false, false, 0);
            plain2.setFieldName("plain2");
            plain2.setWidget(new Rectangle(36, 590, 200, 610), PdfAnnotation.HIGHLIGHT_INVERT);
            plain2.setUsed();
            stamper.addAnnotation(plain2, 1);
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).isNotNull();
            assertThat(acroForm.getAsArray(PdfName.FIELDS).size()).isEqualTo(2);
        }

        ByteArrayOutputStream writtenOut = new ByteArrayOutputStream();
        Document doc = new Document();
        PdfWriter writer = PdfWriter.getInstance(doc, writtenOut);
        doc.open();
        doc.add(new Paragraph("Written with used field"));
        PdfFormField usedField = PdfFormField.createTextField(writer, false, false, 0);
        usedField.setFieldName("used1");
        usedField.setWidget(new Rectangle(36, 620, 200, 640), PdfAnnotation.HIGHLIGHT_INVERT);
        usedField.setUsed();
        writer.addAnnotation(usedField);
        doc.close();

        try (PdfReader reader = new PdfReader(writtenOut.toByteArray())) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.getAsArray(PdfName.FIELDS).size()).isEqualTo(1);
        }
    }

    private static byte[] simplePdf() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("Hello OpenPDF"));
        document.close();
        return out.toByteArray();
    }

    private static byte[] createPdfA2b() throws Exception {
        return createPdfA(PdfWriter.PDFA2B);
    }

    private static byte[] createPdfA(int conformance) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setPDFXConformance(conformance);
        document.addTitle("PDF/A signature field test");
        document.addAuthor("OpenPDF");
        document.open();
        writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                ICC_Profile.getInstance(ColorSpace.CS_sRGB));
        byte[] fontBytes;
        try (InputStream in = EmptySignatureFieldDefaultAppearanceTest.class.getResourceAsStream(FONT_RESOURCE)) {
            assertThat(in).isNotNull();
            fontBytes = in.readAllBytes();
        }
        BaseFont bf = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.WINANSI, BaseFont.EMBEDDED, false,
                fontBytes, null);
        document.add(new Paragraph("PDF/A document", new Font(bf, 12)));
        writer.createXmpMetadata();
        document.close();
        return out.toByteArray();
    }

    private static List<String> validatePdfA2b(byte[] pdf) throws Exception {
        return validatePdfA(pdf, PDFAFlavour.PDFA_2_B);
    }

    private static List<String> validatePdfA(byte[] pdf, PDFAFlavour flavour) throws Exception {
        try (GFModelParser parser = GFModelParser.createModelWithFlavour(
                new ByteArrayInputStream(pdf), flavour)) {
            PDFAValidator validator = ValidatorFactory.createValidator(flavour, false, 100);
            ValidationResult result = validator.validate(parser);
            return result.getTestAssertions().stream()
                    .filter(assertion -> assertion.getStatus() == TestAssertion.Status.FAILED)
                    .map(assertion -> assertion.getRuleId().getClause() + "-" + assertion.getRuleId().getTestNumber()
                            + ": " + assertion.getMessage())
                    .distinct()
                    .toList();
        }
    }

    private static PdfDictionary firstField(PdfDictionary acroForm) {
        PdfArray fields = acroForm.getAsArray(PdfName.FIELDS);
        assertThat(fields).isNotNull();
        assertThat(fields.size()).isGreaterThan(0);
        return (PdfDictionary) PdfReader.getPdfObject(fields.getPdfObject(0));
    }
}
