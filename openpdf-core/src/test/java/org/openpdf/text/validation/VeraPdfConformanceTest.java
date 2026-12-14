package org.openpdf.text.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfAction;
import org.openpdf.text.pdf.PdfAnnotation;
import org.openpdf.text.pdf.PdfBoolean;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfGState;
import org.openpdf.text.pdf.PdfLayer;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfOutline;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfString;
import org.openpdf.text.pdf.PdfStructureElement;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.PdfXConformanceException;
import org.openpdf.text.xml.xmp.DublinCoreSchema;
import org.openpdf.text.xml.xmp.XmpWriter;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

/**
 * Validates PDF documents created by OpenPDF with veraPDF, for several parts and levels of PDF/A and for PDF/UA-1.
 */
class VeraPdfConformanceTest {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @Test
    void pdfA1bWithTextImageTableAndLink() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA1B, false);

        assertCompliant(pdf, PDFAFlavour.PDFA_1_B);
    }

    @Test
    void pdfA2bWithTextImageTableLinkAndTransparency() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA2B, true);

        assertCompliant(pdf, PDFAFlavour.PDFA_2_B);
    }

    @Test
    void pdfA2uWithTextImageTableLinkAndTransparency() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA2U, true);

        assertCompliant(pdf, PDFAFlavour.PDFA_2_U);
    }

    @Test
    void pdfA3bWithTextImageTableLinkAndTransparency() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA3B, true);

        assertCompliant(pdf, PDFAFlavour.PDFA_3_B);
    }

    @Test
    void pdfA3uWithTextImageTableLinkAndTransparency() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA3U, true);

        assertCompliant(pdf, PDFAFlavour.PDFA_3_U);
    }

    @Test
    void pdfA2bWithImageWithAlphaChannelAndLayer() throws Exception {
        byte[] pdf = createPdfAWithAlphaImageAndLayer(PdfWriter.PDFA2B);

        assertCompliant(pdf, PDFAFlavour.PDFA_2_B);
    }

    @Test
    void pdfA3bWithImageWithAlphaChannelAndLayer() throws Exception {
        byte[] pdf = createPdfAWithAlphaImageAndLayer(PdfWriter.PDFA3B);

        assertCompliant(pdf, PDFAFlavour.PDFA_3_B);
    }

    @Test
    void pdfA4WithTextImageTableLinkAndTransparency() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA4, true);

        assertCompliant(pdf, PDFAFlavour.PDFA_4);
        // PDF/A-4 has no conformance level, PDF/A-4e and PDF/A-4f require theirs
        assertThat(validate(pdf, PDFAFlavour.PDFA_4_E)).isNotEmpty();
        assertThat(validate(pdf, PDFAFlavour.PDFA_4_F)).isNotEmpty();
    }

    @Test
    void pdfA4eWithTextImageTableLinkAndTransparency() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA4E, true);

        assertCompliant(pdf, PDFAFlavour.PDFA_4_E);
    }

    @Test
    void pdfA4WithImageWithAlphaChannelAndLayer() throws Exception {
        byte[] pdf = createPdfAWithAlphaImageAndLayer(PdfWriter.PDFA4);

        assertCompliant(pdf, PDFAFlavour.PDFA_4);
    }

    /**
     * PDF/A-4 is based on PDF 2.0 and does not allow a document information dictionary, so a document of an earlier
     * part of PDF/A is not PDF/A-4.
     */
    @Test
    void pdfA2bIsNotPdfA4() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA2B, true);

        assertThat(validate(pdf, PDFAFlavour.PDFA_4))
                .anyMatch(failure -> failure.startsWith("6.1.2-1:"))
                .anyMatch(failure -> failure.startsWith("6.1.3-4:"))
                .anyMatch(failure -> failure.startsWith("6.7.3-2:"));
    }

    /**
     * The XMP metadata of a PDF/A-4 document is created when the document is closed, here together with the
     * identification of PDF/UA-2, which is based on PDF 2.0 as well.
     */
    @Test
    void pdfA4AndPdfUa2WithPdfUAConformance() throws Exception {
        String title = "OpenPDF PDF/A-4 and PDF/UA-2 test";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(PdfWriter.PDFA4);
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en-US");
            document.addTitle(title);
            document.open();
            writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                    ICC_Profile.getInstance(ColorSpace.CS_sRGB));
            writeTaggedContent(writer, title);
        }
        byte[] pdf = out.toByteArray();

        assertCompliant(pdf, PDFAFlavour.PDFA_4);
        assertCompliant(pdf, PDFAFlavour.PDFUA_2);
    }

    @Test
    void pdfAGetsXmpMetadataWhenTheDocumentIsClosed() throws Exception {
        assertCompliant(createPdfAWithoutXmpMetadata(PdfWriter.PDFA1B), PDFAFlavour.PDFA_1_B);
        assertCompliant(createPdfAWithoutXmpMetadata(PdfWriter.PDFA2B), PDFAFlavour.PDFA_2_B);
    }

    @Test
    void pdfA1bStillRejectsTransparency() {
        assertThatThrownBy(() -> createPdfA(PdfWriter.PDFA1B, true))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("Transparency");
    }

    @Test
    void pdfA1bStillRejectsImageWithAlphaChannel() {
        assertThatThrownBy(() -> createPdfAWithAlphaImageAndLayer(PdfWriter.PDFA1B))
                .hasRootCauseInstanceOf(PdfXConformanceException.class);
    }

    @Test
    void pdfUa1WithTaggedHeadingAndParagraph() throws Exception {
        byte[] pdf = createPdfUa();

        assertCompliant(pdf, PDFAFlavour.PDFUA_1);
    }

    @Test
    void pdfUa1WithPdfUAConformance() throws Exception {
        byte[] pdf = createPdfUaWithConformance(PdfWriter.PDFXNONE);

        assertCompliant(pdf, PDFAFlavour.PDFUA_1);
    }

    @Test
    void pdfA2aAndPdfUa1WithPdfUAConformance() throws Exception {
        byte[] pdf = createPdfUaWithConformance(PdfWriter.PDFA2A);

        assertCompliant(pdf, PDFAFlavour.PDFUA_1);
        assertCompliant(pdf, PDFAFlavour.PDFA_2_A);
    }

    @Test
    void pdfA3aAndPdfUa1WithPdfUAConformance() throws Exception {
        byte[] pdf = createPdfUaWithConformance(PdfWriter.PDFA3A);

        assertCompliant(pdf, PDFAFlavour.PDFUA_1);
        assertCompliant(pdf, PDFAFlavour.PDFA_3_A);
    }

    @Test
    void pdfUa2WithPdfUAConformance() throws Exception {
        String title = "OpenPDF PDF/UA-2 test";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en-US");
            document.addTitle(title);
            document.open();
            writeTaggedContent(writer, title);
        }
        byte[] pdf = out.toByteArray();

        assertCompliant(pdf, PDFAFlavour.PDFUA_2);
        // the same document is not PDF/UA-1, which is based on PDF 1.7
        assertThat(validate(pdf, PDFAFlavour.PDFUA_1)).isNotEmpty();
    }

    /**
     * PDF/UA-2 requires that the destinations within the document are structure destinations: a link annotation, a
     * bookmark and the open action go to a named destination of tagged content.
     */
    @Test
    void pdfUa2WithLinkBookmarkAndOpenActionToNamedDestination() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en-US");
            writer.setTabs(PdfName.S);
            document.addTitle("Structure destination");
            document.open();
            writer.setOpenAction("target");

            BaseFont font = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.WINANSI, BaseFont.EMBEDDED,
                    true, readResource(FONT), null);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);

            PdfStructureElement link = new PdfStructureElement(new PdfStructureElement(root, PdfName.P),
                    PdfName.LINK);
            writeTaggedText(cb, link, font, 12, 790, "Go to the target");
            PdfAnnotation annotation = PdfAnnotation.createLink(writer, new Rectangle(72, 785, 200, 802),
                    PdfAnnotation.HIGHLIGHT_INVERT, "target");
            annotation.put(PdfName.CONTENTS, new PdfString("Go to the target"));
            writer.addAnnotation(annotation);
            link.addAnnotation(annotation);

            PdfStructureElement target = new PdfStructureElement(root, PdfName.P);
            cb.beginMarkedContentSequence(target);
            Chunk chunk = new Chunk("The target", new Font(font, 12)).setLocalDestination("target");
            ColumnText column = new ColumnText(cb);
            column.setSimpleColumn(new Phrase(chunk), 72, 400, 500, 500, 14, Element.ALIGN_LEFT);
            column.go();
            cb.endMarkedContentSequence();

            new PdfOutline(writer.getRootOutline(), PdfAction.gotoLocalPage("target", false), "The target");
        }

        assertCompliant(out.toByteArray(), PDFAFlavour.PDFUA_2);
    }

    @Test
    void pdfUa1WithoutPdfUAConformanceIsNotCompliant() throws Exception {
        String title = "Tagged, but not identified as PDF/UA";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPdfVersion(PdfWriter.VERSION_1_7);
            writer.setTagged();
            document.addTitle(title);
            document.open();
            writeTaggedContent(writer, title);
        }

        assertThat(validate(out.toByteArray(), PDFAFlavour.PDFUA_1)).isNotEmpty();
    }

    @Test
    void pdfUa1WithSubsetOfUnicodeFontConforms() throws Exception {
        // The CIDSet of a subset lists only the glyphs that are used, which PDF/UA-1 does not accept
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en-US");
            document.addTitle("Unicode font");
            document.open();
            BaseFont font = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.IDENTITY_H,
                    BaseFont.EMBEDDED, true, readResource(FONT), null);
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            writeTaggedText(writer.getDirectContent(), new PdfStructureElement(root, PdfName.P), font, 12, 790,
                    "Text in a font with the encoding Identity-H: \u00e6\u00f8\u00e5");
        }

        assertCompliant(out.toByteArray(), PDFAFlavour.PDFUA_1);
    }

    private static byte[] createPdfUaWithConformance(int pdfaConformance) throws Exception {
        String title = "OpenPDF PDF/UA test";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(pdfaConformance);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en-US");
            document.addTitle(title);
            document.open();
            if (pdfaConformance != PdfWriter.PDFXNONE) {
                writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                        ICC_Profile.getInstance(ColorSpace.CS_sRGB));
            }

            writeTaggedContent(writer, title);
        }
        return out.toByteArray();
    }

    /**
     * Writes a heading, a paragraph and an image with alternative text as tagged content.
     */
    private static void writeTaggedContent(PdfWriter writer, String title) throws Exception {
        BaseFont font = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.WINANSI, BaseFont.EMBEDDED,
                true, readResource(FONT), null);
        PdfContentByte cb = writer.getDirectContent();
        PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
        writeTaggedText(cb, new PdfStructureElement(root, new PdfName("H1")), font, 18, 790, title);
        writeTaggedText(cb, new PdfStructureElement(root, PdfName.P), font, 12, 760,
                "A tagged document made accessible with PdfWriter.setPDFUAConformance.");

        PdfStructureElement figure = new PdfStructureElement(root, PdfName.FIGURE);
        figure.put(PdfName.ALT, new PdfString("A test image"));
        Image image = Image.getInstance(readResource("/imageTest/ImageTest.jpg"));
        image.scaleToFit(200, 200);
        image.setAbsolutePosition(72, 500);
        cb.beginMarkedContentSequence(figure);
        cb.addImage(image);
        cb.endMarkedContentSequence();
    }

    private static byte[] createPdfA(int conformance, boolean transparency) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            document.addTitle("OpenPDF PDF/A test");
            document.addAuthor("OpenPDF");
            document.addSubject("veraPDF validation");
            document.addKeywords("PDF/A, veraPDF");
            document.addCreator("OpenPDF tests");
            document.open();
            writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                    ICC_Profile.getInstance(ColorSpace.CS_sRGB));

            Font font = new Font(BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.IDENTITY_H,
                    BaseFont.EMBEDDED, true, readResource(FONT), null), 12);
            document.add(new Paragraph("PDF/A document created by OpenPDF: Grüße, Ærø, Ελληνικά.", font));

            Image image = Image.getInstance(readResource("/imageTest/ImageTest.jpg"));
            image.scaleToFit(200, 200);
            document.add(image);

            PdfPTable table = new PdfPTable(2);
            for (String text : new String[]{"Name", "Value", "Conformance", String.valueOf(conformance)}) {
                table.addCell(new PdfPCell(new Phrase(text, font)));
            }
            document.add(table);

            Chunk link = new Chunk("https://github.com/LibrePDF/OpenPDF", font);
            link.setAnchor("https://github.com/LibrePDF/OpenPDF");
            document.add(new Paragraph(link));

            if (transparency) {
                PdfContentByte cb = writer.getDirectContent();
                cb.saveState();
                PdfGState gState = new PdfGState();
                gState.setFillOpacity(0.5f);
                cb.setGState(gState);
                cb.setRGBColorFill(200, 30, 30);
                cb.rectangle(300, 100, 200, 100);
                cb.fill();
                cb.restoreState();
            }
            writer.createXmpMetadata();
        } finally {
            closeQuietly(document);
        }
        return out.toByteArray();
    }

    /**
     * Creates a PDF/A document without a call to {@link PdfWriter#createXmpMetadata()}.
     */
    private static byte[] createPdfAWithoutXmpMetadata(int conformance) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            document.addTitle("OpenPDF PDF/A test");
            document.addAuthor("OpenPDF");
            document.open();
            writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                    ICC_Profile.getInstance(ColorSpace.CS_sRGB));
            Font font = new Font(BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.IDENTITY_H,
                    BaseFont.EMBEDDED, true, readResource(FONT), null), 12);
            document.add(new Paragraph("PDF/A document with XMP metadata that OpenPDF creates.", font));
        }
        return out.toByteArray();
    }

    private static byte[] createPdfAWithAlphaImageAndLayer(int conformance) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            document.addTitle("OpenPDF PDF/A test with an alpha channel and a layer");
            document.open();
            writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                    ICC_Profile.getInstance(ColorSpace.CS_sRGB));

            // a PNG image with an alpha channel is written with an /SMask
            Image image = Image.getInstance(readResource("/GitHub-Mark-32px.png"));
            image.setAbsolutePosition(100, 600);
            PdfContentByte cb = writer.getDirectContent();
            cb.addImage(image);

            PdfLayer layer = new PdfLayer("Background", writer);
            layer.setPrint("Print", true);
            cb.beginLayer(layer);
            cb.setRGBColorFill(30, 120, 200);
            cb.rectangle(100, 400, 200, 100);
            cb.fill();
            cb.endLayer();
            writer.createXmpMetadata();
        } finally {
            closeQuietly(document);
        }
        return out.toByteArray();
    }

    private static byte[] createPdfUa() throws Exception {
        String title = "OpenPDF PDF/UA test";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPdfVersion(PdfWriter.VERSION_1_7);
            writer.setTagged();
            writer.getExtraCatalog().put(PdfName.LANG, new PdfString("en-US"));
            document.addTitle(title);
            document.open();
            writer.addViewerPreference(PdfName.DISPLAYDOCTITLE, PdfBoolean.PDFTRUE);
            writer.setXmpMetadata(pdfUaXmp(title));

            BaseFont font = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.WINANSI, BaseFont.EMBEDDED,
                    true, readResource(FONT), null);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            writeTaggedText(cb, new PdfStructureElement(root, new PdfName("H1")), font, 18, 790, title);
            writeTaggedText(cb, new PdfStructureElement(root, PdfName.P), font, 12, 760,
                    "A tagged document with a heading and a paragraph.");
        }
        return out.toByteArray();
    }

    private static void writeTaggedText(PdfContentByte cb, PdfStructureElement element, BaseFont font, float size,
            float y, String text) {
        cb.beginMarkedContentSequence(element);
        cb.beginText();
        cb.setFontAndSize(font, size);
        cb.setTextMatrix(72, y);
        cb.showText(text);
        cb.endText();
        cb.endMarkedContentSequence();
    }

    private static byte[] pdfUaXmp(String title) throws IOException {
        ByteArrayOutputStream xmp = new ByteArrayOutputStream();
        try (XmpWriter writer = new XmpWriter(xmp)) {
            DublinCoreSchema dc = new DublinCoreSchema();
            dc.addTitle(title);
            writer.addRdfDescription(dc);
            writer.addRdfDescription("xmlns:pdfuaid=\"http://www.aiim.org/pdfua/ns/id/\"",
                    "<pdfuaid:part>1</pdfuaid:part>");
        }
        return xmp.toByteArray();
    }

    private static void closeQuietly(Document document) {
        try {
            document.close();
        } catch (RuntimeException e) {
            // the document is incomplete after a conformance exception
        }
    }

    private static void assertCompliant(byte[] pdf, PDFAFlavour flavour) throws Exception {
        List<String> failures = validate(pdf, flavour);
        assertThat(failures).as("veraPDF %s violations", flavour.getId()).isEmpty();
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
        try (InputStream in = VeraPdfConformanceTest.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
