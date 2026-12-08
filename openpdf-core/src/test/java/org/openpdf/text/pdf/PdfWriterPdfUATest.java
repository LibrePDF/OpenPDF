package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;

/**
 * Tests the PDF/UA conformance and the document language of {@link PdfWriter}.
 */
class PdfWriterPdfUATest {

    @Test
    void pdfUA1WritesTheDocumentLevelEntries() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("de-DE");
        }, "Barrierefreies Dokument");

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary catalog = reader.getCatalog();
            assertThat(reader.getPdfVersion()).isEqualTo("1.7");
            assertThat(catalog.getAsString(PdfName.LANG).toUnicodeString()).isEqualTo("de-DE");
            assertThat(catalog.getAsDict(PdfName.MARKINFO).get(PdfName.MARKED)).isEqualTo(PdfBoolean.PDFTRUE);
            assertThat(catalog.getAsDict(PdfName.STRUCTTREEROOT)).isNotNull();
            assertThat(catalog.getAsDict(PdfName.VIEWERPREFERENCES).get(PdfName.DISPLAYDOCTITLE))
                    .isEqualTo(PdfBoolean.PDFTRUE);

            String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
            assertThat(xmp).contains("xmlns:pdfuaid=\"http://www.aiim.org/pdfua/ns/id/\"")
                    .contains("<pdfuaid:part>1</pdfuaid:part>")
                    .contains("Barrierefreies Dokument")
                    .doesNotContain("pdfaExtension");
        }
    }

    @Test
    void pdfUA1WithPdfADescribesThePdfUAIdentificationSchema() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFXConformance(PdfWriter.PDFA2A);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en");
        }, "Accessible archive");

        try (PdfReader reader = new PdfReader(pdf)) {
            String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
            assertThat(xmp).contains("<pdfuaid:part>1</pdfuaid:part>")
                    .contains("<pdfaid:part>2</pdfaid:part>")
                    .contains("<pdfaSchema:namespaceURI>http://www.aiim.org/pdfua/ns/id/</pdfaSchema:namespaceURI>")
                    .contains("<pdfaSchema:prefix>pdfuaid</pdfaSchema:prefix>");
        }
    }

    @Test
    void xmpMetadataSetByTheApplicationIsKept() throws Exception {
        byte[] custom = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"></x:xmpmeta>".getBytes(StandardCharsets.UTF_8);
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en");
            writer.setXmpMetadata(custom);
        }, "Title");

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getMetadata()).isEqualTo(custom);
        }
    }

    @Test
    void languageInTheExtraCatalogIsAccepted() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.getExtraCatalog().put(PdfName.LANG, new PdfString("nb"));
        }, "Tittel");

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getCatalog().getAsString(PdfName.LANG).toUnicodeString()).isEqualTo("nb");
        }
    }

    @Test
    void languageWithoutPdfUA() throws Exception {
        byte[] pdf = createPdf(writer -> writer.setLanguage("fr-FR"), null);

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary catalog = reader.getCatalog();
            assertThat(catalog.getAsString(PdfName.LANG).toUnicodeString()).isEqualTo("fr-FR");
            assertThat(catalog.get(PdfName.MARKINFO)).isNull();
            assertThat(reader.getMetadata()).isNull();
        }
    }

    @Test
    void noLanguageByDefault() throws Exception {
        byte[] pdf = createPdf(WriterSetup.NONE, null);

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getCatalog().get(PdfName.LANG)).isNull();
        }
    }

    @Test
    void blankLanguageIsRejected() throws Exception {
        PdfWriter writer = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());

        assertThatThrownBy(() -> writer.setLanguage(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unsupportedConformanceIsRejected() throws Exception {
        PdfWriter writer = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());

        assertThatThrownBy(() -> writer.setPDFUAConformance(2)).isInstanceOf(IllegalArgumentException.class);
        assertThat(writer.isPdfUA()).isFalse();
    }

    @Test
    void conformanceCannotBeSetAfterOpening() throws Exception {
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
        document.open();

        assertThatThrownBy(() -> writer.setPDFUAConformance(PdfWriter.PDFUA1))
                .isInstanceOf(PdfUAConformanceException.class);
        assertThat(writer.getPDFUAConformance()).isEqualTo(PdfWriter.PDFUANONE);
    }

    @Test
    void documentWithoutTitleIsRejected() {
        assertThatThrownBy(() -> createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en");
        }, null)).isInstanceOf(PdfUAConformanceException.class).hasMessageContaining("title");
    }

    @Test
    void documentWithoutLanguageIsRejected() {
        assertThatThrownBy(() -> createPdf(writer -> writer.setPDFUAConformance(PdfWriter.PDFUA1), "Title"))
                .isInstanceOf(PdfUAConformanceException.class).hasMessageContaining("language");
    }

    @Test
    void encryptionWithoutScreenReadersIsRejected() {
        assertThatThrownBy(() -> createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en");
            writer.setEncryption(null, "owner".getBytes(StandardCharsets.UTF_8), PdfWriter.ALLOW_PRINTING,
                    PdfWriter.ENCRYPTION_AES_128);
        }, "Title")).isInstanceOf(PdfUAConformanceException.class).hasMessageContaining("screen readers");
    }

    @Test
    void encryptionWithScreenReadersIsAccepted() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en");
            writer.setEncryption(null, "owner".getBytes(StandardCharsets.UTF_8),
                    PdfWriter.ALLOW_PRINTING | PdfWriter.ALLOW_SCREENREADERS, PdfWriter.ENCRYPTION_AES_128);
        }, "Title");

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.isEncrypted()).isTrue();
            assertThat(reader.getCatalog().getAsString(PdfName.LANG).toUnicodeString()).isEqualTo("en");
        }
    }

    private static byte[] createPdf(WriterSetup setup, String title) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, out);
        setup.apply(writer);
        if (title != null) {
            document.addTitle(title);
        }
        document.open();
        PdfContentByte cb = writer.getDirectContent();
        if (writer.isTagged()) {
            PdfStructureElement paragraph = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.P);
            cb.beginMarkedContentSequence(paragraph);
            cb.endMarkedContentSequence();
        }
        cb.rectangle(10, 10, 10, 10);
        cb.stroke();
        document.close();
        return out.toByteArray();
    }

    @FunctionalInterface
    private interface WriterSetup {

        WriterSetup NONE = writer -> writer.setLanguage(null);

        void apply(PdfWriter writer) throws Exception;
    }
}
