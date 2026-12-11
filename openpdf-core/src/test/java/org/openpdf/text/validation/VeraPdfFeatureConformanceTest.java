package org.openpdf.text.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfAction;
import org.openpdf.text.pdf.PdfAnnotation;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfDate;
import org.openpdf.text.pdf.PdfDestination;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfFileSpecification;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfOutline;
import org.openpdf.text.pdf.PdfPageLabels;
import org.openpdf.text.pdf.PdfShading;
import org.openpdf.text.pdf.PdfShadingPattern;
import org.openpdf.text.pdf.PdfSpotColor;
import org.openpdf.text.pdf.PdfStream;
import org.openpdf.text.pdf.PdfString;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfStructureElement;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.PdfXConformanceException;
import org.openpdf.text.pdf.RadioCheckField;
import org.openpdf.text.pdf.ShadingColor;
import org.openpdf.text.pdf.SpotColor;
import org.openpdf.text.pdf.TextField;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

/**
 * Validates with veraPDF PDF/A documents that use features which {@link VeraPdfConformanceTest} does not cover:
 * the accessible levels, bookmarks, annotations, form fields, colours, shadings, images, fonts, pages and
 * attachments.
 */
class VeraPdfFeatureConformanceTest {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @FunctionalInterface
    private interface Content {

        void write(Document document, PdfWriter writer) throws Exception;
    }

    @ParameterizedTest
    @CsvSource({"3, PDFA_1_A", "5, PDFA_2_A", "8, PDFA_3_A"})
    void accessibleLevelWithTaggedHeadingAndParagraph(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, true, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            writeTaggedText(cb, new PdfStructureElement(root, new PdfName("H1")), font, 18, 790, "Heading");
            writeTaggedText(cb, new PdfStructureElement(root, PdfName.P), font, 12, 760, "A tagged paragraph.");
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void bookmarksOnSeveralPages(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            PdfOutline root = writer.getDirectContent().getRootOutline();
            for (int page = 1; page <= 3; page++) {
                document.add(new Paragraph("Chapter " + page, font));
                PdfOutline chapter = new PdfOutline(root,
                        new PdfDestination(PdfDestination.FITH, 800), "Chapter " + page);
                new PdfOutline(chapter, new PdfDestination(PdfDestination.FIT), "Section " + page + ".1");
                document.newPage();
            }
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void textAnnotation(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            document.add(new Paragraph("A page with a note.", new Font(font(BaseFont.WINANSI), 12)));
            PdfAnnotation note = PdfAnnotation.createText(writer, new Rectangle(100, 600, 120, 620), "Note",
                    "The content of the note.", false, "Comment");
            // PDF/A requires an appearance, which OpenPDF does not draw for a text annotation
            PdfTemplate icon = writer.getDirectContent().createTemplate(20, 20);
            icon.setRGBColorFill(250, 220, 60);
            icon.rectangle(0, 0, 20, 20);
            icon.fill();
            note.setAppearance(PdfAnnotation.APPEARANCE_NORMAL, icon);
            writer.addAnnotation(note);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void formWithTextFieldAndCheckBox(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            document.add(new Paragraph("A form.", new Font(font, 12)));

            TextField name = new TextField(writer, new Rectangle(100, 700, 300, 720), "name");
            name.setFont(font);
            name.setText("OpenPDF");
            writer.addAnnotation(name.getTextField());

            RadioCheckField check = new RadioCheckField(writer, new Rectangle(100, 650, 115, 665), "agree", "Yes");
            // the cross is drawn, and an embedded font replaces ZapfDingbats, which PDF/A does not allow
            check.setCheckType(RadioCheckField.TYPE_CROSS);
            check.setFont(font);
            check.setChecked(true);
            writer.addAnnotation(check.getFullField());
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void spotColourGrayAndAxialShading(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            cb.setColorFill(new SpotColor(new PdfSpotColor("OpenPDF Red", new Color(200, 30, 30)), 0.8f));
            cb.rectangle(100, 600, 200, 100);
            cb.fill();

            cb.setGrayFill(0.4f);
            cb.rectangle(100, 450, 200, 100);
            cb.fill();

            PdfShading shading = PdfShading.simpleAxial(writer, 100, 300, 300, 300, Color.WHITE,
                    new Color(30, 120, 200));
            cb.setColorFill(new ShadingColor(new PdfShadingPattern(shading)));
            cb.rectangle(100, 300, 200, 100);
            cb.fill();
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({
            "4, PDFA_1_B, /imageTest/ImageTest.gif",
            "4, PDFA_1_B, /H.gif",
            "6, PDFA_2_B, /imageTest/ImageTest.gif",
            "6, PDFA_2_B, /imageTest/ImageTest.png",
            "6, PDFA_2_B, /gradient.tiff",
            "6, PDFA_2_B, /H.gif",
            "9, PDFA_3_B, /imageTest/ImageTest.png",
            "9, PDFA_3_B, /gradient.tiff",
            "12, PDFA_4, /imageTest/ImageTest.gif",
            "12, PDFA_4, /imageTest/ImageTest.png",
            "12, PDFA_4, /gradient.tiff"})
    void imageFormats(int conformance, PDFAFlavour flavour, String image) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Image picture = Image.getInstance(readResource(image));
            picture.scaleToFit(300, 300);
            document.add(picture);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void fontsWithDifferentEncodings(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            document.add(new Paragraph("WinAnsi: Grüße, Ærø", new Font(font(BaseFont.WINANSI), 12)));
            document.add(new Paragraph("Identity-H: Ελληνικά, Русский", new Font(font(BaseFont.IDENTITY_H), 12)));
            BaseFont symbol = BaseFont.createFont("symbol.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, false,
                    readResource("/fonts/wine-symbol/symbol.ttf"), null);
            document.add(new Paragraph("abc", new Font(symbol, 12)));
            BaseFont thai = BaseFont.createFont("Sarabun-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, false,
                    readResource("/fonts/Sarabun/Sarabun-Regular.ttf"), null);
            document.add(new Paragraph("ภาษาไทย", new Font(thai, 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void trueTypeFontWithEncodingThatIsNotWinAnsi(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> document.add(
                new Paragraph("Cp1250: Łódź, Příliš", new Font(font(BaseFont.CP1250), 12))));

        assertCompliant(pdf, flavour);
    }

    @Test
    void pdfA1RejectsTrueTypeFontWithEncodingThatIsNotWinAnsi() {
        assertThatThrownBy(() -> createPdfA(PdfWriter.PDFA1B, (document, writer) -> document.add(
                new Paragraph("Cp1250: Łódź", new Font(font(BaseFont.CP1250), 12)))))
                .hasRootCauseInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("IDENTITY_H");
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void pagesWithDifferentSizesRotationAndLabels(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            document.add(new Paragraph("A4 portrait", font));
            document.setPageSize(PageSize.A4.rotate());
            document.newPage();
            document.add(new Paragraph("A4 landscape", font));
            document.setPageSize(PageSize.LETTER);
            document.newPage();
            document.add(new Paragraph("Letter", font));

            PdfPageLabels labels = new PdfPageLabels();
            labels.addPageLabel(1, PdfPageLabels.LOWERCASE_ROMAN_NUMERALS);
            labels.addPageLabel(2, PdfPageLabels.DECIMAL_ARABIC_NUMERALS, "Page ", 1);
            writer.setPageLabels(labels);
        });

        assertCompliant(pdf, flavour);
    }

    @Test
    void pdfA3bWithAttachedXmlFile() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA3B, (document, writer) -> {
            document.add(new Paragraph("A document with an attached file.", new Font(font(BaseFont.WINANSI), 12)));
            PdfDictionary params = new PdfDictionary();
            params.put(PdfName.MODDATE, new PdfDate());
            PdfFileSpecification fs = PdfFileSpecification.fileEmbedded(writer, null, "data.xml",
                    "<data>1</data>".getBytes(StandardCharsets.UTF_8), "application/xml", params,
                    PdfStream.BEST_COMPRESSION);
            fs.setAFRelationship(PdfName.DATA);
            writer.addAssociatedFile("The source data", fs);
        });

        assertCompliant(pdf, PDFAFlavour.PDFA_3_B);
    }

    /**
     * PDF/A-4f allows embedded files of any format and requires at least one.
     */
    @Test
    void pdfA4fWithAttachedXmlFile() throws Exception {
        Content attachedFile = (document, writer) -> {
            document.add(new Paragraph("A document with an attached file.", new Font(font(BaseFont.WINANSI), 12)));
            PdfDictionary params = new PdfDictionary();
            params.put(PdfName.MODDATE, new PdfDate());
            PdfFileSpecification fs = PdfFileSpecification.fileEmbedded(writer, null, "data.xml",
                    "<data>1</data>".getBytes(StandardCharsets.UTF_8), "application/xml", params,
                    PdfStream.BEST_COMPRESSION);
            fs.setAFRelationship(PdfName.DATA);
            writer.addAssociatedFile("The source data", fs);
        };

        assertCompliant(createPdfA(PdfWriter.PDFA4F, attachedFile), PDFAFlavour.PDFA_4_F);
        // an XML file is not PDF/A, which PDF/A-4 without a conformance level requires of embedded files
        assertThat(validate(createPdfA(PdfWriter.PDFA4, attachedFile), PDFAFlavour.PDFA_4))
                .anyMatch(failure -> failure.startsWith("6.9-3:"));
        // PDF/A-4f without an embedded file
        assertThat(validate(createPdfA(PdfWriter.PDFA4F, (document, writer) -> document.add(
                new Paragraph("No attached file.", new Font(font(BaseFont.WINANSI), 12)))), PDFAFlavour.PDFA_4_F))
                .anyMatch(failure -> failure.startsWith("6.9-5:"));
    }

    /**
     * PDF/A-4 only allows a document information dictionary together with a page-piece dictionary in the catalog,
     * and then with the modification date as its only entry.
     */
    @Test
    void pdfA4WithPieceInfo() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA4, (document, writer) -> {
            document.add(new Paragraph("A document with private data.", new Font(font(BaseFont.WINANSI), 12)));
            PdfDictionary data = new PdfDictionary();
            data.put(new PdfName("LastModified"), new PdfDate());
            PdfDictionary pieceInfo = new PdfDictionary();
            pieceInfo.put(new PdfName("OpenPDF"), data);
            writer.getExtraCatalog().put(PdfName.PIECEINFO, pieceInfo);
        });

        assertCompliant(pdf, PDFAFlavour.PDFA_4);
    }

    /**
     * PDF/A-4 allows JavaScript actions, the earlier parts do not.
     */
    @Test
    void pdfA4WithJavaScript() throws Exception {
        byte[] pdf = createPdfA(PdfWriter.PDFA4, (document, writer) -> {
            document.add(new Paragraph("A document with JavaScript.", new Font(font(BaseFont.WINANSI), 12)));
            writer.addJavaScript("hello", PdfAction.javaScript("app.alert('Hello');", writer));
        });

        assertCompliant(pdf, PDFAFlavour.PDFA_4);
    }

    @Test
    void fontThatIsNotEmbeddedIsRejected() {
        assertThatThrownBy(() -> createPdfA(PdfWriter.PDFA2B, (document, writer) -> document.add(
                new Paragraph("Helvetica", new Font(BaseFont.createFont(), 12)))))
                .hasRootCauseInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("Helvetica");
    }

    @Test
    void javaScriptIsRejected() {
        assertThatThrownBy(() -> createPdfA(PdfWriter.PDFA2B, (document, writer) -> writer.addJavaScript(
                PdfAction.javaScript("app.alert('Hello');", writer))))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("JavaScript");
        assertThatThrownBy(() -> createPdfA(PdfWriter.PDFA3B, (document, writer) -> writer.addJavaScript("hello",
                PdfAction.javaScript("app.alert('Hello');", writer))))
                .isInstanceOf(PdfXConformanceException.class);
    }

    private static byte[] createPdfA(int conformance, Content content) throws Exception {
        return createPdfA(conformance, false, content);
    }

    private static byte[] createPdfA(int conformance, boolean tagged, Content content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            if (tagged) {
                writer.setTagged();
                writer.getExtraCatalog().put(PdfName.LANG, new PdfString("en-US"));
            }
            document.addTitle("OpenPDF PDF/A feature test");
            document.addAuthor("OpenPDF");
            document.open();
            writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                    ICC_Profile.getInstance(ColorSpace.CS_sRGB));
            content.write(document, writer);
            writer.createXmpMetadata();
        } catch (Exception | Error e) {
            closeQuietly(document);
            throw e;
        }
        // a conformance exception that is thrown while the last page is written must not be hidden
        document.close();
        return out.toByteArray();
    }

    private static BaseFont font(String encoding) throws IOException {
        return BaseFont.createFont("LiberationSerif-Regular.ttf", encoding, BaseFont.EMBEDDED, false,
                readResource(FONT), null);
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

    private static void closeQuietly(Document document) {
        try {
            document.close();
        } catch (RuntimeException e) {
            // the document is incomplete after a conformance exception
        }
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
        try (InputStream in = VeraPdfFeatureConformanceTest.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
