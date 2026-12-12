package org.openpdf.renderer.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Image;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfBoolean;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.PdfWriter;

/**
 * The {@code /Mask} of an image: colour key masking, with an array of colour ranges, and explicit
 * masking, with an image mask of one bit per pixel. Every test draws an image on a green page and
 * checks that the green shows where the image is masked and the image shows where it is not.
 */
class OpenPdfCoreRendererImageMaskTest {

    private static final float PAGE = 300f;
    private static final float IMAGE_AT = 50f;
    private static final float IMAGE_SIZE = 200f;
    /**
     * The middle row of the image on a page rendered at 72 dpi.
     */
    private static final int ROW = 150;

    /**
     * An AWT image whose pixels are either opaque or fully transparent is written by
     * {@code Image.getInstance(java.awt.Image, Color)} with a colour key mask. Before, the
     * transparent part was drawn black.
     */
    @Test
    void transparentPartOfAwtImageIsNotDrawn() throws Exception {
        BufferedImage argb = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 40; y++) {
            for (int x = 20; x < 40; x++) {
                argb.setRGB(x, y, 0xFFFF0000);
            }
        }
        byte[] pdf = pdfWithImage(Image.getInstance((java.awt.Image) argb, null));
        assertThat(maskOfImage(pdf)).as("the image must have a colour key mask").isInstanceOf(PdfArray.class);

        BufferedImage page = render(pdf);
        assertGreen(page, 100, "the transparent half");
        assertRed(page, 200, "the opaque half");
    }

    @Test
    void pixelsInTheColourRangesAreNotDrawn() throws Exception {
        // three columns: white, almost white and red
        int size = 30;
        byte[] rgb = new byte[size * size * 3];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int at = (y * size + x) * 3;
                int column = x / 10;
                rgb[at] = (byte) (column == 0 ? 255 : column == 1 ? 248 : 255);
                rgb[at + 1] = (byte) (column == 0 ? 255 : column == 1 ? 250 : 0);
                rgb[at + 2] = (byte) (column == 0 ? 255 : column == 1 ? 252 : 0);
            }
        }
        Image image = Image.getInstance(size, size, 3, 8, rgb, new int[]{240, 255, 240, 255, 240, 255});
        BufferedImage page = render(pdfWithImage(image));

        assertGreen(page, 80, "white, which is in the ranges");
        assertGreen(page, 150, "almost white, which is in the ranges");
        assertRed(page, 220, "red, whose green and blue components are outside the ranges");
    }

    @Test
    void rangeOfAnIndexedImageIsARangeOfPaletteIndices() throws Exception {
        // palette entry 7 is transparent and has the same red as entry 3
        byte[] red = new byte[256];
        byte[] green = new byte[256];
        byte[] blue = new byte[256];
        red[3] = (byte) 255;
        red[7] = (byte) 255;
        IndexColorModel palette = new IndexColorModel(8, 256, red, green, blue, 7);
        BufferedImage indexed = new BufferedImage(40, 40, BufferedImage.TYPE_BYTE_INDEXED, palette);
        byte[] row = new byte[40];
        Arrays.fill(row, 0, 20, (byte) 7);
        Arrays.fill(row, 20, 40, (byte) 3);
        for (int y = 0; y < 40; y++) {
            indexed.getRaster().setDataElements(0, y, 40, 1, row);
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(indexed, "png", png);
        byte[] pdf = pdfWithImage(Image.getInstance(png.toByteArray()));
        assertThat(maskOfImage(pdf)).as("the image must have a colour key mask").isInstanceOf(PdfArray.class);
        assertThat(((PdfArray) maskOfImage(pdf)).size()).as("one range, for the palette index").isEqualTo(2);

        BufferedImage page = render(pdf);
        assertGreen(page, 100, "the transparent palette entry");
        assertRed(page, 200, "the opaque palette entry of the same colour");
    }

    @Test
    void pixelsThatAnImageMaskLeavesOutAreNotDrawn() throws Exception {
        BufferedImage page = render(pdfWithImageMask(false));

        assertGreen(page, 100, "the half where the mask is 1");
        assertRed(page, 200, "the half where the mask is 0");
    }

    @Test
    void decodeArrayOfAnImageMaskTurnsItAround() throws Exception {
        BufferedImage page = render(pdfWithImageMask(true));

        assertRed(page, 100, "the half where the mask is 1");
        assertGreen(page, 200, "the half where the mask is 0");
    }

    /**
     * OpenPDF writes an image mask with CCITT Group 4 compression.
     */
    @Test
    void imageMaskWithCcittCompressionIsApplied() throws Exception {
        Image image = redImage();
        byte[] bits = new byte[2 * 8];
        for (int y = 0; y < 8; y++) {
            bits[y * 2] = (byte) 0xFF;
        }
        Image mask = Image.getInstance(16, 8, 1, 1, bits);
        mask.makeMask();
        image.setImageMask(mask);
        BufferedImage page = render(pdfWithImage(image));

        assertGreen(page, 100, "the half where the mask is 1");
        assertRed(page, 200, "the half where the mask is 0");
    }

    @Test
    void imageMaskWithLessDataThanItsSizeIsIgnored() throws Exception {
        byte[] pdf = withImageChanged(pdfWithImageMask(false),
                image -> ((PRStream) PdfReader.getPdfObject(image.get(PdfName.MASK))).setData(new byte[3], true));
        BufferedImage page = render(pdf);

        assertRed(page, 100, "the image");
        assertRed(page, 200, "the image");
    }

    @Test
    void maskWithTheWrongNumberOfRangesIsIgnored() throws Exception {
        // one range for an image with three components
        byte[] pdf = withImageChanged(pdfWithImage(redImage()),
                image -> image.put(PdfName.MASK, new PdfArray(new int[]{0, 255})));
        BufferedImage page = render(pdf);

        assertRed(page, 100, "the image");
        assertRed(page, 200, "the image");
    }

    @Test
    void softMaskIsUsedInPlaceOfMask() throws Exception {
        // a soft mask that is opaque everywhere, and a colour key mask that masks out every pixel
        Image image = redImage();
        byte[] opaque = new byte[4 * 4];
        Arrays.fill(opaque, (byte) 255);
        Image softMask = Image.getInstance(4, 4, 1, 8, opaque);
        softMask.makeMask();
        image.setImageMask(softMask);
        byte[] pdf = withImageChanged(pdfWithImage(image), stream -> {
            if (stream.get(PdfName.SMASK) != null) {
                stream.put(PdfName.MASK, new PdfArray(new int[]{0, 255, 0, 255, 0, 255}));
            }
        });
        BufferedImage page = render(pdf);

        assertRed(page, 100, "the image");
        assertRed(page, 200, "the image");
    }

    private static Image redImage() throws Exception {
        byte[] rgb = new byte[4 * 4 * 3];
        for (int i = 0; i < rgb.length; i += 3) {
            rgb[i] = (byte) 255;
        }
        return Image.getInstance(4, 4, 3, 8, rgb);
    }

    /**
     * A document with a red image of 4 x 4 pixels that has an image mask of 16 x 8 pixels, which is
     * scaled to the image. The left half of the mask is 1 and the right half is 0. OpenPDF writes an
     * image mask with CCITT compression, which is replaced here by the same bits with Flate compression.
     */
    private static byte[] pdfWithImageMask(boolean inverted) throws Exception {
        Image image = redImage();
        byte[] bits = new byte[2 * 8];
        for (int y = 0; y < 8; y++) {
            bits[y * 2] = (byte) 0xFF;
        }
        Image mask = Image.getInstance(16, 8, 1, 1, bits);
        mask.makeMask();
        mask.setInverted(inverted);
        image.setImageMask(mask);
        return withImageChanged(pdfWithImage(image), stream -> {
            if (PdfReader.getPdfObject(stream.get(PdfName.MASK)) instanceof PRStream maskStream) {
                maskStream.setData(bits, true);
                maskStream.remove(PdfName.DECODEPARMS);
            }
        });
    }

    /**
     * Changes the image XObjects of a document.
     */
    private static byte[] withImageChanged(byte[] pdf, Consumer<PRStream> change) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(pdf)) {
            for (int i = 1; i < reader.getXrefSize(); i++) {
                if (reader.getPdfObject(i) instanceof PRStream stream
                        && PdfName.IMAGE.equals(stream.get(PdfName.SUBTYPE))
                        && !PdfBoolean.PDFTRUE.equals(stream.get(PdfName.IMAGEMASK))) {
                    change.accept(stream);
                }
            }
            new PdfStamper(reader, out).close();
        }
        return out.toByteArray();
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
            cb.addImage(image, IMAGE_SIZE, 0f, 0f, IMAGE_SIZE, IMAGE_AT, IMAGE_AT);
        }
        return out.toByteArray();
    }

    /**
     * The {@code /Mask} of the image of the document that has one.
     */
    private static PdfObject maskOfImage(byte[] pdf) throws Exception {
        try (PdfReader reader = new PdfReader(pdf)) {
            for (int i = 1; i < reader.getXrefSize(); i++) {
                if (reader.getPdfObject(i) instanceof PRStream stream
                        && PdfName.IMAGE.equals(stream.get(PdfName.SUBTYPE)) && stream.get(PdfName.MASK) != null) {
                    return PdfReader.getPdfObject(stream.get(PdfName.MASK));
                }
            }
        }
        return null;
    }

    private static BufferedImage render(byte[] pdf) throws Exception {
        try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(pdf)) {
            return renderer.renderPage(1, 72f);
        }
    }

    private static void assertGreen(BufferedImage page, int x, String what) {
        int rgb = page.getRGB(x, ROW);
        assertThat((rgb >> 8) & 0xFF).as("the page must show through " + what).isGreaterThan(200);
        assertThat((rgb >> 16) & 0xFF).as("the image must not be drawn in " + what).isLessThan(60);
    }

    private static void assertRed(BufferedImage page, int x, String what) {
        int rgb = page.getRGB(x, ROW);
        assertThat((rgb >> 16) & 0xFF).as("the image must be drawn in " + what).isGreaterThan(200);
        assertThat((rgb >> 8) & 0xFF).as("the page must not show through " + what).isLessThan(60);
    }
}
