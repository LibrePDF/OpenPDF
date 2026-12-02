package org.openpdf.text.xml.xmp;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfDate;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfFileSpecification;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStream;
import org.openpdf.text.pdf.PdfWriter;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

/**
 * Tests the PDF/A extension schemas and the Factur-X XMP properties, and validates a Factur-X style PDF/A-3 invoice
 * with veraPDF.
 */
class PdfAExtensionSchemaTest {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";
    private static final byte[] INVOICE_XML = ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<rsm:CrossIndustryInvoice xmlns:rsm=\"urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100\"/>")
            .getBytes(StandardCharsets.UTF_8);

    @Test
    void extensionSchemaDescribesNamespaceAndProperties() {
        PdfAExtensionSchema extension = new PdfAExtensionSchema();
        extension.addSchema(new PdfAExtensionSchema.Schema("Example & Co schema", "urn:example:ns#", "ex",
                List.of(new PdfAExtensionSchema.Property("Size", "Integer", PdfAExtensionSchema.Property.INTERNAL,
                        "The size <in bytes>"))));

        String xml = extension.toString();

        assertThat(extension.getXmlns()).contains("xmlns:pdfaExtension=\"http://www.aiim.org/pdfa/ns/extension/\"");
        assertThat(xml).startsWith("<pdfaExtension:schemas><rdf:Bag><rdf:li rdf:parseType=\"Resource\">")
                .contains("<pdfaSchema:schema>Example &amp; Co schema</pdfaSchema:schema>")
                .contains("<pdfaSchema:namespaceURI>urn:example:ns#</pdfaSchema:namespaceURI>")
                .contains("<pdfaSchema:prefix>ex</pdfaSchema:prefix>")
                .contains("<pdfaProperty:name>Size</pdfaProperty:name>")
                .contains("<pdfaProperty:valueType>Integer</pdfaProperty:valueType>")
                .contains("<pdfaProperty:category>internal</pdfaProperty:category>")
                .contains("<pdfaProperty:description>The size &lt;in bytes&gt;</pdfaProperty:description>");
    }

    @Test
    void sameNamespaceIsDescribedOnce() {
        PdfAExtensionSchema extension = new PdfAExtensionSchema();
        FacturXSchema fx = new FacturXSchema();
        extension.addSchema(fx.getPdfAExtensionSchema());
        extension.addSchema(fx.getPdfAExtensionSchema());

        assertThat(extension.getSchemas()).hasSize(1);
    }

    @Test
    void facturXSchemaHasDefaultsAndNamespace() {
        FacturXSchema fx = new FacturXSchema();
        fx.setDocumentFileName(FacturXSchema.FACTUR_X_FILE_NAME);
        fx.setConformanceLevel(FacturXSchema.EN_16931);

        assertThat(fx.getXmlns()).isEqualTo("xmlns:fx=\"" + FacturXSchema.FACTUR_X_NAMESPACE_URI + "\"");
        assertThat(fx.toString()).contains("<fx:DocumentType>INVOICE</fx:DocumentType>")
                .contains("<fx:Version>1.0</fx:Version>")
                .contains("<fx:DocumentFileName>factur-x.xml</fx:DocumentFileName>")
                .contains("<fx:ConformanceLevel>EN 16931</fx:ConformanceLevel>");
        assertThat(new FacturXSchema(FacturXSchema.ZUGFERD_2P0_NAMESPACE_URI).getPdfAExtensionSchema()
                .namespaceUri()).isEqualTo(FacturXSchema.ZUGFERD_2P0_NAMESPACE_URI);
    }

    @Test
    void facturXInvoiceIsPdfA3Compliant() throws Exception {
        byte[] pdf = createFacturXInvoice();

        try (PdfReader reader = new PdfReader(pdf)) {
            String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
            assertThat(xmp).contains("<pdfaid:part>3</pdfaid:part>")
                    .contains("<fx:ConformanceLevel>EN 16931</fx:ConformanceLevel>")
                    .contains("<pdfaSchema:namespaceURI>" + FacturXSchema.FACTUR_X_NAMESPACE_URI);
        }
        assertThat(validate(pdf, PDFAFlavour.PDFA_3_B)).as("veraPDF PDF/A-3b violations").isEmpty();
    }

    private static byte[] createFacturXInvoice() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(PdfWriter.PDFA3B);
            document.addTitle("Invoice 2026-001");
            document.addAuthor("OpenPDF");
            document.open();
            writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                    ICC_Profile.getInstance(ColorSpace.CS_sRGB));

            BaseFont baseFont = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.WINANSI,
                    BaseFont.EMBEDDED, true, readResource(FONT), null);
            document.add(new Paragraph("Invoice 2026-001", new Font(baseFont, 14)));

            PdfDictionary params = new PdfDictionary();
            params.put(PdfName.MODDATE, new PdfDate());
            PdfFileSpecification fs = PdfFileSpecification.fileEmbedded(writer, null,
                    FacturXSchema.FACTUR_X_FILE_NAME, INVOICE_XML, "text/xml", params, PdfStream.BEST_COMPRESSION);
            fs.setAFRelationship(PdfName.ALTERNATIVE);
            writer.addAssociatedFile("Factur-X invoice", fs);

            FacturXSchema fx = new FacturXSchema();
            fx.setDocumentFileName(FacturXSchema.FACTUR_X_FILE_NAME);
            fx.setConformanceLevel(FacturXSchema.EN_16931);
            writer.addXmpSchema(fx, fx.getPdfAExtensionSchema());
            writer.createXmpMetadata();
        }
        return out.toByteArray();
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
        try (InputStream in = PdfAExtensionSchemaTest.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
