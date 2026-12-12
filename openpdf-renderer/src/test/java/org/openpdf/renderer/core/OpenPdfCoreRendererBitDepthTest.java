package org.openpdf.renderer.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Image;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Images with 1, 2 and 4 bits per component, which is what scanned documents and images with few colours have:
 * black and white images with CCITT fax compression, palettes of 2 to 16 colours, and image masks that are painted
 * like a stencil. Every test draws an image of two halves on a green page.
 */
class OpenPdfCoreRendererBitDepthTest {

    private static final float PAGE = 300f;
    private static final float IMAGE_AT = 50f;
    private static final float IMAGE_SIZE = 200f;
    private static final int ROW = 150;
    private static final int LEFT = 100;
    private static final int RIGHT = 200;
    private static final int BLACK = 0x000000;
    private static final int WHITE = 0xFFFFFF;
    private static final int GREEN = 0x00FF00;
    private static final int BLUE = 0x0000FF;
    private static final int RED = 0xFF0000;

    /**
     * Rows of one bit per pixel of 40 x 40 pixels: the left half is 0 and the right half is 1.
     */
    private static byte[] halves() {
        byte[] bits = new byte[5 * 40];
        for (int y = 0; y < 40; y++) {
            bits[y * 5 + 2] = (byte) 0x0F;
            bits[y * 5 + 3] = (byte) 0xFF;
            bits[y * 5 + 4] = (byte) 0xFF;
        }
        return bits;
    }

    /**
     * OpenPDF writes an image of one bit per pixel with CCITT Group 4 compression, like a scanned page. Before, it
     * was not drawn.
     */
    @Test
    void blackAndWhiteImageWithCcittCompressionIsDrawn() throws Exception {
        byte[] pdf = pdfWithImage(Image.getInstance(40, 40, 1, 1, halves()));
        assertThat(image(pdf).get(PdfName.FILTER)).isEqualTo(PdfName.CCITTFAXDECODE);

        BufferedImage page = render(pdf);
        assertColor(page, LEFT, BLACK, "the half of 0 bits");
        assertColor(page, RIGHT, WHITE, "the half of 1 bits");
    }

    @Test
    void blackAndWhiteImageWithFlateCompressionIsDrawn() throws Exception {
        byte[] pdf = withImageChanged(pdfWithImage(Image.getInstance(40, 40, 1, 1, halves())), stream -> {
            stream.setData(halves(), true);
            stream.remove(PdfName.DECODEPARMS);
        });
        assertThat(image(pdf).get(PdfName.FILTER)).isEqualTo(PdfName.FLATEDECODE);

        BufferedImage page = render(pdf);
        assertColor(page, LEFT, BLACK, "the half of 0 bits");
        assertColor(page, RIGHT, WHITE, "the half of 1 bits");
    }

    /**
     * A scanned page has far more pixels than the screen it is shown on. A line of one pixel must not disappear
     * when the image is drawn smaller: the image is averaged, so the lines become grey.
     */
    @Test
    void blackAndWhiteImageThatIsDrawnSmallerIsAveraged() throws Exception {
        // 800 x 800 pixels, drawn on 200 x 200: every fourth row is black
        byte[] bits = new byte[100 * 800];
        java.util.Arrays.fill(bits, (byte) 0xFF);
        for (int y = 1; y < 800; y += 4) {
            java.util.Arrays.fill(bits, y * 100, (y + 1) * 100, (byte) 0);
        }
        BufferedImage page = render(pdfWithImage(Image.getInstance(800, 800, 1, 1, bits)));

        for (int y = 60; y < 240; y += 7) {
            int rgb = page.getRGB(LEFT, y);
            assertThat(rgb & 0xFF).as("a quarter of the pixels is black, in row " + y).isBetween(170, 210);
            assertThat((rgb >> 8) & 0xFF).as("grey, in row " + y).isEqualTo(rgb & 0xFF);
        }
    }

    @Test
    void imageMaskThatIsDrawnSmallerIsAveraged() throws Exception {
        // every second column is painted
        byte[] bits = new byte[100 * 800];
        java.util.Arrays.fill(bits, (byte) 0x55);
        Image mask = Image.getInstance(800, 800, 1, 1, bits);
        mask.makeMask();
        BufferedImage page = render(pdfWithImage(mask));

        // half blue, the fill colour, and half the green of the page
        int rgb = page.getRGB(LEFT, ROW);
        assertThat(rgb & 0xFF).as("blue").isBetween(100, 155);
        assertThat((rgb >> 8) & 0xFF).as("green").isBetween(100, 155);
        assertThat((rgb >> 16) & 0xFF).as("red").isLessThan(20);
    }

    @Test
    void decodeArrayTurnsBlackAndWhiteAround() throws Exception {
        byte[] pdf = withImageChanged(pdfWithImage(Image.getInstance(40, 40, 1, 1, halves())),
                stream -> stream.put(PdfName.DECODE, new PdfArray(new int[]{1, 0})));

        BufferedImage page = render(pdf);
        assertColor(page, LEFT, WHITE, "the half of 0 bits");
        assertColor(page, RIGHT, BLACK, "the half of 1 bits");
    }

    /**
     * An image mask that is drawn as an image is a stencil for the fill colour.
     */
    @Test
    void imageMaskIsPaintedWithTheFillColour() throws Exception {
        Image mask = Image.getInstance(40, 40, 1, 1, halves());
        mask.makeMask();
        byte[] pdf = pdfWithImage(mask);
        assertThat(image(pdf).get(PdfName.IMAGEMASK)).as("the image must be an image mask").isNotNull();

        BufferedImage page = render(pdf);
        assertColor(page, LEFT, BLUE, "the half of 0 bits, which is painted");
        assertColor(page, RIGHT, GREEN, "the half of 1 bits, which is left as it is");
    }

    @Test
    void decodeArrayTurnsAnImageMaskAround() throws Exception {
        Image mask = Image.getInstance(40, 40, 1, 1, halves());
        mask.makeMask();
        mask.setInverted(true);

        BufferedImage page = render(pdfWithImage(mask));
        assertColor(page, LEFT, GREEN, "the half of 0 bits, which is left as it is");
        assertColor(page, RIGHT, BLUE, "the half of 1 bits, which is painted");
    }

    /**
     * A PNG with up to 16 colours has a palette with 1, 2 or 4 bits per pixel.
     */
    @Test
    void imagesWithAPaletteOfFewColoursAreDrawn() throws Exception {
        for (int bits : new int[]{1, 2, 4}) {
            byte[] pdf = pdfWithImage(Image.getInstance(palettePng(bits, -1)));
            assertThat(((PdfNumber) image(pdf).get(PdfName.BITSPERCOMPONENT)).intValue())
                    .as("the bits per component of the image").isEqualTo(bits);

            BufferedImage page = render(pdf);
            assertColor(page, LEFT, RED, "the left half with " + bits + " bits");
            assertColor(page, RIGHT, WHITE, "the right half with " + bits + " bits");
        }
    }

    @Test
    void transparentPaletteEntryOfAnImageWithFewColoursIsNotDrawn() throws Exception {
        // palette entry 1, which the right half has, is transparent
        byte[] pdf = pdfWithImage(Image.getInstance(palettePng(4, 1)));
        assertThat(image(pdf).get(PdfName.MASK)).as("the image must have a colour key mask").isNotNull();

        BufferedImage page = render(pdf);
        assertColor(page, LEFT, RED, "the opaque palette entry");
        assertColor(page, RIGHT, GREEN, "the transparent palette entry");
    }

    @Test
    void greyImageWithFourBitsIsDrawn() throws Exception {
        // samples 0 in the left half and 15 in the right half
        byte[] samples = new byte[20 * 40];
        for (int y = 0; y < 40; y++) {
            for (int x = 10; x < 20; x++) {
                samples[y * 20 + x] = (byte) 0xFF;
            }
        }
        BufferedImage page = render(pdfWithImage(Image.getInstance(40, 40, 1, 4, samples)));

        assertColor(page, LEFT, BLACK, "the half of the smallest sample");
        assertColor(page, RIGHT, WHITE, "the half of the largest sample");
    }

    @Test
    void softMaskWithFourBitsIsApplied() throws Exception {
        byte[] rgb = new byte[4 * 4 * 3];
        for (int i = 0; i < rgb.length; i += 3) {
            rgb[i] = (byte) 255;
        }
        Image image = Image.getInstance(4, 4, 3, 8, rgb);
        // 4 x 4 pixels of 4 bits: the left half is 0, which is transparent, and the right half is 15
        byte[] alpha = new byte[2 * 4];
        for (int y = 0; y < 4; y++) {
            alpha[y * 2 + 1] = (byte) 0xFF;
        }
        Image softMask = Image.getInstance(4, 4, 1, 4, alpha);
        softMask.makeMask();
        image.setImageMask(softMask);
        byte[] pdf = pdfWithImage(image);
        assertThat(image(pdf).get(PdfName.SMASK)).as("the image must have a soft mask").isNotNull();

        BufferedImage page = render(pdf);
        assertColor(page, LEFT, GREEN, "the transparent half");
        assertColor(page, RIGHT, RED, "the opaque half");
    }

    @Test
    void imageWithLessDataThanItsSizeIsNotDrawn() throws Exception {
        byte[] pdf = withImageChanged(pdfWithImage(Image.getInstance(40, 40, 1, 1, halves())), stream -> {
            stream.setData(new byte[7], true);
            stream.remove(PdfName.DECODEPARMS);
        });

        BufferedImage page = render(pdf);
        assertColor(page, LEFT, GREEN, "the page");
        assertColor(page, RIGHT, GREEN, "the page");
    }

    @Test
    void samplesAreUnpackedAndScaled() {
        // two rows of three samples of 2 bits, each row in its own byte: 0 1 2 and 3 3 0
        byte[] packed = {(byte) 0b00011000, (byte) 0b11110000};

        assertThat(OpenPdfCorePageRenderer.unpackSamples(packed, 3, 2, 1, 2, false))
                .containsExactly(0, 1, 2, 3, 3, 0);
        assertThat(OpenPdfCorePageRenderer.unpackSamples(packed, 3, 2, 1, 2, true))
                .containsExactly(0, 85, (byte) 170, (byte) 255, (byte) 255, 0);
        assertThat(OpenPdfCorePageRenderer.unpackSamples(packed, 3, 3, 1, 2, true))
                .as("data for two rows is not enough for three").isNull();
        assertThat(OpenPdfCorePageRenderer.holdsPackedRaster(packed, Integer.MAX_VALUE, Integer.MAX_VALUE, 4, 4))
                .isFalse();
    }

    /**
     * A PNG of 40 x 40 pixels with a palette: the left half has entry 0, which is red, and the right half has
     * entry 1, which is white.
     */
    private static byte[] palettePng(int bits, int transparentIndex) throws Exception {
        int size = 1 << bits;
        byte[] red = new byte[size];
        byte[] green = new byte[size];
        byte[] blue = new byte[size];
        red[0] = (byte) 255;
        red[1] = (byte) 255;
        green[1] = (byte) 255;
        blue[1] = (byte) 255;
        IndexColorModel palette = transparentIndex < 0 ? new IndexColorModel(bits, size, red, green, blue)
                : new IndexColorModel(bits, size, red, green, blue, transparentIndex);
        BufferedImage image = new BufferedImage(40, 40, BufferedImage.TYPE_BYTE_BINARY, palette);
        for (int y = 0; y < 40; y++) {
            for (int x = 20; x < 40; x++) {
                image.getRaster().setSample(x, y, 0, 1);
            }
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        return png.toByteArray();
    }

    private static byte[] pdfWithImage(Image image) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(new Rectangle(PAGE, PAGE))) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            PdfContentByte cb = writer.getDirectContent();
            cb.setRGBColorFillF(0f, 1f, 0f);
            cb.rectangle(0, 0, PAGE, PAGE);
            cb.fill();
            // the fill colour of an image mask
            cb.setRGBColorFillF(0f, 0f, 1f);
            cb.addImage(image, IMAGE_SIZE, 0f, 0f, IMAGE_SIZE, IMAGE_AT, IMAGE_AT);
        }
        return out.toByteArray();
    }

    /**
     * The image of a document, which is not the mask of another image.
     */
    private static PRStream image(byte[] pdf) throws Exception {
        try (PdfReader reader = new PdfReader(pdf)) {
            PRStream found = null;
            for (int i = 1; i < reader.getXrefSize(); i++) {
                if (reader.getPdfObject(i) instanceof PRStream stream
                        && PdfName.IMAGE.equals(stream.get(PdfName.SUBTYPE))
                        && (found == null || stream.get(PdfName.SMASK) != null)) {
                    found = stream;
                }
            }
            return found;
        }
    }

    private static byte[] withImageChanged(byte[] pdf, Consumer<PRStream> change) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(pdf)) {
            for (int i = 1; i < reader.getXrefSize(); i++) {
                if (reader.getPdfObject(i) instanceof PRStream stream
                        && PdfName.IMAGE.equals(stream.get(PdfName.SUBTYPE))) {
                    change.accept(stream);
                }
            }
            new PdfStamper(reader, out).close();
        }
        return out.toByteArray();
    }

    private static BufferedImage render(byte[] pdf) throws Exception {
        try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(pdf)) {
            return renderer.renderPage(1, 72f);
        }
    }

    private static void assertColor(BufferedImage page, int x, int expected, String what) {
        int rgb = page.getRGB(x, ROW);
        for (int shift = 16; shift >= 0; shift -= 8) {
            assertThat((rgb >> shift) & 0xFF)
                    .as("the colour of " + what + " is " + Integer.toHexString(rgb & 0xFFFFFF) + ", not "
                            + Integer.toHexString(expected))
                    .isCloseTo((expected >> shift) & 0xFF, org.assertj.core.data.Offset.offset(40));
        }
    }
}
