package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.internal.PdfXConformanceImp;

/**
 * Tests how PDF/A-4 (ISO 19005-4:2020) documents are written. {@code VeraPdfConformanceTest} and
 * {@code VeraPdfFeatureConformanceTest} validate PDF/A-4 documents with veraPDF.
 */
class PdfA4Test {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @FunctionalInterface
    private interface Content {

        void write(Document document, PdfWriter writer) throws Exception;
    }

    @ParameterizedTest
    @ValueSource(ints = {PdfWriter.PDFA4, PdfWriter.PDFA4E, PdfWriter.PDFA4F})
    void conformanceIsPdfA4(int conformance) throws Exception {
        PdfWriter writer = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());
        writer.setPDFXConformance(conformance);

        assertThat(writer.getPDFXConformance()).isEqualTo(conformance);
        assertThat(writer.isPdfA4()).isTrue();
        assertThat(writer.isPdfA()).isTrue();
        assertThat(writer.isPdfA1()).isFalse();
        assertThat(writer.isPdfA2()).isFalse();
        assertThat(writer.isPdfA3()).isFalse();
        assertThat(writer.isPdfX4()).isFalse();

        PdfXConformanceImp imp = new PdfXConformanceImp();
        imp.setPDFXConformance(conformance);
        assertThat(imp.isPdfA4()).isTrue();
        assertThat(imp.isPdfA()).isTrue();
    }

    @Test
    void otherConformanceLevelsAreNotPdfA4() throws Exception {
        PdfWriter writer = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());
        assertThat(writer.isPdfA4()).isFalse();

        writer.setPDFXConformance(PdfWriter.PDFA3B);
        assertThat(writer.isPdfA4()).isFalse();

        writer.setPDFXConformance(PdfWriter.PDFX4);
        assertThat(writer.isPdfA4()).isFalse();
    }

    @Test
    void pdfA4IsWrittenAsPdf20WithoutAnInformationDictionary() throws Exception {
        byte[] pdf = createPdfA4(PdfWriter.PDFA4, (document, writer) -> {
        });

        assertThat(new String(pdf, 0, 8, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-2.0");
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getTrailer().get(PdfName.INFO)).isNull();
            assertThat(reader.getTrailer().getAsArray(PdfName.ID)).isNotNull();
            assertThat(reader.getInfo()).isEmpty();
            assertThat(reader.isEncrypted()).isFalse();

            // the properties of the document are in the XMP metadata, which is created when the document is closed
            String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
            assertThat(xmp).contains("xmlns:pdfaid=\"http://www.aiim.org/pdfa/ns/id/\"")
                    .contains("<pdfaid:part>4</pdfaid:part>")
                    .contains("<pdfaid:rev>2020</pdfaid:rev>")
                    .doesNotContain("pdfaid:conformance")
                    .contains("PDF/A-4 test")
                    .contains("OpenPDF tests")
                    .contains("<pdf:Producer>")
                    .contains("<xmp:CreateDate>");

            PdfDictionary outputIntent = reader.getCatalog().getAsArray(PdfName.OUTPUTINTENTS).getAsDict(0);
            assertThat(outputIntent.getAsName(PdfName.S)).isEqualTo(PdfName.GTS_PDFA1);
            assertThat(outputIntent.get(PdfName.DESTOUTPUTPROFILE)).isNotNull();
        }
    }

    @Test
    void pdfA4eAndPdfA4fHaveAConformanceInTheMetadata() throws Exception {
        assertThat(xmpOf(createPdfA4(PdfWriter.PDFA4E, (document, writer) -> {
        }))).contains("<pdfaid:part>4</pdfaid:part>")
                .contains("<pdfaid:rev>2020</pdfaid:rev>")
                .contains("<pdfaid:conformance>E</pdfaid:conformance>");

        assertThat(xmpOf(createPdfA4(PdfWriter.PDFA4F, (document, writer) -> {
        }))).contains("<pdfaid:part>4</pdfaid:part>")
                .contains("<pdfaid:rev>2020</pdfaid:rev>")
                .contains("<pdfaid:conformance>F</pdfaid:conformance>");
    }

    @Test
    void informationDictionaryOfPdfA4WithPieceInfoHasOnlyTheModificationDate() throws Exception {
        byte[] pdf = createPdfA4(PdfWriter.PDFA4, (document, writer) -> {
            PdfDictionary data = new PdfDictionary();
            data.put(new PdfName("LastModified"), new PdfDate());
            PdfDictionary pieceInfo = new PdfDictionary();
            pieceInfo.put(new PdfName("OpenPDF"), data);
            writer.getExtraCatalog().put(PdfName.PIECEINFO, pieceInfo);
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getCatalog().getAsDict(PdfName.PIECEINFO)).isNotNull();
            PdfDictionary info = reader.getTrailer().getAsDict(PdfName.INFO);
            assertThat(info).isNotNull();
            assertThat(info.getKeys()).containsExactly(PdfName.MODDATE);
            assertThat(info.getAsString(PdfName.MODDATE).toString()).startsWith("D:");
        }
    }

    @Test
    void xmpMetadataSetByTheApplicationIsKept() throws Exception {
        byte[] xmp = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">custom</x:xmpmeta>".getBytes(StandardCharsets.UTF_8);
        byte[] pdf = createPdfA4(PdfWriter.PDFA4, (document, writer) -> writer.setXmpMetadata(xmp));

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getMetadata()).isEqualTo(xmp);
            assertThat(reader.getTrailer().get(PdfName.INFO)).isNull();
        }
    }

    @Test
    void pdfA4AllowsTransparencyLayersAndJavaScript() throws Exception {
        byte[] pdf = createPdfA4(PdfWriter.PDFA4, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            PdfGState gState = new PdfGState();
            gState.setFillOpacity(0.5f);
            cb.setGState(gState);
            PdfLayer layer = new PdfLayer("Layer", writer);
            cb.beginLayer(layer);
            cb.rectangle(100, 400, 200, 100);
            cb.fill();
            cb.endLayer();
            writer.addJavaScript("app.alert('Hello');");
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary catalog = reader.getCatalog();
            assertThat(catalog.getAsDict(PdfName.OCPROPERTIES)).isNotNull();
            assertThat(catalog.getAsDict(PdfName.NAMES).get(PdfName.JAVASCRIPT)).isNotNull();
        }
    }

    @Test
    void pdfA4RejectsAFontThatIsNotEmbedded() {
        assertThatThrownBy(() -> createPdfA4(PdfWriter.PDFA4, (document, writer) -> document.add(
                new Paragraph("Helvetica", new Font(BaseFont.createFont(), 12)))))
                .hasRootCauseInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("Helvetica");
    }

    @Test
    void pdfA4CannotBeSetAfterTheDocumentIsOpen() throws Exception {
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
        document.open();

        assertThatThrownBy(() -> writer.setPDFXConformance(PdfWriter.PDFA4))
                .isInstanceOf(PdfXConformanceException.class);
    }

    private static byte[] createPdfA4(int conformance, Content content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            document.addTitle("PDF/A-4 test");
            document.addCreator("OpenPDF tests");
            document.open();
            writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                    ICC_Profile.getInstance(ColorSpace.CS_sRGB));
            BaseFont font = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.IDENTITY_H,
                    BaseFont.EMBEDDED, true, readResource(FONT), null);
            document.add(new Paragraph("A PDF/A-4 document created by OpenPDF.", new Font(font, 12)));
            content.write(document, writer);
        }
        return out.toByteArray();
    }

    private static String xmpOf(byte[] pdf) throws IOException {
        try (PdfReader reader = new PdfReader(pdf)) {
            return new String(reader.getMetadata(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] readResource(String name) throws IOException {
        try (InputStream in = PdfA4Test.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
