package org.openpdf.text.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Anchor;
import org.openpdf.text.Chapter;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.ListItem;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.Section;
import org.openpdf.text.pdf.Barcode128;
import org.openpdf.text.pdf.BarcodeDatamatrix;
import org.openpdf.text.pdf.BarcodePDF417;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.FontSelector;
import org.openpdf.text.pdf.MultiColumnText;
import org.openpdf.text.pdf.PdfAction;
import org.openpdf.text.pdf.PdfAnnotation;
import org.openpdf.text.pdf.PdfContentByte;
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
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfPatternPainter;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfShading;
import org.openpdf.text.pdf.PdfShadingPattern;
import org.openpdf.text.pdf.PdfStream;
import org.openpdf.text.pdf.PdfString;
import org.openpdf.text.pdf.PdfStructureElement;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfTransition;
import org.openpdf.text.pdf.PdfTransparencyGroup;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.PdfXConformanceException;
import org.openpdf.text.pdf.RadioCheckField;
import org.openpdf.text.pdf.ShadingColor;
import org.openpdf.text.pdf.TextField;
import org.openpdf.text.pdf.Type3Font;
import org.openpdf.text.pdf.VerticalText;
import org.openpdf.text.xml.xmp.PdfDeclarationsSchema;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

/**
 * Validates with veraPDF PDF/A and PDF/UA documents with content that {@link VeraPdfConformanceTest} and
 * {@link VeraPdfFeatureConformanceTest} do not cover: the document structure of chapters, lists and tables, page
 * events, links within the document, patterns, form XObjects, text state, barcodes, more fonts and images, page
 * boxes, attached PDF/A files and tagged content of PDF/UA. {@link VeraPdfStamperConformanceTest} validates
 * documents that are changed, signed or merged.
 */
class VeraPdfContentConformanceTest {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";

    @FunctionalInterface
    private interface Content {

        void write(Document document, PdfWriter writer) throws Exception;
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void chaptersSectionsAndLists(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            for (int number = 1; number <= 2; number++) {
                Chapter chapter = new Chapter(new Paragraph("Chapter", font), number);
                Section section = chapter.addSection(new Paragraph("Section", font));
                section.add(new Paragraph("The bookmarks of this document are made from its chapters.", font));

                org.openpdf.text.List numbered = new org.openpdf.text.List(org.openpdf.text.List.ORDERED);
                numbered.setListSymbol(new Chunk("", font));
                numbered.add(new ListItem("First", font));
                numbered.add(new ListItem("Second", font));
                section.add(numbered);

                org.openpdf.text.List bullets = new org.openpdf.text.List(org.openpdf.text.List.UNORDERED);
                bullets.setListSymbol(new Chunk("• ", font));
                bullets.add(new ListItem("One", font));
                bullets.add(new ListItem("Another", font));
                section.add(bullets);
                document.add(chapter);
            }
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void tableOverSeveralPagesWithHeaderSpansAndNestedTable(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            PdfPTable table = new PdfPTable(new float[]{1, 2, 2});
            table.setHeaderRows(1);
            PdfPCell header = new PdfPCell(new Phrase("Header over three columns", font));
            header.setColspan(3);
            header.setBackgroundColor(new Color(220, 230, 240));
            table.addCell(header);
            PdfPCell tall = new PdfPCell(new Phrase("Two rows", font));
            tall.setRowspan(2);
            table.addCell(tall);
            PdfPTable nested = new PdfPTable(2);
            nested.addCell(new Phrase("Nested", font));
            nested.addCell(new Phrase("table", font));
            table.addCell(new PdfPCell(nested));
            table.addCell(new Phrase("Cell", font));
            table.addCell(new Phrase("Cell", font));
            table.addCell(new Phrase("Cell", font));
            for (int row = 0; row < 80; row++) {
                table.addCell(new Phrase(String.valueOf(row), font));
                table.addCell(new Phrase("Row " + row, font));
                PdfPCell cell = new PdfPCell(new Phrase("Border", font));
                cell.setBorderColor(new Color(200, 30, 30));
                cell.setBorderWidth(1.5f);
                table.addCell(cell);
            }
            document.add(table);
        });

        assertThat(new PdfReader(pdf).getNumberOfPages()).isGreaterThan(1);
        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void headerAndFooterWithTotalNumberOfPagesFromPageEvent(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            PdfTemplate total = writer.getDirectContent().createTemplate(30, 12);
            writer.setPageEvent(new PdfPageEventHelper() {
                @Override
                public void onEndPage(PdfWriter writer, Document document) {
                    PdfContentByte cb = writer.getDirectContent();
                    ColumnText.showTextAligned(cb, Element.ALIGN_CENTER, new Phrase("OpenPDF", new Font(font, 10)),
                            document.getPageSize().getWidth() / 2, document.top() + 10, 0);
                    ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT,
                            new Phrase("Page " + writer.getPageNumber() + " of", new Font(font, 10)),
                            document.right() - 30, document.bottom() - 20, 0);
                    cb.addTemplate(total, document.right() - 27, document.bottom() - 20);
                }

                @Override
                public void onCloseDocument(PdfWriter writer, Document document) {
                    total.beginText();
                    total.setFontAndSize(font, 10);
                    total.showText(String.valueOf(writer.getPageNumber() - 1));
                    total.endText();
                }
            });
            for (int page = 1; page <= 3; page++) {
                document.add(new Paragraph("Content of page " + page, new Font(font, 12)));
                document.newPage();
            }
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void linksWithinTheDocument(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            document.add(new Paragraph(new Chunk("To the destination on the next page", font)
                    .setLocalGoto("destination")));
            Anchor reference = new Anchor("To the anchor on the next page", font);
            reference.setReference("#anchor");
            document.add(new Paragraph(reference));
            document.add(new Paragraph(new Chunk("To the second page", font)
                    .setAction(PdfAction.gotoLocalPage(2, new PdfDestination(PdfDestination.FIT), writer))));
            document.newPage();
            document.add(new Paragraph(new Chunk("The destination", font).setLocalDestination("destination")));
            Anchor anchor = new Anchor("The anchor", font);
            anchor.setName("anchor");
            document.add(new Paragraph(anchor));
            writer.setOpenAction(PdfAction.gotoLocalPage(1, new PdfDestination(PdfDestination.FITH, 800), writer));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void tilingPatternsAndRadialShading(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            PdfPatternPainter coloured = cb.createPattern(20, 20);
            coloured.setRGBColorFill(30, 120, 200);
            coloured.circle(10, 10, 6);
            coloured.fill();
            cb.setPatternFill(coloured);
            cb.rectangle(100, 600, 200, 100);
            cb.fill();

            PdfPatternPainter uncoloured = cb.createPattern(10, 10, null);
            uncoloured.rectangle(0, 0, 5, 5);
            uncoloured.fill();
            cb.setPatternFill(uncoloured, new Color(200, 30, 30));
            cb.rectangle(100, 450, 200, 100);
            cb.fill();
            cb.setPatternStroke(uncoloured, new Color(30, 150, 60));
            cb.setLineWidth(8);
            cb.rectangle(350, 450, 100, 100);
            cb.stroke();

            PdfShading shading = PdfShading.simpleRadial(writer, 200, 350, 0, 200, 350, 50, Color.YELLOW,
                    new Color(200, 30, 30));
            cb.setColorFill(new ShadingColor(new PdfShadingPattern(shading)));
            cb.circle(200, 350, 50);
            cb.fill();
            cb.paintShading(PdfShading.simpleAxial(writer, 300, 300, 500, 300, Color.BLACK, Color.WHITE));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void formXObjectsTextStateAndGraphicsState(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            PdfContentByte cb = writer.getDirectContent();
            PdfTemplate inner = cb.createTemplate(80, 30);
            inner.beginText();
            inner.setFontAndSize(font, 12);
            inner.setTextMatrix(5, 10);
            inner.showText("Form XObject");
            inner.endText();
            PdfTemplate outer = cb.createTemplate(100, 50);
            outer.setRGBColorStroke(30, 120, 200);
            outer.rectangle(1, 1, 98, 48);
            outer.stroke();
            outer.addTemplate(inner, 10, 10);
            cb.addTemplate(outer, 72, 720);
            cb.addTemplate(outer, 0, 1, -1, 0, 300, 650);
            cb.addTemplate(outer, 2, 0, 0, 2, 320, 650);

            cb.saveState();
            cb.rectangle(72, 500, 150, 60);
            cb.clip();
            cb.newPath();
            cb.setLineDash(new float[]{6, 3}, 0);
            cb.setLineCap(PdfContentByte.LINE_CAP_ROUND);
            cb.setLineJoin(PdfContentByte.LINE_JOIN_BEVEL);
            cb.setLineWidth(3);
            cb.moveTo(60, 490);
            cb.curveTo(100, 600, 180, 420, 240, 570);
            cb.stroke();
            cb.restoreState();

            cb.beginText();
            cb.setFontAndSize(font, 24);
            cb.setCharacterSpacing(2);
            cb.setWordSpacing(6);
            cb.setHorizontalScaling(80);
            cb.setTextRise(4);
            cb.setTextRenderingMode(PdfContentByte.TEXT_RENDER_MODE_FILL_STROKE);
            cb.setRGBColorStroke(200, 30, 30);
            cb.setTextMatrix(72, 400);
            cb.showText("Filled and stroked");
            cb.setTextRenderingMode(PdfContentByte.TEXT_RENDER_MODE_STROKE);
            cb.setTextMatrix(72, 360);
            cb.showText("Stroked");
            cb.setTextRenderingMode(PdfContentByte.TEXT_RENDER_MODE_INVISIBLE);
            cb.setTextMatrix(72, 320);
            cb.showText("Invisible, as the text of a scanned page");
            cb.endText();

            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase("Rotated", new Font(font, 12)), 400, 400,
                    45);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void blendModeStrokeOpacityAndTransparencyGroup(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            cb.setRGBColorFill(30, 120, 200);
            cb.rectangle(100, 600, 200, 100);
            cb.fill();

            PdfGState gState = new PdfGState();
            gState.setBlendMode(PdfGState.BM_MULTIPLY);
            gState.setFillOpacity(0.6f);
            gState.setStrokeOpacity(0.3f);
            cb.saveState();
            cb.setGState(gState);
            cb.setRGBColorFill(250, 220, 60);
            cb.setRGBColorStroke(200, 30, 30);
            cb.setLineWidth(10);
            cb.rectangle(200, 550, 200, 100);
            cb.fillStroke();
            cb.restoreState();

            PdfTemplate group = cb.createTemplate(200, 100);
            PdfTransparencyGroup transparencyGroup = new PdfTransparencyGroup();
            transparencyGroup.setIsolated(true);
            transparencyGroup.setKnockout(false);
            transparencyGroup.put(PdfName.CS, PdfName.DEVICERGB);
            group.setGroup(transparencyGroup);
            group.setGState(gState);
            group.setRGBColorFill(30, 150, 60);
            group.circle(100, 50, 40);
            group.fill();
            cb.addTemplate(group, 100, 400);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void textInColumns(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            MultiColumnText columns = new MultiColumnText();
            columns.addRegularColumns(document.left(), document.right(), 20, 3);
            for (int paragraph = 0; paragraph < 40; paragraph++) {
                Paragraph text = new Paragraph("A justified paragraph of text that is set in three columns. ", font);
                text.setAlignment(Element.ALIGN_JUSTIFIED);
                text.setFirstLineIndent(12);
                columns.addElement(text);
            }
            document.add(columns);

            document.newPage();
            ColumnText column = new ColumnText(writer.getDirectContent());
            column.setSimpleColumn(72, 500, 300, 800);
            column.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
            column.addElement(new Paragraph("שלום עולם",
                    new Font(font(BaseFont.IDENTITY_H), 12)));
            column.go();
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void fontStylesAndTextDecoration(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            // bold and italic are simulated, as the font has no bold or italic variant here
            document.add(new Paragraph("Bold", new Font(font, 12, Font.BOLD)));
            document.add(new Paragraph("Italic", new Font(font, 12, Font.ITALIC)));
            document.add(new Paragraph("Underlined and struck through",
                    new Font(font, 12, Font.UNDERLINE | Font.STRIKETHRU, new Color(30, 120, 200))));
            Chunk highlighted = new Chunk("Highlighted", new Font(font, 12));
            highlighted.setBackground(Color.YELLOW);
            Chunk superscript = new Chunk("superscript", new Font(font, 8));
            superscript.setTextRise(5);
            Paragraph paragraph = new Paragraph();
            paragraph.add(highlighted);
            paragraph.add(superscript);
            paragraph.add(new Chunk(" skewed", new Font(font, 12)).setSkew(0, 20));
            paragraph.add(new Chunk(" scaled", new Font(font, 12)).setHorizontalScaling(1.5f));
            document.add(paragraph);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({
            "4, PDFA_1_B, Identity-H", "6, PDFA_2_B, Identity-H", "9, PDFA_3_B, Identity-H", "12, PDFA_4, Identity-H",
            "4, PDFA_1_B, Cp1252", "6, PDFA_2_B, Cp1252", "9, PDFA_3_B, Cp1252", "12, PDFA_4, Cp1252"})
    void openTypeFontWithCffOutlines(int conformance, PDFAFlavour flavour, String encoding) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont font = BaseFont.createFont("Jaldi-Bold.otf", encoding, BaseFont.EMBEDDED, false,
                    readResource("/fonts/jaldi/Jaldi-Bold.otf"), null);
            document.add(new Paragraph("OpenType font with CFF outlines", new Font(font, 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void barcodes(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            Barcode128 code128 = new Barcode128();
            code128.setCode("OpenPDF 128");
            // the text below the bars is in Helvetica by default, which is not embedded
            code128.setFont(font(BaseFont.WINANSI));
            document.add(code128.createImageWithBarcode(cb, Color.BLACK, Color.BLACK));

            Barcode128 bars = new Barcode128();
            bars.setCode("0123456789");
            bars.setFont(null);
            document.add(bars.createImageWithBarcode(cb, new Color(30, 120, 200), null));

            BarcodePDF417 pdf417 = new BarcodePDF417();
            pdf417.setText("OpenPDF PDF417");
            document.add(pdf417.getImage());

            BarcodeDatamatrix datamatrix = new BarcodeDatamatrix();
            datamatrix.generate("OpenPDF Datamatrix");
            document.add(datamatrix.createImage());
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void imagesFromRawSamplesAndStencilMask(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            byte[] gray = new byte[16 * 16];
            byte[] rgb = new byte[16 * 16 * 3];
            for (int i = 0; i < gray.length; i++) {
                gray[i] = (byte) i;
                rgb[3 * i] = (byte) i;
                rgb[3 * i + 2] = (byte) (255 - i);
            }
            Image grayImage = Image.getInstance(16, 16, 1, 8, gray);
            grayImage.scaleAbsolute(100, 100);
            document.add(grayImage);
            Image rgbImage = Image.getInstance(16, 16, 3, 8, rgb);
            rgbImage.scaleAbsolute(100, 100);
            document.add(rgbImage);

            byte[] bits = new byte[8];
            for (int i = 0; i < bits.length; i++) {
                bits[i] = (byte) (i % 2 == 0 ? 0xaa : 0x55);
            }
            Image blackAndWhite = Image.getInstance(8, 8, 1, 1, bits);
            blackAndWhite.scaleAbsolute(100, 100);
            document.add(blackAndWhite);

            Image stencil = Image.getInstance(8, 8, 1, 1, bits);
            stencil.makeMask();
            stencil.scaleAbsolute(100, 100);
            stencil.setAbsolutePosition(300, 600);
            PdfContentByte cb = writer.getDirectContent();
            cb.setRGBColorFill(200, 30, 30);
            cb.addImage(stencil);

            BufferedImage awt = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = awt.createGraphics();
            graphics.setColor(Color.ORANGE);
            graphics.fillOval(2, 2, 16, 16);
            graphics.dispose();
            Image fromAwt = Image.getInstance(awt, null);
            fromAwt.scaleAbsolute(100, 100);
            document.add(fromAwt);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void imageWithExplicitSoftMask(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            byte[] alpha = new byte[16 * 16];
            for (int i = 0; i < alpha.length; i++) {
                alpha[i] = (byte) i;
            }
            Image mask = Image.getInstance(16, 16, 1, 8, alpha);
            mask.makeMask();
            Image image = Image.getInstance(readResource("/imageTest/ImageTest.jpg"));
            image.setImageMask(mask);
            image.scaleToFit(200, 200);
            document.add(image);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void pageBoxesViewerPreferencesAndThumbnail(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            writer.setBoxSize("crop", new Rectangle(10, 10, 585, 832));
            writer.setBoxSize("bleed", new Rectangle(15, 15, 580, 827));
            writer.setBoxSize("trim", new Rectangle(20, 20, 575, 822));
            writer.setViewerPreferences(PdfWriter.PageLayoutTwoColumnLeft | PdfWriter.PageModeUseOutlines
                    | PdfWriter.FitWindow | PdfWriter.DisplayDocTitle);
            writer.addViewerPreference(PdfName.PRINTSCALING, PdfName.NONE);
            document.add(new Paragraph("A page with boxes.", new Font(font(BaseFont.WINANSI), 12)));
            document.newPage();
            Image thumbnail = Image.getInstance(readResource("/imageTest/ImageTest.jpg"));
            writer.setThumbnail(thumbnail);
            document.add(new Paragraph("A page with a thumbnail.", new Font(font(BaseFont.WINANSI), 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void fullCompressionWithObjectStreams(int conformance, PDFAFlavour flavour) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            writer.setFullCompression();
            document.addTitle("OpenPDF PDF/A with object streams");
            document.open();
            setOutputIntent(writer);
            document.add(new Paragraph("Objects in object streams and a cross-reference stream.",
                    new Font(font(BaseFont.IDENTITY_H), 12)));
        }

        assertThat(new PdfReader(out.toByteArray()).isNewXrefType()).isTrue();
        assertCompliant(out.toByteArray(), flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void markupAnnotationsWithAppearance(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            document.add(new Paragraph("A page with annotations.", new Font(font(BaseFont.WINANSI), 12)));
            PdfContentByte cb = writer.getDirectContent();

            PdfAnnotation square = PdfAnnotation.createSquareCircle(writer, new Rectangle(100, 600, 200, 650),
                    "A square", true);
            PdfTemplate squareAppearance = cb.createTemplate(100, 50);
            squareAppearance.setRGBColorStroke(200, 30, 30);
            squareAppearance.rectangle(1, 1, 98, 48);
            squareAppearance.stroke();
            square.setAppearance(PdfAnnotation.APPEARANCE_NORMAL, squareAppearance);
            square.setFlags(PdfAnnotation.FLAGS_PRINT);
            writer.addAnnotation(square);

            PdfAnnotation stamp = PdfAnnotation.createStamp(writer, new Rectangle(100, 500, 200, 550),
                    "Approved", "Approved");
            PdfTemplate stampAppearance = cb.createTemplate(100, 50);
            stampAppearance.beginText();
            stampAppearance.setFontAndSize(font(BaseFont.WINANSI), 14);
            stampAppearance.setTextMatrix(10, 20);
            stampAppearance.showText("Approved");
            stampAppearance.endText();
            stamp.setAppearance(PdfAnnotation.APPEARANCE_NORMAL, stampAppearance);
            stamp.setFlags(PdfAnnotation.FLAGS_PRINT);
            writer.addAnnotation(stamp);

            PdfAnnotation link = PdfAnnotation.createLink(writer, new Rectangle(100, 400, 300, 420),
                    PdfAnnotation.HIGHLIGHT_NONE, new PdfAction("https://github.com/LibrePDF/OpenPDF"));
            link.setFlags(PdfAnnotation.FLAGS_PRINT);
            writer.addAnnotation(link);
        });

        assertCompliant(pdf, flavour);
    }

    /**
     * PDF/A-2 and PDF/A-4 allow embedded files that are PDF/A themselves, which veraPDF validates as well.
     */
    @ParameterizedTest
    @CsvSource({"6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void attachedPdfAFile(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] attachment = createPdfA(PdfWriter.PDFA2B, (document, writer) -> document.add(
                new Paragraph("The attached document.", new Font(font(BaseFont.WINANSI), 12))));
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            document.add(new Paragraph("A document with an attached PDF/A file.",
                    new Font(font(BaseFont.WINANSI), 12)));
            PdfDictionary params = new PdfDictionary();
            params.put(PdfName.MODDATE, new PdfDate());
            PdfFileSpecification fs = PdfFileSpecification.fileEmbedded(writer, null, "attachment.pdf", attachment,
                    "application/pdf", params, PdfStream.BEST_COMPRESSION);
            fs.setAFRelationship(PdfName.SOURCE);
            writer.addAssociatedFile("The attached document", fs);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void pageOfAnotherPdfADocumentAsFormXObject(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] source = createPdfA(conformance, (document, writer) -> document.add(
                new Paragraph("The imported page.", new Font(font(BaseFont.IDENTITY_H), 12))));
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            cb.addTemplate(writer.getImportedPage(new PdfReader(source), 1), 0.5f, 0, 0, 0.5f, 72, 300);
            document.add(new Paragraph("A page with an imported page.", new Font(font(BaseFont.WINANSI), 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void grayContentWithGrayOutputIntent(int conformance, PDFAFlavour flavour) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            document.addTitle("OpenPDF PDF/A with a gray output intent");
            document.open();
            writer.setOutputIntents("Gray", null, "http://www.color.org", "Gray",
                    ICC_Profile.getInstance(ColorSpace.CS_GRAY));
            document.add(new Paragraph("Black text and a gray rectangle.", new Font(font(BaseFont.WINANSI), 12)));
            PdfContentByte cb = writer.getDirectContent();
            cb.setGrayFill(0.4f);
            cb.rectangle(100, 600, 200, 100);
            cb.fill();
        }

        assertCompliant(out.toByteArray(), flavour);
    }

    /**
     * The glyphs of a Type 3 font are content streams of the document, so PDF/A allows the font.
     */
    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void type3Font(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Type3Font shapes = new Type3Font(writer, false);
            PdfContentByte square = shapes.defineGlyph('a', 1000, 0, 0, 750, 750);
            square.rectangle(0, 0, 750, 750);
            square.fill();
            PdfContentByte triangle = shapes.defineGlyph('b', 1000, 0, 0, 750, 750);
            triangle.moveTo(0, 0);
            triangle.lineTo(750, 0);
            triangle.lineTo(375, 750);
            triangle.fill();
            document.add(new Paragraph("abab", new Font(shapes, 12)));

            Type3Font coloured = new Type3Font(writer, true);
            PdfContentByte red = coloured.defineGlyph('a', 1000, 0, 0, 750, 750);
            red.setRGBColorFill(200, 30, 30);
            red.rectangle(0, 0, 750, 750);
            red.fill();
            document.add(new Paragraph("aaa", new Font(coloured, 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void documentInformationWithCustomEntry(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            document.addSubject("The subject");
            document.addKeywords("first keyword, second keyword");
            document.addCreator("OpenPDF tests");
            document.addProducer("OpenPDF");
            document.addCreationDate();
            document.addHeader("Department", "Archive");
            document.add(new Paragraph("A document with metadata.", new Font(font(BaseFont.WINANSI), 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void fontsThatAreEmbeddedCompletely(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont winAnsi = font(BaseFont.WINANSI);
            winAnsi.setSubset(false);
            document.add(new Paragraph("WinAnsi, not a subset", new Font(winAnsi, 12)));
            BaseFont identity = font(BaseFont.IDENTITY_H);
            identity.setSubset(false);
            document.add(new Paragraph("Identity-H, not a subset", new Font(identity, 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({
            "4, PDFA_1_B, /fonts/font-awesome/fa-v4compatibility.ttf",
            "4, PDFA_1_B, /fonts/Viaoda_Libre/ViaodaLibre-Regular.ttf",
            "4, PDFA_1_B, /fonts/NotoSansThaiLooped/NotoSansThaiLooped-Regular.ttf",
            "4, PDFA_1_B, /fonts/ivs/Hei_MSCS.ttf",
            "6, PDFA_2_B, /fonts/font-awesome/fa-v4compatibility.ttf",
            "6, PDFA_2_B, /fonts/Viaoda_Libre/ViaodaLibre-Regular.ttf",
            "6, PDFA_2_B, /fonts/NotoSansThaiLooped/NotoSansThaiLooped-Regular.ttf",
            "6, PDFA_2_B, /fonts/ivs/Hei_MSCS.ttf",
            "12, PDFA_4, /fonts/font-awesome/fa-v4compatibility.ttf",
            "12, PDFA_4, /fonts/Viaoda_Libre/ViaodaLibre-Regular.ttf",
            "12, PDFA_4, /fonts/NotoSansThaiLooped/NotoSansThaiLooped-Regular.ttf",
            "12, PDFA_4, /fonts/ivs/Hei_MSCS.ttf"})
    void moreTrueTypeFonts(int conformance, PDFAFlavour flavour, String resource) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont font = BaseFont.createFont(resource.substring(resource.lastIndexOf('/') + 1),
                    BaseFont.IDENTITY_H, BaseFont.EMBEDDED, false, readResource(resource), null);
            document.add(new Paragraph("abc \uf000 \u0e20\u0e32\u0e29\u0e32\u0e44\u0e17\u0e22 \u4e00\u4e01",
                    new Font(font, 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void fontSelectorAndVerticalText(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            FontSelector selector = new FontSelector();
            selector.addFont(new Font(font(BaseFont.IDENTITY_H), 12));
            selector.addFont(new Font(BaseFont.createFont("Sarabun-Regular.ttf", BaseFont.IDENTITY_H,
                    BaseFont.EMBEDDED, false, readResource("/fonts/Sarabun/Sarabun-Regular.ttf"), null), 12));
            document.add(new Paragraph(selector.process("Latin and \u0e20\u0e32\u0e29\u0e32\u0e44\u0e17\u0e22")));

            VerticalText vertical = new VerticalText(writer.getDirectContent());
            vertical.setVerticalLayout(500, 700, 400, 5, 20);
            vertical.addText(new Phrase("Vertical", new Font(font(BaseFont.IDENTITY_H), 12)));
            vertical.go();
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void layersInARadioGroupWithATitle(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            PdfContentByte cb = writer.getDirectContent();
            PdfLayer english = new PdfLayer("English", writer);
            PdfLayer norwegian = new PdfLayer("Norwegian", writer);
            norwegian.setOn(false);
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

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void actionsThatPdfAAllows(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            Font font = new Font(font(BaseFont.WINANSI), 12);
            document.add(new Paragraph(new Chunk("To the next page", font)
                    .setAction(new PdfAction(PdfAction.NEXTPAGE))));
            document.add(new Paragraph(new Chunk("To another document", font).setRemoteGoto("other.pdf", 1)));
            document.add(new Paragraph(new Chunk("Submit", font)
                    .setAction(PdfAction.createSubmitForm("https://example.com/submit", null, 0))));
            new PdfOutline(writer.getRootOutline(), new PdfAction("https://github.com/LibrePDF/OpenPDF"),
                    "OpenPDF");
            writer.setTransition(new PdfTransition(PdfTransition.DISSOLVE));
            writer.setDuration(3);
            document.newPage();
            document.add(new Paragraph("The next page", font));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void formWithComboBoxListAndRadioButtons(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            BaseFont font = font(BaseFont.WINANSI);
            document.add(new Paragraph("A form.", new Font(font, 12)));

            TextField combo = new TextField(writer, new Rectangle(100, 700, 300, 720), "combo");
            combo.setFont(font);
            combo.setChoices(new String[]{"First", "Second"});
            combo.setChoiceSelection(0);
            writer.addAnnotation(combo.getComboField());

            TextField list = new TextField(writer, new Rectangle(100, 600, 300, 680), "list");
            list.setFont(font);
            list.setChoices(new String[]{"First", "Second"});
            list.setChoiceSelection(1);
            writer.addAnnotation(list.getListField());

            RadioCheckField one = new RadioCheckField(writer, new Rectangle(100, 550, 115, 565), "radio", "one");
            one.setCheckType(RadioCheckField.TYPE_CROSS);
            one.setFont(font);
            one.setChecked(true);
            PdfFormField group = one.getRadioGroup(true, false);
            group.addKid(one.getKidField());
            RadioCheckField two = new RadioCheckField(writer, new Rectangle(130, 550, 145, 565), "radio", "two");
            two.setCheckType(RadioCheckField.TYPE_CROSS);
            two.setFont(font);
            group.addKid(two.getKidField());
            writer.addAnnotation(group);
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4, PDFA_1_B", "6, PDFA_2_B", "9, PDFA_3_B", "12, PDFA_4"})
    void userUnitAndFormXObjectAsImage(int conformance, PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfA(conformance, (document, writer) -> {
            writer.setUserunit(2);
            PdfTemplate template = writer.getDirectContent().createTemplate(50, 50);
            template.rectangle(1, 1, 48, 48);
            template.stroke();
            document.add(Image.getInstance(template));
            document.add(new Paragraph("A page with a user unit.", new Font(font(BaseFont.WINANSI), 12)));
        });

        assertCompliant(pdf, flavour);
    }

    @ParameterizedTest
    @CsvSource({"4", "6", "9", "12"})
    void imageInterpolationIsRejected(int conformance) {
        assertThatThrownBy(() -> createPdfA(conformance, (document, writer) -> {
            Image image = Image.getInstance(readResource("/imageTest/ImageTest.jpg"));
            image.setInterpolation(true);
            document.add(image);
        })).hasRootCauseInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("interpolation");
    }

    /**
     * PDF/A-1 is based on PDF 1.4, which has no object streams and cross-reference streams.
     */
    @Test
    void fullCompressionIsRejectedInPdfA1() throws Exception {
        PdfWriter writer = PdfWriter.getInstance(new Document(PageSize.A4), new ByteArrayOutputStream());
        writer.setPDFXConformance(PdfWriter.PDFA1B);
        assertThatThrownBy(writer::setFullCompression).isInstanceOf(PdfXConformanceException.class);

        PdfWriter compressed = PdfWriter.getInstance(new Document(PageSize.A4), new ByteArrayOutputStream());
        compressed.setFullCompression();
        assertThatThrownBy(() -> compressed.setPDFXConformance(PdfWriter.PDFA1A))
                .isInstanceOf(PdfXConformanceException.class);
    }

    @Test
    void embeddedFileIsRejectedInPdfA1() {
        assertThatThrownBy(() -> createPdfA(PdfWriter.PDFA1B, (document, writer) -> writer.addFileAttachment(
                "Data", "<data>1</data>".getBytes(StandardCharsets.UTF_8), null, "data.xml")))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("Embedded files");
    }

    /**
     * A form field, a text annotation and a link to a website in a PDF/UA document: the annotations are in the
     * structure tree, the form field has a description and the link has an alternative description.
     */
    @ParameterizedTest
    @CsvSource({"1, PDFUA_1", "2, PDFUA_2"})
    void pdfUaWithFormFieldTextAnnotationAndLink(int part, PDFAFlavour flavour) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(part);
            writer.setLanguage("en-US");
            writer.setTabs(PdfName.S);
            document.addTitle("Annotations");
            document.open();
            BaseFont font = font(BaseFont.WINANSI);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);

            PdfStructureElement form = new PdfStructureElement(root, new PdfName("Form"));
            TextField name = new TextField(writer, new Rectangle(100, 700, 300, 720), "name");
            name.setFont(font);
            name.setText("OpenPDF");
            PdfFormField field = name.getTextField();
            field.setUserName("Your name");
            field.put(PdfName.CONTENTS, new PdfString("Your name"));
            writer.addAnnotation(field);
            form.addAnnotation(field);

            PdfStructureElement annot = new PdfStructureElement(root, new PdfName("Annot"));
            PdfAnnotation note = PdfAnnotation.createText(writer, new Rectangle(100, 600, 120, 620), "Note",
                    "The content of the note.", false, "Comment");
            writer.addAnnotation(note);
            annot.addAnnotation(note);

            PdfStructureElement link = new PdfStructureElement(new PdfStructureElement(root, PdfName.P),
                    PdfName.LINK);
            writeTaggedText(cb, link, font, 12, 500, "OpenPDF");
            PdfAnnotation uri = PdfAnnotation.createLink(writer, new Rectangle(72, 495, 200, 512),
                    PdfAnnotation.HIGHLIGHT_INVERT, new PdfAction("https://github.com/LibrePDF/OpenPDF"));
            uri.put(PdfName.CONTENTS, new PdfString("The website of OpenPDF"));
            writer.addAnnotation(uri);
            link.addAnnotation(uri);
        }

        assertCompliant(out.toByteArray(), flavour);
    }

    /**
     * A tagged table with header cells and a tagged list, in a document that is PDF/UA-1 and an accessible level of
     * PDF/A.
     */
    @ParameterizedTest
    @CsvSource({"0, PDFUA_1", "5, PDFA_2_A", "8, PDFA_3_A"})
    void pdfUa1WithTaggedTableAndList(int conformance, PDFAFlavour flavour) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en-US");
            document.addTitle("Tagged table and list");
            document.open();
            if (conformance != PdfWriter.PDFXNONE) {
                setOutputIntent(writer);
            }
            writeTaggedTableAndList(writer);
        }

        assertCompliant(out.toByteArray(), PDFAFlavour.PDFUA_1);
        assertCompliant(out.toByteArray(), flavour);
    }

    @Test
    void pdfUa2WithTaggedTableAndList() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en-US");
            document.addTitle("Tagged table and list");
            document.open();
            writeTaggedTableAndList(writer);
        }

        assertCompliant(out.toByteArray(), PDFAFlavour.PDFUA_2);
    }

    /**
     * Content that is not part of the document, such as a page number, is marked as an artifact.
     */
    @Test
    void pdfUa1WithArtifact() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en-US");
            document.addTitle("Artifact");
            document.open();
            BaseFont font = font(BaseFont.WINANSI);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            writeTaggedText(cb, new PdfStructureElement(root, PdfName.P), font, 12, 760, "A paragraph.");

            PdfDictionary pagination = new PdfDictionary();
            pagination.put(PdfName.TYPE, new PdfName("Pagination"));
            cb.beginMarkedContentSequence(new PdfName("Artifact"), pagination, true);
            cb.beginText();
            cb.setFontAndSize(font, 10);
            cb.setTextMatrix(290, 30);
            cb.showText("1");
            cb.endText();
            cb.setLineWidth(0.5f);
            cb.moveTo(72, 45);
            cb.lineTo(523, 45);
            cb.stroke();
            cb.endMarkedContentSequence();
        }

        assertCompliant(out.toByteArray(), PDFAFlavour.PDFUA_1);
    }

    /**
     * Content that is neither tagged nor an artifact is not allowed in PDF/UA-1.
     */
    @Test
    void pdfUa1WithContentThatIsNotTaggedIsReported() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en-US");
            document.addTitle("Content that is not tagged");
            document.open();
            BaseFont font = font(BaseFont.WINANSI);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            writeTaggedText(cb, new PdfStructureElement(root, PdfName.P), font, 12, 760, "A paragraph.");
            cb.beginText();
            cb.setFontAndSize(font, 10);
            cb.setTextMatrix(290, 30);
            cb.showText("1");
            cb.endText();
        }

        assertThat(validate(out.toByteArray(), PDFAFlavour.PDFUA_1))
                .anyMatch(failure -> failure.startsWith("7.1-3:"));
    }

    /**
     * A figure without an alternative text is not allowed in PDF/UA-1.
     */
    @Test
    void pdfUa1WithFigureWithoutAlternativeTextIsReported() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en-US");
            document.addTitle("Figure without an alternative text");
            document.open();
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            PdfStructureElement figure = new PdfStructureElement(root, PdfName.FIGURE);
            Image image = Image.getInstance(readResource("/imageTest/ImageTest.jpg"));
            image.scaleToFit(200, 200);
            image.setAbsolutePosition(72, 500);
            cb.beginMarkedContentSequence(figure);
            cb.addImage(image);
            cb.endMarkedContentSequence();
        }

        assertThat(validate(out.toByteArray(), PDFAFlavour.PDFUA_1))
                .anyMatch(failure -> failure.startsWith("7.3-1:"));
    }

    /**
     * The headings of a PDF/UA-1 document must not skip a level.
     */
    @Test
    void pdfUa1WithSkippedHeadingLevelIsReported() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA1);
            writer.setLanguage("en-US");
            document.addTitle("Skipped heading level");
            document.open();
            BaseFont font = font(BaseFont.WINANSI);
            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            writeTaggedText(cb, new PdfStructureElement(root, new PdfName("H1")), font, 18, 790, "Heading 1");
            writeTaggedText(cb, new PdfStructureElement(root, new PdfName("H3")), font, 14, 760, "Heading 3");
        }

        assertThat(validate(out.toByteArray(), PDFAFlavour.PDFUA_1))
                .anyMatch(failure -> failure.startsWith("7.4.2-1:"));
    }

    /**
     * Well-Tagged PDF has the same requirements for tagged content as PDF/UA-2, and is identified by a PDF
     * Declaration in the XMP metadata.
     */
    @ParameterizedTest
    @CsvSource({"WTPDF_1_0_ACCESSIBILITY", "WTPDF_1_0_REUSE"})
    void pdfUa2DocumentWithPdfDeclarationsIsWellTaggedPdf(PDFAFlavour flavour) throws Exception {
        byte[] pdf = createPdfUa2(new PdfDeclarationsSchema(PdfDeclarationsSchema.WTPDF_ACCESSIBILITY_1_0,
                PdfDeclarationsSchema.WTPDF_REUSE_1_0));

        assertCompliant(pdf, flavour);
        assertCompliant(pdf, PDFAFlavour.PDFUA_2);
    }

    @ParameterizedTest
    @CsvSource({"WTPDF_1_0_ACCESSIBILITY", "WTPDF_1_0_REUSE"})
    void pdfUa2DocumentWithoutPdfDeclarationIsNotWellTaggedPdf(PDFAFlavour flavour) throws Exception {
        assertThat(validate(createPdfUa2(null), flavour)).as(flavour.getId())
                .singleElement().asString().contains("PDF Declaration");
    }

    @ParameterizedTest
    @CsvSource({"1", "4", "6", "9", "11", "12"})
    void encryptionIsRejectedForPdfAAndPdfX(int conformance) throws Exception {
        PdfWriter writer = PdfWriter.getInstance(new Document(PageSize.A4), new ByteArrayOutputStream());
        writer.setPDFXConformance(conformance);

        assertThatThrownBy(() -> writer.setEncryption(null, "owner".getBytes(StandardCharsets.ISO_8859_1),
                PdfWriter.ALLOW_PRINTING, PdfWriter.ENCRYPTION_AES_128))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("encrypted");
        assertThatThrownBy(() -> writer.setEncryption(null, null, PdfWriter.ENCRYPTION_AES_128))
                .isInstanceOf(PdfXConformanceException.class);
    }

    private static byte[] createPdfUa2(PdfDeclarationsSchema declarations) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFUAConformance(PdfWriter.PDFUA2);
            writer.setLanguage("en-US");
            if (declarations != null) {
                writer.addXmpSchema(declarations);
            }
            document.addTitle("Tagged table and list");
            document.open();
            writeTaggedTableAndList(writer);
        }
        return out.toByteArray();
    }

    private static void writeTaggedTableAndList(PdfWriter writer) throws Exception {
        BaseFont font = font(BaseFont.WINANSI);
        PdfContentByte cb = writer.getDirectContent();
        PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
        writeTaggedText(cb, new PdfStructureElement(root, new PdfName("H1")), font, 18, 790, "Table and list");

        PdfStructureElement table = new PdfStructureElement(root, PdfName.TABLE);
        PdfStructureElement headerRow = new PdfStructureElement(table, PdfName.TABLEROW);
        float y = 750;
        float x = 72;
        for (String text : new String[]{"Name", "Value"}) {
            PdfStructureElement th = new PdfStructureElement(headerRow, PdfName.TH);
            PdfDictionary attributes = new PdfDictionary();
            attributes.put(PdfName.O, PdfName.TABLE);
            attributes.put(new PdfName("Scope"), new PdfName("Column"));
            th.put(PdfName.A, attributes);
            writeTaggedText(cb, th, font, 12, x, y, text);
            x += 150;
        }
        for (String[] row : new String[][]{{"Width", "210 mm"}, {"Height", "297 mm"}}) {
            y -= 20;
            x = 72;
            PdfStructureElement tr = new PdfStructureElement(table, PdfName.TABLEROW);
            for (String text : row) {
                writeTaggedText(cb, new PdfStructureElement(tr, PdfName.TD), font, 12, x, y, text);
                x += 150;
            }
        }

        PdfStructureElement list = new PdfStructureElement(root, PdfName.L);
        // PDF/UA-2 requires the numbering of a list that has labels
        PdfDictionary listAttributes = new PdfDictionary();
        listAttributes.put(PdfName.O, new PdfName("List"));
        listAttributes.put(new PdfName("ListNumbering"), new PdfName("Decimal"));
        list.put(PdfName.A, listAttributes);
        for (int item = 1; item <= 2; item++) {
            y -= 30;
            PdfStructureElement li = new PdfStructureElement(list, PdfName.LI);
            writeTaggedText(cb, new PdfStructureElement(li, new PdfName("Lbl")), font, 12, 72, y, item + ".");
            writeTaggedText(cb, new PdfStructureElement(li, new PdfName("LBody")), font, 12, 90, y, "Item " + item);
        }
    }

    private static byte[] createPdfA(int conformance, Content content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(conformance);
            document.addTitle("OpenPDF PDF/A content test");
            document.addAuthor("OpenPDF");
            document.open();
            setOutputIntent(writer);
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

    private static void setOutputIntent(PdfWriter writer) throws IOException {
        writer.setOutputIntents("sRGB IEC61966-2.1", null, "http://www.color.org", "sRGB IEC61966-2.1",
                ICC_Profile.getInstance(ColorSpace.CS_sRGB));
    }

    private static BaseFont font(String encoding) throws IOException {
        return BaseFont.createFont("LiberationSerif-Regular.ttf", encoding, BaseFont.EMBEDDED, false,
                readResource(FONT), null);
    }

    private static void writeTaggedText(PdfContentByte cb, PdfStructureElement element, BaseFont font, float size,
            float y, String text) {
        writeTaggedText(cb, element, font, size, 72, y, text);
    }

    private static void writeTaggedText(PdfContentByte cb, PdfStructureElement element, BaseFont font, float size,
            float x, float y, String text) {
        cb.beginMarkedContentSequence(element);
        cb.beginText();
        cb.setFontAndSize(font, size);
        cb.setTextMatrix(x, y);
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
        try (InputStream in = VeraPdfContentConformanceTest.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
