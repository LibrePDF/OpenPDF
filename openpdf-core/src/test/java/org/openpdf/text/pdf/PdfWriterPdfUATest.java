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
    void pdfUA2WritesPdf20AndTheRevision() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en");
        }, "PDF/UA-2");

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary catalog = reader.getCatalog();
            assertThat(reader.getPdfVersion()).isEqualTo("2.0");
            assertThat(catalog.getAsDict(PdfName.MARKINFO).get(PdfName.MARKED)).isEqualTo(PdfBoolean.PDFTRUE);
            assertThat(catalog.getAsDict(PdfName.VIEWERPREFERENCES).get(PdfName.DISPLAYDOCTITLE))
                    .isEqualTo(PdfBoolean.PDFTRUE);

            String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
            assertThat(xmp).contains("<pdfuaid:part>2</pdfuaid:part>").contains("<pdfuaid:rev>2024</pdfuaid:rev>");
        }
    }

    @Test
    void pdfUA2PutsTheDocumentElementInThePdf20Namespace() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en");
        }, "PDF/UA-2");

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary structTreeRoot = reader.getCatalog().getAsDict(PdfName.STRUCTTREEROOT);
            PdfArray namespaces = structTreeRoot.getAsArray(PdfName.NAMESPACES);
            assertThat(namespaces.size()).isEqualTo(1);
            PdfDictionary namespace = namespaces.getAsDict(0);
            assertThat(namespace.getAsName(PdfName.TYPE)).isEqualTo(PdfName.NAMESPACE);
            assertThat(namespace.getAsString(PdfName.NS).toUnicodeString()).isEqualTo(PdfStructureNamespace.PDF_2_0);

            PdfDictionary document = structTreeRoot.getAsArray(PdfName.K).getAsDict(0);
            assertThat(document.getAsName(PdfName.S)).isEqualTo(PdfName.DOCUMENT);
            assertThat(document.getAsDict(PdfName.NS)).isEqualTo(namespace);
            // the paragraph keeps the default namespace of PDF 1.7
            assertThat(document.getAsArray(PdfName.K).getAsDict(0).get(PdfName.NS)).isNull();
        }
    }

    @Test
    void namespaceSetByTheApplicationIsKept() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en");
        }, "PDF/UA-2", treeRoot -> treeRoot.getNamespace("http://example.com/ns"));

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary structTreeRoot = reader.getCatalog().getAsDict(PdfName.STRUCTTREEROOT);
            assertThat(structTreeRoot.getAsArray(PdfName.NAMESPACES).size()).isEqualTo(1);
            PdfDictionary document = structTreeRoot.getAsArray(PdfName.K).getAsDict(0);
            assertThat(document.getAsDict(PdfName.NS).getAsString(PdfName.NS).toUnicodeString())
                    .isEqualTo("http://example.com/ns");
        }
    }

    @Test
    void namespaceOfAnotherStructureTreeIsRejected() throws Exception {
        Document firstDocument = new Document();
        PdfWriter first = PdfWriter.getInstance(firstDocument, new ByteArrayOutputStream());
        first.setTagged();
        firstDocument.open();
        Document secondDocument = new Document();
        PdfWriter second = PdfWriter.getInstance(secondDocument, new ByteArrayOutputStream());
        second.setTagged();
        secondDocument.open();
        PdfStructureElement element = new PdfStructureElement(second.getStructureTreeRoot(), PdfName.DOCUMENT);
        PdfStructureNamespace namespace = first.getStructureTreeRoot().getNamespace(PdfStructureNamespace.PDF_2_0);

        assertThatThrownBy(() -> element.setNamespace(namespace)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pdfUA2CannotBeCombinedWithPdfA() throws Exception {
        PdfWriter pdfAFirst = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());
        pdfAFirst.setPDFXConformance(PdfWriter.PDFA2A);
        PdfWriter pdfUAFirst = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());
        pdfUAFirst.setPDFUAConformance(PdfWriter.PDFUA2);

        assertThatThrownBy(() -> pdfAFirst.setPDFUAConformance(PdfWriter.PDFUA2))
                .isInstanceOf(PdfUAConformanceException.class);
        assertThatThrownBy(() -> pdfUAFirst.setPDFXConformance(PdfWriter.PDFA3A))
                .isInstanceOf(PdfXConformanceException.class);
    }

    @Test
    void pdfUA2CanBeCombinedWithPdfA4() throws Exception {
        byte[] pdfAFirst = createPdf(writer -> {
            writer.setPDFXConformance(PdfWriter.PDFA4);
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en");
        }, "Accessible archive");
        byte[] pdfUAFirst = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setPDFXConformance(PdfWriter.PDFA4);
            writer.setLanguage("en");
        }, "Accessible archive");

        for (byte[] pdf : new byte[][]{pdfAFirst, pdfUAFirst}) {
            try (PdfReader reader = new PdfReader(pdf)) {
                assertThat(reader.getPdfVersion()).isEqualTo("2.0");
                // PDF/A-4 does not need an extension schema for the PDF/UA identification
                String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
                assertThat(xmp).contains("<pdfuaid:part>2</pdfuaid:part>")
                        .contains("<pdfaid:part>4</pdfaid:part>")
                        .contains("<pdfaid:rev>2020</pdfaid:rev>")
                        .doesNotContain("pdfaExtension");
            }
        }
    }

    @Test
    void pdfUA1CannotBeCombinedWithPdfA4() throws Exception {
        PdfWriter pdfAFirst = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());
        pdfAFirst.setPDFXConformance(PdfWriter.PDFA4);
        PdfWriter pdfUAFirst = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());
        pdfUAFirst.setPDFUAConformance(PdfWriter.PDFUA1);

        assertThatThrownBy(() -> pdfAFirst.setPDFUAConformance(PdfWriter.PDFUA1))
                .isInstanceOf(PdfUAConformanceException.class)
                .hasMessageContaining("PDF/A-4");
        assertThatThrownBy(() -> pdfUAFirst.setPDFXConformance(PdfWriter.PDFA4F))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("PDF/A-4");
    }

    @Test
    void pdfUA2AcceptsEncryptionWithoutTheScreenReaderPermission() throws Exception {
        byte[] pdf = createPdf(writer -> {
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en");
            writer.setEncryption(null, "owner".getBytes(StandardCharsets.UTF_8), PdfWriter.ALLOW_PRINTING,
                    PdfWriter.ENCRYPTION_AES_256_V3);
        }, "Title");

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.isEncrypted()).isTrue();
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

        assertThatThrownBy(() -> writer.setPDFUAConformance(3)).isInstanceOf(IllegalArgumentException.class);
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
        return createPdf(setup, title, null);
    }

    private static byte[] createPdf(WriterSetup setup, String title, NamespaceSetup documentNamespace)
            throws Exception {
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
            PdfStructureTreeRoot treeRoot = writer.getStructureTreeRoot();
            PdfStructureElement root = new PdfStructureElement(treeRoot, PdfName.DOCUMENT);
            if (documentNamespace != null) {
                root.setNamespace(documentNamespace.get(treeRoot));
            }
            PdfStructureElement paragraph = new PdfStructureElement(root, PdfName.P);
            cb.beginMarkedContentSequence(paragraph);
            cb.endMarkedContentSequence();
        }
        cb.rectangle(10, 10, 10, 10);
        cb.stroke();
        document.close();
        return out.toByteArray();
    }

    @FunctionalInterface
    private interface NamespaceSetup {

        PdfStructureNamespace get(PdfStructureTreeRoot treeRoot);
    }

    @FunctionalInterface
    private interface WriterSetup {

        WriterSetup NONE = writer -> writer.setLanguage(null);

        void apply(PdfWriter writer) throws Exception;
    }
}
