package org.openpdf.arlington;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Chapter;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.Barcode128;
import org.openpdf.text.pdf.BarcodePDF417;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.CMYKColor;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfAction;
import org.openpdf.text.pdf.PdfAnnotation;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfCopy;
import org.openpdf.text.pdf.PdfDate;
import org.openpdf.text.pdf.PdfDestination;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfFileSpecification;
import org.openpdf.text.pdf.PdfFormField;
import org.openpdf.text.pdf.PdfGState;
import org.openpdf.text.pdf.PdfLayer;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfOutline;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageLabels;
import org.openpdf.text.pdf.PdfPatternPainter;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfShading;
import org.openpdf.text.pdf.PdfShadingPattern;
import org.openpdf.text.pdf.PdfSpotColor;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.PdfStream;
import org.openpdf.text.pdf.PdfString;
import org.openpdf.text.pdf.PdfStructureElement;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfTransition;
import org.openpdf.text.pdf.PdfTransparencyGroup;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.PushbuttonField;
import org.openpdf.text.pdf.RadioCheckField;
import org.openpdf.text.pdf.ShadingColor;
import org.openpdf.text.pdf.SpotColor;
import org.openpdf.text.pdf.TextField;
import org.openpdf.text.pdf.Type3Font;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

/**
 * Validates PDF files created by OpenPDF against the Arlington PDF Model with veraPDF. The Arlington PDF Model of the
 * PDF Association describes every dictionary, array and stream of ISO 32000, with the keys they can have, the types
 * and the values of the keys, and the PDF version that introduced or deprecated them. Where the tests for PDF/A and
 * PDF/UA validate against the rules of these standards, these tests validate the objects of a document against the
 * PDF specification itself, for the PDF version the document is written with.
 * <p>
 * A key that PDF 2.0 deprecates is not reported as a failure: such a key is still allowed. The last tests of this
 * class assert the rules that veraPDF reports for objects that OpenPDF does not write as the model requires.
 */
class ArlingtonModelConformanceTest {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @FunctionalInterface
    private interface Setup {

        void apply(PdfWriter writer) throws Exception;
    }

    @FunctionalInterface
    private interface Content {

        void write(Document document, PdfWriter writer) throws Exception;
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7",
            "2.0, ARLINGTON2_0"})
    void standardFonts(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            document.add(new Paragraph("Helvetica"));
            document.add(new Paragraph("Courier bold", new Font(Font.COURIER, 12, Font.BOLD)));
            document.add(new Paragraph("Times italic", new Font(Font.TIMES_ROMAN, 12, Font.ITALIC)));
            document.add(new Paragraph("abc", new Font(Font.SYMBOL, 12)));
            document.add(new Paragraph("abc", new Font(Font.ZAPFDINGBATS, 12)));
        });

        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7",
            "2.0, ARLINGTON2_0"})
    void embeddedFontsAndType3Font(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            document.add(new Paragraph("WinAnsi: Grüße", new Font(font(BaseFont.WINANSI), 12)));
            document.add(new Paragraph("Identity-H: Ελληνικά", new Font(font(BaseFont.IDENTITY_H), 12)));
            Type3Font shapes = new Type3Font(writer, false);
            PdfContentByte square = shapes.defineGlyph('a', 1000, 0, 0, 750, 750);
            square.rectangle(0, 0, 750, 750);
            square.fill();
            document.add(new Paragraph("aaa", new Font(shapes, 12)));
        });

        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7",
            "2.0, ARLINGTON2_0"})
    void chaptersTablesImagesAndBarcodes(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            Chapter chapter = new Chapter(new Paragraph("Chapter", font), 1);
            chapter.addSection(new Paragraph("Section", font)).add(new Paragraph("Text of the section.", font));
            document.add(chapter);

            PdfPTable table = new PdfPTable(2);
            PdfPCell header = new PdfPCell(new Phrase("Header", font));
            header.setColspan(2);
            header.setBackgroundColor(new Color(220, 230, 240));
            table.addCell(header);
            table.addCell(new Phrase("Name", font));
            table.addCell(new Phrase("Value", font));
            document.add(table);

            for (String name : new String[]{"/imageTest/ImageTest.jpg", "/imageTest/ImageTest.png",
                    "/imageTest/ImageTest.gif", "/GitHub-Mark-32px.png"}) {
                Image image = Image.getInstance(readResource(name));
                image.scaleToFit(80, 80);
                document.add(image);
            }

            Barcode128 code128 = new Barcode128();
            code128.setCode("OpenPDF 128");
            document.add(code128.createImageWithBarcode(writer.getDirectContent(), null, null));
            BarcodePDF417 pdf417 = new BarcodePDF417();
            pdf417.setText("OpenPDF PDF417");
            document.add(pdf417.getImage());
        });

        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7",
            "2.0, ARLINGTON2_0"})
    void linksDestinationsAndBookmarks(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            Chunk link = new Chunk("https://github.com/LibrePDF/OpenPDF", font);
            link.setAnchor("https://github.com/LibrePDF/OpenPDF");
            document.add(new Paragraph(link));
            document.add(new Paragraph(new Chunk("To the destination", font).setLocalGoto("destination")));
            document.add(new Paragraph(new Chunk("To another document", font).setRemoteGoto("other.pdf", 1)));
            document.newPage();
            document.add(new Paragraph(new Chunk("The destination", font).setLocalDestination("destination")));

            PdfOutline first = new PdfOutline(writer.getRootOutline(), new PdfDestination(PdfDestination.FIT),
                    "The second page");
            new PdfOutline(first, new PdfAction("https://github.com/LibrePDF/OpenPDF"), "OpenPDF");
            writer.setOpenAction(PdfAction.gotoLocalPage(1, new PdfDestination(PdfDestination.FITH, 800), writer));
            writer.addJavaScript("hello", PdfAction.javaScript("app.alert('Hello');", writer));
        });

        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7",
            "2.0, ARLINGTON2_0"})
    void coloursPatternsShadingsAndTransparency(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            PdfGState gState = new PdfGState();
            gState.setFillOpacity(0.5f);
            gState.setStrokeOpacity(0.5f);
            gState.setBlendMode(PdfGState.BM_MULTIPLY);
            cb.saveState();
            cb.setGState(gState);
            cb.setRGBColorFill(200, 30, 30);
            cb.rectangle(72, 700, 60, 60);
            cb.fill();
            cb.restoreState();

            cb.setCMYKColorFill(10, 20, 30, 40);
            cb.setGrayStroke(0.5f);
            cb.rectangle(150, 700, 60, 60);
            cb.fillStroke();
            cb.setColorFill(new SpotColor(new PdfSpotColor("OpenPDF Spot", new CMYKColor(0.1f, 0.2f, 0.3f, 0.4f)),
                    0.8f));
            cb.rectangle(230, 700, 60, 60);
            cb.fill();

            cb.setColorFill(new ShadingColor(new PdfShadingPattern(
                    PdfShading.simpleAxial(writer, 72, 600, 132, 600, Color.WHITE, Color.BLUE))));
            cb.rectangle(72, 600, 60, 60);
            cb.fill();
            cb.paintShading(PdfShading.simpleRadial(writer, 180, 630, 0, 180, 630, 30, Color.YELLOW, Color.RED));

            PdfPatternPainter coloured = cb.createPattern(10, 10);
            coloured.setRGBColorFill(30, 120, 200);
            coloured.rectangle(0, 0, 5, 5);
            coloured.fill();
            cb.setPatternFill(coloured);
            cb.rectangle(230, 600, 60, 60);
            cb.fill();
            PdfPatternPainter uncoloured = cb.createPattern(10, 10, null);
            uncoloured.rectangle(0, 0, 5, 5);
            uncoloured.fill();
            cb.setPatternFill(uncoloured, new Color(30, 150, 60));
            cb.rectangle(310, 600, 60, 60);
            cb.fill();

            PdfTemplate group = cb.createTemplate(60, 60);
            PdfTransparencyGroup transparencyGroup = new PdfTransparencyGroup();
            transparencyGroup.setIsolated(true);
            group.setGroup(transparencyGroup);
            group.setRGBColorFill(30, 150, 60);
            group.circle(30, 30, 25);
            group.fill();
            cb.addTemplate(group, 72, 500);
        });

        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7",
            "2.0, ARLINGTON2_0"})
    void documentInformationAndXmpMetadata(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            document.addAuthor("OpenPDF");
            document.addSubject("The subject");
            document.addKeywords("first keyword, second keyword");
            document.addCreator("OpenPDF tests");
            document.addCreationDate();
            document.addHeader("Department", "Archive");
            document.add(new Paragraph("A document with metadata.", new Font(font(BaseFont.WINANSI), 12)));
            writer.createXmpMetadata();
        });

        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7",
            "2.0, ARLINGTON2_0"})
    void taggedContent(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, writer -> {
            writer.setTagged();
            writer.getExtraCatalog().put(PdfName.LANG, new PdfString("en-US"));
        }, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            writeTaggedText(cb, new PdfStructureElement(root, new PdfName("H1")), font, 18, 790, "Heading");
            writeTaggedText(cb, new PdfStructureElement(root, PdfName.P), font, 12, 760, "A tagged paragraph.");
            PdfStructureElement table = new PdfStructureElement(root, PdfName.TABLE);
            PdfStructureElement row = new PdfStructureElement(table, PdfName.TABLEROW);
            writeTaggedText(cb, new PdfStructureElement(row, PdfName.TH), font, 12, 730, "Header cell");
            writeTaggedText(cb, new PdfStructureElement(row, PdfName.TD), font, 12, 710, "Data cell");

            PdfStructureElement figure = new PdfStructureElement(root, PdfName.FIGURE);
            figure.put(PdfName.ALT, new PdfString("A test image"));
            Image image = Image.getInstance(readResource("/imageTest/ImageTest.jpg"));
            image.scaleToFit(100, 100);
            image.setAbsolutePosition(72, 500);
            cb.beginMarkedContentSequence(figure);
            cb.addImage(image);
            cb.endMarkedContentSequence();
        });

        assertConforms(pdf, flavour);
    }

    /**
     * Optional content, object streams and cross-reference streams are features of PDF 1.5.
     */
    @ParameterizedTest
    @CsvSource({"1.5, ARLINGTON1_5", "1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7", "2.0, ARLINGTON2_0"})
    void layersAndFullCompression(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, PdfWriter::setFullCompression, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            PdfLayer english = new PdfLayer("English", writer);
            PdfLayer norwegian = new PdfLayer("Norwegian", writer);
            norwegian.setOn(false);
            english.setPrint("Print", true);
            english.setLanguage("en", true);
            PdfLayer languages = PdfLayer.createTitle("Languages", writer);
            languages.addChild(english);
            languages.addChild(norwegian);
            ArrayList<PdfLayer> group = new ArrayList<>();
            group.add(english);
            group.add(norwegian);
            writer.addOCGRadioGroup(group);
            Font font = new Font(font(BaseFont.WINANSI), 12);
            cb.beginLayer(english);
            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase("Hello", font), 72, 700, 0);
            cb.endLayer();
            cb.beginLayer(norwegian);
            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase("Hei", font), 72, 700, 0);
            cb.endLayer();
        });

        assertThat(new PdfReader(pdf).isNewXrefType()).isTrue();
        assertConforms(pdf, flavour);
    }

    /**
     * The user unit and the print scaling of the viewer preferences are features of PDF 1.6.
     */
    @ParameterizedTest
    @CsvSource({"1.6, ARLINGTON1_6", "1.7, ARLINGTON1_7", "2.0, ARLINGTON2_0"})
    void pageBoxesLabelsTransitionsAndViewerPreferences(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            writer.setBoxSize("crop", new Rectangle(10, 10, 585, 832));
            writer.setBoxSize("trim", new Rectangle(20, 20, 575, 822));
            writer.setViewerPreferences(PdfWriter.PageLayoutTwoColumnLeft | PdfWriter.PageModeUseOutlines
                    | PdfWriter.FitWindow | PdfWriter.DisplayDocTitle | PdfWriter.HideToolbar);
            writer.addViewerPreference(PdfName.PRINTSCALING, PdfName.NONE);
            PdfPageLabels labels = new PdfPageLabels();
            labels.addPageLabel(1, PdfPageLabels.LOWERCASE_ROMAN_NUMERALS);
            labels.addPageLabel(2, PdfPageLabels.DECIMAL_ARABIC_NUMERALS, "Page ", 1);
            writer.setPageLabels(labels);
            writer.setTransition(new PdfTransition(PdfTransition.DISSOLVE));
            writer.setDuration(3);
            writer.setUserunit(2);
            document.add(new Paragraph("A page with boxes.", font));
            document.setPageSize(PageSize.A4.rotate());
            document.newPage();
            writer.setThumbnail(Image.getInstance(readResource("/imageTest/ImageTest.jpg")));
            document.add(new Paragraph("A landscape page with a thumbnail.", font));
        });

        assertConforms(pdf, flavour);
    }

    /**
     * A file that is associated with the document is a feature of PDF 2.0.
     */
    @ParameterizedTest
    @CsvSource({"1.7, ARLINGTON1_7, false", "2.0, ARLINGTON2_0, false", "2.0, ARLINGTON2_0, true"})
    void embeddedFile(String version, PDFAFlavour flavour, boolean associated) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            document.add(new Paragraph("A document with an attached file.", new Font(font(BaseFont.WINANSI), 12)));
            PdfDictionary params = new PdfDictionary();
            params.put(PdfName.MODDATE, new PdfDate());
            PdfFileSpecification fs = PdfFileSpecification.fileEmbedded(writer, null, "data.xml",
                    "<data>1</data>".getBytes(StandardCharsets.UTF_8), "application/xml", params,
                    PdfStream.BEST_COMPRESSION);
            if (associated) {
                fs.setAFRelationship(PdfName.DATA);
                writer.addAssociatedFile("The source data", fs);
            } else {
                writer.addFileAttachment("The source data", fs);
            }
        });

        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4, 1", "1.6, ARLINGTON1_6, 2", "1.7, ARLINGTON1_7, 2"})
    void encryptedDocument(String version, PDFAFlavour flavour, int encryption) throws Exception {
        byte[] pdf = createPdf(version, writer -> writer.setEncryption(null,
                        "owner".getBytes(StandardCharsets.ISO_8859_1), PdfWriter.ALLOW_PRINTING, encryption),
                (document, writer) -> document.add(new Paragraph("Encrypted.", new Font(font(BaseFont.WINANSI), 12))));

        assertThat(new PdfReader(pdf, "owner".getBytes(StandardCharsets.ISO_8859_1)).isEncrypted()).isTrue();
        assertConforms(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({
            "1.4, ARLINGTON1_4, false", "1.7, ARLINGTON1_7, false", "2.0, ARLINGTON2_0, false",
            "1.4, ARLINGTON1_4, true", "1.7, ARLINGTON1_7, true", "2.0, ARLINGTON2_0, true"})
    void documentChangedWithPdfStamper(String version, PDFAFlavour flavour, boolean append) throws Exception {
        byte[] original = createPdf(version, (document, writer) -> document.add(
                new Paragraph("The original content.", new Font(font(BaseFont.IDENTITY_H), 12))));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(new PdfReader(original), out, null, append);
        ColumnText.showTextAligned(stamper.getOverContent(1), Element.ALIGN_LEFT,
                new Phrase("Added content.", new Font(font(BaseFont.WINANSI), 12)), 72, 100, 0);
        stamper.close();

        assertConforms(out.toByteArray(), flavour);
    }

    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.7, ARLINGTON1_7", "2.0, ARLINGTON2_0"})
    void documentsMergedWithPdfCopy(String version, PDFAFlavour flavour) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfCopy copy = new PdfCopy(document, out);
            copy.setPdfVersion(version);
            document.open();
            for (String text : new String[]{"The first document.", "The second document."}) {
                PdfReader reader = new PdfReader(createPdf(version, (source, writer) -> source.add(
                        new Paragraph(text, new Font(font(BaseFont.IDENTITY_H), 12)))));
                copy.addPage(copy.getImportedPage(reader, 1));
                copy.freeReader(reader);
            }
        }

        assertConforms(out.toByteArray(), flavour);
    }

    /**
     * The objects that PDF/A and PDF/UA add to a document, such as the output intent, the XMP metadata and the
     * structure tree, are as the model describes them.
     */
    @ParameterizedTest
    @CsvSource({
            "6, 0, ARLINGTON1_7", "9, 0, ARLINGTON1_7", "0, 1, ARLINGTON1_7", "5, 1, ARLINGTON1_7",
            "12, 0, ARLINGTON2_0", "0, 2, ARLINGTON2_0", "12, 2, ARLINGTON2_0"})
    void pdfAAndPdfUaDocuments(int pdfA, int pdfUa, PDFAFlavour flavour) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(pdfA);
            if (pdfUa != PdfWriter.PDFUANONE) {
                writer.setPDFUAConformance(pdfUa);
                writer.setLanguage("en-US");
            }
            document.addTitle("OpenPDF PDF/A and PDF/UA");
            document.open();
            if (pdfA != PdfWriter.PDFXNONE) {
                writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                        ICC_Profile.getInstance(ColorSpace.CS_sRGB));
            }
            BaseFont font = font(BaseFont.WINANSI);
            if (pdfUa != PdfWriter.PDFUANONE) {
                PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
                writeTaggedText(writer.getDirectContent(), new PdfStructureElement(root, PdfName.P), font, 12, 760,
                        "A tagged paragraph.");
            } else {
                document.add(new Paragraph("A paragraph.", new Font(font, 12)));
            }
        }

        assertConforms(out.toByteArray(), flavour);
    }

    /**
     * OpenPDF writes the resources of the appearance of a form field as a {@code DR} entry of the field, which the
     * model has for the interactive form only, and a radio button group has no default appearance.
     */
    @ParameterizedTest
    @CsvSource({"1.4, ARLINGTON1_4", "1.7, ARLINGTON1_7", "2.0, ARLINGTON2_0"})
    void formFieldsAreReported(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            document.add(new Paragraph("A form.", new Font(font, 12)));
            TextField name = new TextField(writer, new Rectangle(100, 700, 300, 720), "name");
            name.setFont(font);
            name.setText("OpenPDF");
            writer.addAnnotation(name.getTextField());

            TextField combo = new TextField(writer, new Rectangle(100, 660, 300, 680), "combo");
            combo.setFont(font);
            combo.setChoices(new String[]{"First", "Second"});
            combo.setChoiceSelection(0);
            writer.addAnnotation(combo.getComboField());

            RadioCheckField check = new RadioCheckField(writer, new Rectangle(100, 620, 115, 635), "check", "Yes");
            check.setChecked(true);
            writer.addAnnotation(check.getFullField());

            RadioCheckField one = new RadioCheckField(writer, new Rectangle(100, 580, 115, 595), "radio", "one");
            one.setChecked(true);
            PdfFormField group = one.getRadioGroup(true, false);
            group.addKid(one.getKidField());
            writer.addAnnotation(group);

            PushbuttonField push = new PushbuttonField(writer, new Rectangle(100, 540, 200, 560), "push");
            push.setFont(font);
            push.setText("Push");
            writer.addAnnotation(push.getField());
        });

        assertThat(ruleIds(pdf, flavour)).containsExactlyInAnyOrder("AnnotWidgetFieldTx-1",
                "AnnotWidgetFieldChoice-1", "AnnotWidgetFieldBtnCheckbox-1", "AnnotWidgetFieldBtnPush-1",
                "AnnotWidget-1", "FieldBtnRadio-DA-7");
    }

    /**
     * PDF 2.0 requires an appearance stream for most annotations, which OpenPDF only writes when the application
     * sets one. Before PDF 2.0 the appearance is optional.
     */
    @ParameterizedTest
    @CsvSource({"1.7, ARLINGTON1_7", "2.0, ARLINGTON2_0"})
    void annotationsWithoutAppearanceAreReportedInPdf20(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, (document, writer) -> {
            document.add(new Paragraph("A page with annotations.", new Font(font(BaseFont.WINANSI), 12)));
            writer.addAnnotation(PdfAnnotation.createText(writer, new Rectangle(100, 600, 120, 620), "Note",
                    "The content of the note.", false, "Comment"));
            writer.addAnnotation(PdfAnnotation.createSquareCircle(writer, new Rectangle(100, 500, 200, 550),
                    "A square", true));
            writer.addAnnotation(PdfAnnotation.createLine(writer, new Rectangle(100, 400, 200, 450), "A line",
                    100, 400, 200, 450));
            writer.addAnnotation(PdfAnnotation.createStamp(writer, new Rectangle(100, 300, 200, 350), "A stamp",
                    "Approved"));
        });

        if (flavour == PDFAFlavour.ARLINGTON2_0) {
            assertThat(ruleIds(pdf, flavour)).containsExactlyInAnyOrder("AnnotText-AP-11", "AnnotSquare-AP-11",
                    "AnnotLine-AP-11", "AnnotStamp-AP-11");
        } else {
            assertConforms(pdf, flavour);
        }
    }

    /**
     * The model has a length of at most 128 bits for the standard security handler, and of at most 16 bytes for a
     * crypt filter, where OpenPDF writes 256 for the AES-256 encryption of PDF 2.0.
     */
    @ParameterizedTest
    @CsvSource({"2.0, ARLINGTON2_0"})
    void lengthOfAes256EncryptionIsReported(String version, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdf(version, writer -> writer.setEncryption(null,
                        "owner".getBytes(StandardCharsets.ISO_8859_1), PdfWriter.ALLOW_PRINTING,
                        PdfWriter.ENCRYPTION_AES_256_V3),
                (document, writer) -> document.add(new Paragraph("Encrypted.", new Font(font(BaseFont.WINANSI), 12))));

        assertThat(ruleIds(pdf, flavour)).containsExactlyInAnyOrder("EncryptionStandard-Length-Integer-14",
                "CryptFilter-Length-Integer-14");
    }

    private static byte[] createPdf(String version, Content content) throws Exception {
        return createPdf(version, writer -> {
        }, content);
    }

    private static byte[] createPdf(String version, Setup setup, Content content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPdfVersion(version);
            setup.apply(writer);
            document.addTitle("OpenPDF Arlington PDF Model test");
            document.open();
            content.write(document, writer);
        }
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

    private static void assertConforms(byte[] pdf, PDFAFlavour flavour) throws Exception {
        assertThat(validate(pdf, flavour)).as("Arlington PDF Model %s violations", flavour.getId()).isEmpty();
    }

    private static List<String> ruleIds(byte[] pdf, PDFAFlavour flavour) throws Exception {
        return validate(pdf, flavour).stream().map(failure -> failure.substring(0, failure.indexOf(':'))).toList();
    }

    /**
     * Validates a document and returns the rules that failed, without the rules for keys that PDF 2.0 deprecates.
     */
    private static List<String> validate(byte[] pdf, PDFAFlavour flavour) throws Exception {
        try (GFModelParser parser = GFModelParser.createModelWithFlavour(new ByteArrayInputStream(pdf), flavour)) {
            PDFAValidator validator = ValidatorFactory.createValidator(flavour, false, 100);
            ValidationResult result = validator.validate(parser);
            return result.getTestAssertions().stream()
                    .filter(assertion -> assertion.getStatus() == TestAssertion.Status.FAILED)
                    .map(assertion -> assertion.getRuleId().getClause() + "-" + assertion.getRuleId().getTestNumber()
                            + ": " + assertion.getMessage())
                    .filter(failure -> !failure.contains("is deprecated since PDF"))
                    .distinct()
                    .toList();
        }
    }

    private static byte[] readResource(String name) throws IOException {
        try (InputStream in = ArlingtonModelConformanceTest.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
