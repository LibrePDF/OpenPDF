package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
        byte[] stamped = stampPdf(simplePdf(), stamper -> stamper.addSignature("sig1", 1, 36, 700, 200, 740));
        assertSignatureOnlyAcroForm(stamped, true);
    }

    @Test
    void writtenEmptySignatureFieldHasAppearanceAndNoDefaultAppearanceOrResources() throws Exception {
        byte[] written = writePdf(writer -> writer.getAcroForm().addSignature("sig1", 36, 700, 200, 740));
        assertSignatureOnlyAcroForm(written, true);
    }

    @ParameterizedTest
    @CsvSource({
            "1, PDFA_1_B",
            "2, PDFA_2_B"
    })
    void stampedEmptySignatureFieldOnPdfAPreservesVeraPdfCompliance(int conformance, PDFAFlavour flavour)
            throws Exception {
        byte[] pdfa = createPdfA(conformance == 1 ? PdfWriter.PDFA1B : PdfWriter.PDFA2B);
        assertThat(validatePdfA(pdfa, flavour)).as("base PDF/A document must be valid").isEmpty();

        byte[] stamped = stampPdf(pdfa, stamper -> stamper.addSignature("sig1", 1, 36, 700, 200, 740));
        assertThat(validatePdfA(stamped, flavour))
                .as("adding an empty signature field must not break PDF/A compliance")
                .isEmpty();
    }

    @Test
    void stampedParentKidSignatureFieldAddedViaWriterHasNoDaOrDr() throws Exception {
        byte[] stamped = stampPdf(simplePdf(), stamper -> addParentKidSignature(stamper.getWriter(), true));
        assertSignatureOnlyAcroForm(stamped, false);
    }

    @Test
    void writtenParentKidSignatureFieldHasNoDaOrDr() throws Exception {
        byte[] written = writePdf(writer -> addParentKidSignature(writer, false));
        assertSignatureOnlyAcroForm(written, false);
    }

    @Test
    void stampedSignatureAlongsideTextFieldStillAddsDaAndDr() throws Exception {
        BaseFont font = BaseFont.createFont(FONT_RESOURCE, BaseFont.IDENTITY_H, true);
        byte[] stamped = stampPdf(simplePdf(), stamper -> {
            stamper.addSignature("sig1", 1, 36, 700, 200, 740);
            stamper.addAnnotation(createTextField(stamper.getWriter(), font, "txt1", "hello"), 1);
        });

        try (PdfReader reader = new PdfReader(stamped)) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).isNotNull();
            assertThat(acroForm.getAsDict(PdfName.DR)).isNotNull();
            assertThat(acroForm.getAsDict(PdfName.DR).getAsDict(PdfName.FONT)).isNotNull();
        }
    }

    @Test
    void stampedSignaturePreservesExistingAcroFormDaAndDr() throws Exception {
        BaseFont font = BaseFont.createFont(FONT_RESOURCE, BaseFont.IDENTITY_H, true);
        byte[] baseWithTextField = writePdf(
                writer -> writer.addAnnotation(createTextField(writer, font, "txt1", "existing")));

        byte[] stamped = stampPdf(baseWithTextField, stamper -> stamper.addSignature("sig1", 1, 36, 700, 200, 740));

        try (PdfReader reader = new PdfReader(stamped)) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).isNotNull();
            assertThat(acroForm.getAsDict(PdfName.DR)).isNotNull();
            assertThat(acroForm.getAsArray(PdfName.FIELDS).size()).isEqualTo(2);
        }
    }

    @Test
    void nonSignatureFieldsWithoutTemplatesOrAlreadyUsedStillWork() throws Exception {
        byte[] stamped = stampPdf(simplePdf(), stamper -> {
            PdfWriter writer = stamper.getWriter();
            stamper.addAnnotation(createRawTextField(writer, "plain1", 620, false), 1);
            stamper.addAnnotation(createRawTextField(writer, "plain2", 590, true), 1);
        });

        try (PdfReader reader = new PdfReader(stamped)) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).isNotNull();
            assertThat(acroForm.getAsArray(PdfName.FIELDS).size()).isEqualTo(2);
        }

        byte[] written = writePdf(writer -> writer.addAnnotation(createRawTextField(writer, "used1", 620, true)));
        try (PdfReader reader = new PdfReader(written)) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.getAsArray(PdfName.FIELDS).size()).isEqualTo(1);
        }
    }

    private static byte[] simplePdf() {
        return writePdf(writer -> {
            // plain document with no annotations
        });
    }

    private static byte[] writePdf(Consumer<PdfWriter> writerCallback) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("Hello OpenPDF"));
        writerCallback.accept(writer);
        document.close();
        return out.toByteArray();
    }

    private static byte[] stampPdf(byte[] base, Consumer<PdfStamper> stamperCallback) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(base);
                PdfStamper stamper = new PdfStamper(reader, out)) {
            stamperCallback.accept(stamper);
        }
        return out.toByteArray();
    }

    private static void addParentKidSignature(PdfWriter writer, boolean placeInPage) {
        PdfFormField parent = PdfFormField.createSignature(writer);
        parent.setFieldName("sigParent");
        PdfFormField kid = PdfFormField.createEmpty(writer);
        kid.setWidget(new Rectangle(36, 700, 200, 740), PdfAnnotation.HIGHLIGHT_INVERT);
        kid.setFlags(PdfAnnotation.FLAGS_PRINT);
        if (placeInPage) {
            kid.setPlaceInPage(1);
        }
        writer.getAcroForm().drawSignatureAppearences(kid, 36, 700, 200, 740);
        parent.addKid(kid);
        writer.addAnnotation(parent);
    }

    private static PdfFormField createTextField(PdfWriter writer, BaseFont font, String name, String text) {
        try {
            TextField textField = new TextField(writer, new Rectangle(36, 650, 200, 670), name);
            textField.setFont(font);
            textField.setText(text);
            return textField.getTextField();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static PdfFormField createRawTextField(PdfWriter writer, String name, float bottomY, boolean markUsed) {
        PdfFormField field = PdfFormField.createTextField(writer, false, false, 0);
        field.setFieldName(name);
        field.setWidget(new Rectangle(36, bottomY, 200, bottomY + 20), PdfAnnotation.HIGHLIGHT_INVERT);
        if (markUsed) {
            field.setUsed();
        }
        return field;
    }

    private static void assertSignatureOnlyAcroForm(byte[] pdf, boolean checkAppearance) throws Exception {
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
            assertThat(acroForm).isNotNull();
            assertThat(acroForm.get(PdfName.DA)).as("signature-only AcroForm must not carry /DA").isNull();
            assertThat(acroForm.get(PdfName.DR)).as("signature-only AcroForm must not carry /DR").isNull();

            PdfArray fields = acroForm.getAsArray(PdfName.FIELDS);
            assertThat(fields).isNotNull();
            assertThat(fields.size()).isGreaterThan(0);
            PdfDictionary field = (PdfDictionary) PdfReader.getPdfObject(fields.getPdfObject(0));
            assertThat(field.getAsName(PdfName.FT)).isEqualTo(PdfName.SIG);
            if (checkAppearance) {
                assertThat(field.getAsDict(PdfName.AP)).isNotNull();
                assertThat(field.getAsDict(PdfName.AP).get(PdfName.N))
                        .as("signature field must keep its normal appearance stream")
                        .isNotNull();
            }
        }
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
}
