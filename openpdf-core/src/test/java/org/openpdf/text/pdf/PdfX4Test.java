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
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;

/**
 * Tests PDF/X-4 (ISO 15930-7:2010) output. veraPDF does not validate PDF/X, so the tests check the requirements of
 * the standard in the written file.
 */
class PdfX4Test {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @Test
    void pdfX4DocumentHasTheRequiredStructure() throws Exception {
        byte[] pdf = createPdfX4(true, true);

        assertThat(new String(pdf, 0, 8, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-1.6");
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getInfo())
                    .containsEntry("GTS_PDFXVersion", "PDF/X-4")
                    .containsEntry("Title", "PDF/X-4 test")
                    .containsKey("CreationDate")
                    .containsKey("ModDate");
            assertThat(reader.getTrailer().getAsDict(PdfName.INFO).getAsName(PdfName.TRAPPED))
                    .isEqualTo(new PdfName("False"));
            assertThat(reader.isEncrypted()).isFalse();

            String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
            assertThat(xmp).contains("<pdfxid:GTS_PDFXVersion>PDF/X-4</pdfxid:GTS_PDFXVersion>")
                    .containsPattern("<xmpMM:DocumentID>uuid:[0-9a-f-]{36}</xmpMM:DocumentID>")
                    .contains("<xmpMM:VersionID>1</xmpMM:VersionID>")
                    .contains("<xmpMM:RenditionClass>default</xmpMM:RenditionClass>")
                    .contains("<pdf:Trapped>False</pdf:Trapped>")
                    .contains("<xmp:CreateDate>")
                    .contains("<xmp:ModifyDate>")
                    .contains("<xmp:MetadataDate>")
                    .contains("PDF/X-4 test");

            PdfDictionary outputIntent = reader.getCatalog().getAsArray(PdfName.OUTPUTINTENTS).getAsDict(0);
            assertThat(outputIntent.getAsName(PdfName.S)).isEqualTo(PdfName.GTS_PDFX);
            assertThat(outputIntent.get(PdfName.DESTOUTPUTPROFILE)).isNotNull();

            PdfDictionary page = reader.getPageN(1);
            assertThat(page.get(PdfName.TRIMBOX) != null || page.get(PdfName.ARTBOX) != null).isTrue();
            // transparency and layers are allowed in PDF/X-4
            assertThat(reader.getCatalog().get(PdfName.OCPROPERTIES)).isNotNull();
        }
    }

    @Test
    void metadataThatWasSetIsKept() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(PdfWriter.PDFX4);
            document.open();
            setOutputIntent(writer);
            document.add(new Paragraph("Text", embeddedFont()));
            writer.getInfo().put(PdfName.TRAPPED, new PdfName("True"));
            writer.createXmpMetadata();
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            String xmp = new String(reader.getMetadata(), StandardCharsets.UTF_8);
            assertThat(xmp).contains("<pdf:Trapped>True</pdf:Trapped>")
                    .contains("<pdfxid:GTS_PDFXVersion>PDF/X-4</pdfxid:GTS_PDFXVersion>");
            assertThat(reader.getTrailer().getAsDict(PdfName.INFO).getAsName(PdfName.TRAPPED))
                    .isEqualTo(new PdfName("True"));
        }
    }

    @Test
    void outputIntentWithoutIccProfileIsRejected() {
        assertThatThrownBy(() -> createPdfX4(false, false))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("ICC profile");
    }

    @Test
    void fontThatIsNotEmbeddedIsRejected() {
        assertThatThrownBy(() -> {
            try (Document document = new Document(PageSize.A4)) {
                PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
                writer.setPDFXConformance(PdfWriter.PDFX4);
                document.open();
                setOutputIntent(writer);
                document.add(new Paragraph("Text", new Font(BaseFont.createFont(BaseFont.HELVETICA,
                        BaseFont.WINANSI, BaseFont.NOT_EMBEDDED), 12)));
            }
        }).hasRootCauseInstanceOf(PdfXConformanceException.class);
    }

    @Test
    void pdfX1aStillRejectsTransparency() {
        assertThatThrownBy(() -> {
            try (Document document = new Document(PageSize.A4)) {
                PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
                writer.setPDFXConformance(PdfWriter.PDFX1A2001);
                document.open();
                PdfGState gState = new PdfGState();
                gState.setFillOpacity(0.5f);
                writer.getDirectContent().setGState(gState);
            }
        }).isInstanceOf(PdfXConformanceException.class);
    }

    private static byte[] createPdfX4(boolean withProfile, boolean withTransparencyAndLayer) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(PdfWriter.PDFX4);
            document.addTitle("PDF/X-4 test");
            document.open();
            if (withProfile) {
                setOutputIntent(writer);
            } else {
                writer.setOutputIntents("CGATS TR 001", "SWOP", "http://www.color.org", null, (ICC_Profile) null);
            }
            document.add(new Paragraph("PDF/X-4 document created by OpenPDF", embeddedFont()));
            if (withTransparencyAndLayer) {
                PdfContentByte cb = writer.getDirectContent();
                PdfLayer layer = new PdfLayer("Varnish", writer);
                cb.beginLayer(layer);
                cb.saveState();
                PdfGState gState = new PdfGState();
                gState.setFillOpacity(0.5f);
                gState.setBlendMode(PdfGState.BM_MULTIPLY);
                cb.setGState(gState);
                cb.setCMYKColorFill(0, 255, 255, 0);
                cb.rectangle(100, 400, 200, 100);
                cb.fill();
                cb.restoreState();
                cb.endLayer();
            }
        }
        return out.toByteArray();
    }

    private static void setOutputIntent(PdfWriter writer) throws IOException {
        // a real print job uses the CMYK profile of the printing condition, for example FOGRA39
        writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                ICC_Profile.getInstance(ColorSpace.CS_sRGB));
    }

    private static Font embeddedFont() throws IOException {
        try (InputStream in = PdfX4Test.class.getResourceAsStream(FONT)) {
            assertThat(in).isNotNull();
            return new Font(BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.WINANSI, BaseFont.EMBEDDED,
                    true, in.readAllBytes(), null), 12);
        }
    }
}
