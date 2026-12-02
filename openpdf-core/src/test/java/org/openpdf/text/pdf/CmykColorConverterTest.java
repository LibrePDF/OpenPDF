package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.awt.Color;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

class CmykColorConverterTest {

    private static final String FONT = "/fonts/liberation/LiberationSerif-Regular.ttf";
    private static final float TOLERANCE = 0.15f;

    private final CmykColorConverter converter = new CmykColorConverter(TestCmykProfile.create());

    @Test
    void profileMustBeCmyk() {
        assertThatThrownBy(() -> new CmykColorConverter(ICC_Profile.getInstance(ColorSpace.CS_sRGB)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whiteHasNoInk() {
        assertCmyk(converter.toCmyk(Color.WHITE), 0, 0, 0, 0);
    }

    @Test
    void blackIsPrintedWithBlackInk() {
        CMYKColor black = converter.toCmyk(Color.BLACK);

        assertThat(black.getBlack()).isGreaterThan(0.85f);
    }

    @Test
    void redIsMagentaAndYellow() {
        assertCmyk(converter.toCmyk(Color.RED), 0, 1, 1, 0);
    }

    @Test
    void alphaIsKeptAndCmykColorIsUnchanged() {
        assertThat(converter.toCmyk(new Color(0, 0, 255, 128)).getAlpha()).isEqualTo(128);
        CMYKColor cmyk = new CMYKColor(0.1f, 0.2f, 0.3f, 0.4f);
        assertThat(converter.toCmyk(cmyk)).isSameAs(cmyk);
    }

    @Test
    void imageIsConvertedToCmyk() throws Exception {
        BufferedImage rgb = new BufferedImage(2, 1, BufferedImage.TYPE_INT_RGB);
        rgb.setRGB(0, 0, Color.RED.getRGB());
        rgb.setRGB(1, 0, Color.WHITE.getRGB());

        Image cmyk = converter.toCmykImage(rgb);

        assertThat(cmyk.getColorspace()).isEqualTo(4);
        assertThat(cmyk.getBpc()).isEqualTo(8);
        assertThat(cmyk.getImageMask()).isNull();
        byte[] data = cmyk.getRawData();
        assertCmyk(new CMYKColor(data[0] & 0xFF, data[1] & 0xFF, data[2] & 0xFF, data[3] & 0xFF), 0, 1, 1, 0);
        assertCmyk(new CMYKColor(data[4] & 0xFF, data[5] & 0xFF, data[6] & 0xFF, data[7] & 0xFF), 0, 0, 0, 0);
    }

    @Test
    void transparencyBecomesASoftMask() throws Exception {
        BufferedImage argb = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        argb.setRGB(0, 0, Color.RED.getRGB());
        argb.setRGB(1, 0, new Color(0, 0, 255, 0).getRGB());

        Image cmyk = converter.toCmykImage(argb);

        Image mask = cmyk.getImageMask();
        assertThat(mask).isNotNull();
        assertThat(mask.getRawData()).containsExactly((byte) 255, (byte) 0);
    }

    @Test
    void pngFileIsConverted() throws Exception {
        Image cmyk = converter.toCmykImage(readResource("/GitHub-Mark-32px.png"));

        BufferedImage original = ImageIO.read(new ByteArrayInputStream(readResource("/GitHub-Mark-32px.png")));
        assertThat(cmyk.getColorspace()).isEqualTo(4);
        assertThat((int) cmyk.getWidth()).isEqualTo(original.getWidth());
        assertThat(cmyk.getImageMask()).isNotNull();
    }

    @Test
    void unsupportedImageFileIsRejected() {
        assertThatThrownBy(() -> converter.toCmykImage(new byte[]{1, 2, 3}))
                .isInstanceOf(IOException.class);
    }

    @Test
    void pdfA2bWithCmykOutputIntentAndConvertedContentIsCompliant() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPDFXConformance(PdfWriter.PDFA2B);
            document.addTitle("CMYK test");
            document.open();
            converter.setOutputIntent(writer, "OpenPDF test CMYK", "Test printing condition");

            BaseFont font = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.WINANSI, BaseFont.EMBEDDED,
                    true, readResource(FONT), null);
            document.add(new Paragraph("Converted to CMYK",
                    new Font(font, 14, Font.NORMAL, converter.toCmyk(new Color(200, 30, 30)))));
            document.add(converter.toCmykImage(readResource("/imageTest/ImageTest.jpg")));
            document.add(converter.toCmykImage(readResource("/GitHub-Mark-32px.png")));
            writer.createXmpMetadata();
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfDictionary outputIntent = reader.getCatalog().getAsArray(PdfName.OUTPUTINTENTS).getAsDict(0);
            assertThat(outputIntent.getAsName(PdfName.S)).isEqualTo(PdfName.GTS_PDFA1);
            assertThat(outputIntent.get(PdfName.DESTOUTPUTPROFILE)).isNotNull();
        }
        assertThat(validate(out.toByteArray(), PDFAFlavour.PDFA_2_B)).as("veraPDF PDF/A-2b violations").isEmpty();
    }

    private static void assertCmyk(CMYKColor color, float c, float m, float y, float k) {
        assertThat(color.getCyan()).as("cyan").isCloseTo(c, within(TOLERANCE));
        assertThat(color.getMagenta()).as("magenta").isCloseTo(m, within(TOLERANCE));
        assertThat(color.getYellow()).as("yellow").isCloseTo(y, within(TOLERANCE));
        assertThat(color.getBlack()).as("black").isCloseTo(k, within(TOLERANCE));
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
        try (InputStream in = CmykColorConverterTest.class.getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return in.readAllBytes();
        }
    }
}
