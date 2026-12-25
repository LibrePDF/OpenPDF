package org.openpdf.text.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.util.Date;
import java.util.List;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfCopy;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfSignatureAppearance;
import org.openpdf.text.pdf.PdfSmartCopy;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.TextField;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

/**
 * Validates with veraPDF that a PDF/A document is still PDF/A after it is changed with {@link PdfStamper}, also as an
 * incremental update, after its form is filled in or flattened, after it is signed, and after documents are merged
 * with {@link PdfCopy} and {@link PdfSmartCopy}.
 */
class VeraPdfStamperConformanceTest {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";

    private static PrivateKey privateKey;
    private static Certificate[] certificateChain;

    @BeforeAll
    static void createSigner() throws Exception {
        KeyPair keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        X500Name name = new X500Name("CN=OpenPDF Test Signer");
        Date from = new Date(System.currentTimeMillis() - 86_400_000L);
        Date to = new Date(System.currentTimeMillis() + 86_400_000L);
        privateKey = keys.getPrivate();
        certificateChain = new Certificate[]{new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(name, BigInteger.ONE, from, to, name, keys.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate())))};
    }

    @ParameterizedTest
    @CsvSource({
            "4, PDFA_1_B, false", "6, PDFA_2_B, false", "9, PDFA_3_B, false", "12, PDFA_4, false",
            "4, PDFA_1_B, true", "6, PDFA_2_B, true", "9, PDFA_3_B, true", "12, PDFA_4, true"})
    void contentAddedOverAndUnderThePages(int conformance, PDFAFlavour flavour, boolean append) throws Exception {
        PdfReader reader = new PdfReader(createPdfA(conformance, 2));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(reader, out, null, append);
        BaseFont font = font(BaseFont.WINANSI);
        for (int page = 1; page <= reader.getNumberOfPages(); page++) {
            PdfContentByte over = stamper.getOverContent(page);
            ColumnText.showTextAligned(over, Element.ALIGN_CENTER, new Phrase("Page " + page, new Font(font, 10)),
                    297, 30, 0);
            PdfContentByte under = stamper.getUnderContent(page);
            under.setRGBColorFill(240, 240, 240);
            under.rectangle(50, 50, 495, 742);
            under.fill();
        }
        stamper.close();

        assertCompliant(out.toByteArray(), flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void pageInserted(int conformance, PDFAFlavour flavour) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(new PdfReader(createPdfA(conformance, 1)), out);
        stamper.insertPage(2, PageSize.A4);
        ColumnText.showTextAligned(stamper.getOverContent(2), Element.ALIGN_LEFT,
                new Phrase("An inserted page.", new Font(font(BaseFont.WINANSI), 12)), 72, 770, 0);
        stamper.close();

        assertThat(new PdfReader(out.toByteArray()).getNumberOfPages()).isEqualTo(2);
        assertCompliant(out.toByteArray(), flavour);
    }

    /**
     * PDF/A-4 does not allow a document information dictionary, which {@link PdfStamper} must not add.
     */
    @ParameterizedTest
    @CsvSource({"false", "true"})
    void pdfA4HasNoInformationDictionaryAfterStamping(boolean append) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new PdfStamper(new PdfReader(createPdfA(PdfWriter.PDFA4, 1)), out, null, append).close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getTrailer().get(PdfName.INFO)).isNull();
        }
        assertCompliant(out.toByteArray(), PDFAFlavour.PDFA_4);
    }

    @ParameterizedTest
    @CsvSource({
            "4, PDFA_1_B, false", "6, PDFA_2_B, false", "9, PDFA_3_B, false", "12, PDFA_4, false",
            "4, PDFA_1_B, true", "6, PDFA_2_B, true", "9, PDFA_3_B, true", "12, PDFA_4, true"})
    void formFilledIn(int conformance, PDFAFlavour flavour, boolean flatten) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(new PdfReader(createPdfA(conformance, 1)), out);
        assertThat(stamper.getAcroFields().setField("name", "Filled in")).isTrue();
        stamper.setFormFlattening(flatten);
        stamper.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getAcroFields().getAllFields().isEmpty()).isEqualTo(flatten);
        }
        assertCompliant(out.toByteArray(), flavour);
    }

    @ParameterizedTest
    @CsvSource({
            "4, PDFA_1_B, false, false", "6, PDFA_2_B, false, false", "9, PDFA_3_B, false, false",
            "12, PDFA_4, false, false",
            "4, PDFA_1_B, true, false", "6, PDFA_2_B, true, false", "9, PDFA_3_B, true, false",
            "12, PDFA_4, true, false",
            "4, PDFA_1_B, false, true", "6, PDFA_2_B, false, true", "9, PDFA_3_B, false, true",
            "12, PDFA_4, false, true",
            "4, PDFA_1_B, true, true", "6, PDFA_2_B, true, true", "9, PDFA_3_B, true, true",
            "12, PDFA_4, true, true"})
    void signedDocument(int conformance, PDFAFlavour flavour, boolean visible, boolean append) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = PdfStamper.createSignature(new PdfReader(createPdfA(conformance, 1)), out, null, null,
                append);
        PdfSignatureAppearance appearance = stamper.getSignatureAppearance();
        appearance.setCrypto(privateKey, certificateChain, null, PdfSignatureAppearance.WINCER_SIGNED);
        appearance.setReason("Approval");
        appearance.setLocation("Oslo");
        if (visible) {
            appearance.setVisibleSignature(new Rectangle(100, 100, 300, 200), 1, "signature");
            // the text of the signature is in Helvetica by default, which is not embedded
            appearance.setLayer2Font(new Font(font(BaseFont.WINANSI), 10));
        }
        stamper.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getAcroFields().getSignedFieldNames()).hasSize(1);
        }
        assertCompliant(out.toByteArray(), flavour);
    }

    @ParameterizedTest
    @CsvSource({
            "4, PDFA_1_B, false", "6, PDFA_2_B, false", "9, PDFA_3_B, false", "12, PDFA_4, false",
            "4, PDFA_1_B, true", "6, PDFA_2_B, true", "9, PDFA_3_B, true", "12, PDFA_4, true"})
    void documentsMerged(int conformance, PDFAFlavour flavour, boolean smart) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfCopy copy = smart ? new PdfSmartCopy(document, out) : new PdfCopy(document, out);
            copy.setPDFXConformance(conformance);
            document.addTitle("Merged PDF/A documents");
            document.open();
            setOutputIntent(copy);
            for (int source = 0; source < 2; source++) {
                PdfReader reader = new PdfReader(createPdfA(conformance, 2));
                for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                    copy.addPage(copy.getImportedPage(reader, page));
                }
                copy.freeReader(reader);
            }
            copy.createXmpMetadata();
        }

        assertThat(new PdfReader(out.toByteArray()).getNumberOfPages()).isEqualTo(4);
        assertCompliant(out.toByteArray(), flavour);
    }

    /**
     * Creates a PDF/A document with text in two fonts and a text field on its first page.
     */
    private static byte[] createPdfA(int conformance, int pages) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            document.addTitle("OpenPDF PDF/A test");
            document.addAuthor("OpenPDF");
            document.open();
            setOutputIntent(writer);
            TextField name = new TextField(writer, new Rectangle(100, 700, 300, 720), "name");
            name.setFont(font(BaseFont.WINANSI));
            name.setText("OpenPDF");
            writer.addAnnotation(name.getTextField());
            for (int page = 1; page <= pages; page++) {
                document.add(new Paragraph("Page " + page + ": Grüße, Ελληνικά",
                        new Font(font(BaseFont.IDENTITY_H), 12)));
                document.newPage();
            }
        }
        return out.toByteArray();
    }

    private static void setOutputIntent(PdfWriter writer) throws IOException {
        writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                ICC_Profile.getInstance(ColorSpace.CS_sRGB));
    }

    private static BaseFont font(String encoding) throws IOException {
        return BaseFont.createFont("LiberationSerif-Regular.ttf", encoding, BaseFont.EMBEDDED, false,
                readResource(FONT), null);
    }

    private static void assertCompliant(byte[] pdf, PDFAFlavour flavour) throws Exception {
        assertThat(validate(pdf, flavour)).as("veraPDF %s violations", flavour.getId()).isEmpty();
    }

    private static List<String> validate(byte[] pdf, PDFAFlavour flavour) throws Exception {
        try (GFModelParser parser = GFModelParser.createModelWithFlavour(new ByteArrayInputStream(pdf), flavour)) {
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

    private static byte[] readResource(String name) throws IOException {
        try (InputStream in = VeraPdfStamperConformanceTest.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
