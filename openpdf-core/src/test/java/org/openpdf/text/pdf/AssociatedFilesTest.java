package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;

/**
 * Tests associated files (PDF 2.0, ISO 32000-2, 14.13, and PDF/A-3).
 */
class AssociatedFilesTest {

    private static final byte[] INVOICE_XML = "<Invoice/>".getBytes(StandardCharsets.UTF_8);
    private static final PdfName XML = new PdfName("application/xml");

    @Test
    void fileIsAssociatedWithTheDocument() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPdfVersion(PdfWriter.VERSION_2_0);
            document.open();
            document.add(new Paragraph("Invoice"));
            PdfFileSpecification fs = invoiceXml(writer, PdfName.DATA);
            writer.addAssociatedFile("Invoice data", fs);
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfArray associatedFiles = reader.getCatalog().getAsArray(PdfName.AF);
            assertThat(associatedFiles.size()).isEqualTo(1);
            PdfDictionary fs = associatedFiles.getAsDict(0);
            assertThat(fs.getAsName(PdfName.AFRELATIONSHIP)).isEqualTo(PdfName.DATA);
            assertThat(fs.getAsString(PdfName.UF).toUnicodeString()).isEqualTo("invoice.xml");

            PRStream embedded = (PRStream) PdfReader.getPdfObject(fs.getAsDict(PdfName.EF).get(PdfName.F));
            assertThat(embedded.getAsName(PdfName.SUBTYPE)).isEqualTo(XML);
            assertThat(PdfReader.getStreamBytes(embedded)).isEqualTo(INVOICE_XML);

            // the same file specification is also listed in the embedded files of the document
            int fsNumber = ((PRIndirectReference) associatedFiles.getPdfObject(0)).getNumber();
            PdfDictionary names = reader.getCatalog().getAsDict(PdfName.NAMES);
            Map<String, PdfObject> embeddedFiles = PdfNameTree.readTree(names.getAsDict(PdfName.EMBEDDEDFILES));
            assertThat(embeddedFiles.values())
                    .anyMatch(ref -> ((PRIndirectReference) ref).getNumber() == fsNumber);
        }
    }

    @Test
    void fileIsAssociatedWithTheCurrentPageOnly() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph("Page 1"));
            writer.addPageAssociatedFile(invoiceXml(writer, PdfName.SOURCE));
            document.newPage();
            document.add(new Paragraph("Page 2"));
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfArray page1Files = reader.getPageN(1).getAsArray(PdfName.AF);
            assertThat(page1Files.size()).isEqualTo(1);
            assertThat(page1Files.getAsDict(0).getAsName(PdfName.AFRELATIONSHIP)).isEqualTo(PdfName.SOURCE);
            assertThat(reader.getPageN(2).get(PdfName.AF)).isNull();
            assertThat(reader.getCatalog().get(PdfName.AF)).isNull();
        }
    }

    @Test
    void fileIsAssociatedWithAnAnnotation() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph("Annotated"));
            PdfAnnotation annotation = PdfAnnotation.createText(writer, new Rectangle(50, 700, 70, 720),
                    "Note", "A note with a source file", false, "Comment");
            invoiceXml(writer, PdfName.SUPPLEMENT).associateWith(annotation);
            writer.addAnnotation(annotation);
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary annotation = reader.getPageN(1).getAsArray(PdfName.ANNOTS).getAsDict(0);
            PdfArray associatedFiles = annotation.getAsArray(PdfName.AF);
            assertThat(associatedFiles.getAsDict(0).getAsName(PdfName.AFRELATIONSHIP))
                    .isEqualTo(PdfName.SUPPLEMENT);
        }
    }

    @Test
    void relationshipCannotChangeAfterTheFileSpecificationIsWritten() throws Exception {
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
            document.open();
            document.add(new Paragraph("Text"));
            PdfFileSpecification fs = invoiceXml(writer, PdfName.DATA);
            assertThat(fs.getAFRelationship()).isEqualTo(PdfName.DATA);
            writer.addAssociatedFile(null, fs);

            assertThatThrownBy(() -> fs.setAFRelationship(PdfName.SOURCE))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void stamperAssociatesFilesAndKeepsExistingOnes() throws Exception {
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, original);
            document.open();
            document.add(new Paragraph("Original"));
            writer.addAssociatedFile("Original data", invoiceXml(writer, PdfName.DATA));
        }

        ByteArrayOutputStream changed = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(original.toByteArray())) {
            PdfStamper stamper = new PdfStamper(reader, changed, null, true);
            stamper.addAssociatedFile("Schema", invoiceXml(stamper.getWriter(), PdfName.SCHEMA));
            stamper.addAssociatedFile(invoiceXml(stamper.getWriter(), PdfName.ALTERNATIVE), 1);
            stamper.close();
        }

        try (PdfReader reader = new PdfReader(changed.toByteArray())) {
            PdfArray documentFiles = reader.getCatalog().getAsArray(PdfName.AF);
            assertThat(documentFiles.size()).isEqualTo(2);
            assertThat(documentFiles.getAsDict(0).getAsName(PdfName.AFRELATIONSHIP)).isEqualTo(PdfName.DATA);
            assertThat(documentFiles.getAsDict(1).getAsName(PdfName.AFRELATIONSHIP)).isEqualTo(PdfName.SCHEMA);

            PdfArray pageFiles = reader.getPageN(1).getAsArray(PdfName.AF);
            assertThat(pageFiles.getAsDict(0).getAsName(PdfName.AFRELATIONSHIP)).isEqualTo(PdfName.ALTERNATIVE);

            PdfDictionary names = reader.getCatalog().getAsDict(PdfName.NAMES);
            assertThat(PdfNameTree.readTree(names.getAsDict(PdfName.EMBEDDEDFILES))).hasSize(2);
        }
    }

    @Test
    void stamperRejectsAPageThatDoesNotExist() throws Exception {
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter.getInstance(document, original);
            document.open();
            document.add(new Paragraph("One page"));
        }

        try (PdfReader reader = new PdfReader(original.toByteArray())) {
            PdfStamper stamper = new PdfStamper(reader, new ByteArrayOutputStream());
            PdfFileSpecification fs = invoiceXml(stamper.getWriter(), PdfName.DATA);

            assertThatThrownBy(() -> stamper.addAssociatedFile(fs, 2))
                    .isInstanceOf(IllegalArgumentException.class);
            stamper.close();
        }
    }

    private static PdfFileSpecification invoiceXml(PdfWriter writer, PdfName relationship) throws IOException {
        PdfFileSpecification fs = PdfFileSpecification.fileEmbedded(writer, null, "invoice.xml", INVOICE_XML,
                "application/xml", null, PdfStream.BEST_COMPRESSION);
        fs.setAFRelationship(relationship);
        return fs;
    }
}
