package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfString;

class ImageTest {

    // For performance testing, set this to something > 100
    private static final int PERFORMANCE_ITERATIONS = 1;


    @Test
    void shouldReturnImageForBase64DataPNG() throws Exception {
        final Image image = Image.getInstance(
                "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUAAAAFCAYAAACNbyblAAAAHElEQVQI12P4//8/w38GIAXDIBKE0DHxgljNBAAO9TXL0Y4OHwAAAABJRU5ErkJggg==");
        assertNotNull(image);
    }

    @Test
    void shouldReturnImageForBase64DataJPEG() throws Exception {
        final Image image = Image.getInstance(
                "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAZABkAAD/2wCEABQQEBkSGScXFycyJh8mMi4mJiYmLj41NTU1NT5EQUFBQUFBRERE"
                        + "REREREREREREREREREREREREREREREREREQBFRkZIBwgJhgYJjYmICY2RDYrKzZERERCNUJERERERERERERERERERERERERERERERERERE"
                        + "RERERERERERERERP/AABEIAAEAAQMBIgACEQEDEQH/xABMAAEBAAAAAAAAAAAAAAAAAAAABQEBAQAAAAAAAAAAAAAAAAAABQYQAQAAAAAA"
                        + "AAAAAAAAAAAAAAARAQAAAAAAAAAAAAAAAAAAAAD/2gAMAwEAAhEDEQA/AJQA9Yv/2Q==");
        assertNotNull(image);
    }


    @Test
    void shouldReturnImageWithUrlForUrl() throws Exception {
        final Image image = Image.getInstance(ClassLoader.getSystemResource("H.gif"));
        assertNotNull(image.getUrl());
    }

    @Test
    void shouldReturnImageWithUrlForPath() throws Exception {
        String fileName = "src/test/resources/H.gif";
        final Image image = Image.getInstance(fileName);
        assertNotNull(image.getUrl());
    }

    @Test
    void shouldReturnImageWithUrlFromClasspath() throws Exception {
        String fileName = "H.gif";
        final Image image = Image.getInstanceFromClasspath(fileName);
        assertNotNull(image.getUrl());
    }

    @Test
    void shouldReturnImageWithoutUrl() throws IOException {
        byte[] imageBytes = readFileBytes();
        Image image = Image.getInstance(imageBytes);
        assertNotNull(image);
        assertNull(image.getUrl());
        assertThat(image.getRawData()).isNotEmpty();
    }

    @Test
    void performanceTestPngFilename() throws IOException {
        long start = System.nanoTime();
        Image image = null;
        for (int i = 0; i < PERFORMANCE_ITERATIONS; i++) {
            String fileName = "src/test/resources/imageTest/ImageTest.png";
            image = Image.getInstance(fileName);
        }
        long deltaMillis = (System.nanoTime() - start) / 1_000_000 / PERFORMANCE_ITERATIONS;
        if (PERFORMANCE_ITERATIONS > 1) {
            System.out.format("Load PNG ~time after %d iterations %d ms%n", PERFORMANCE_ITERATIONS, deltaMillis);
        }
        assertNotNull(image);
        assertThat(image.getRawData()).isNotEmpty();
    }

    @Test
    void performanceTestJpgWithFilename() throws IOException {
        long start = System.nanoTime();
        Image image = null;
        for (int i = 0; i < PERFORMANCE_ITERATIONS; i++) {
            String fileName = "src/test/resources/imageTest/ImageTest.jpg";
            image = Image.getInstance(fileName);
        }
        long deltaMillis = (System.nanoTime() - start) / 1_000_000 / PERFORMANCE_ITERATIONS;
        if (PERFORMANCE_ITERATIONS > 1) {
            System.out.format("Load JPG ~time after %d iterations %d ms%n", PERFORMANCE_ITERATIONS, deltaMillis);
        }
        assertNotNull(image.getUrl());
        assertThat(image.getRawData()).isNotEmpty();
    }

    @Test
    void performanceTestGifWithFilename() throws IOException {
        long start = System.nanoTime();
        Image image = null;
        for (int i = 0; i < PERFORMANCE_ITERATIONS; i++) {
            String fileName = "src/test/resources/imageTest/ImageTest.gif";
            image = Image.getInstance(fileName);
        }
        long deltaMillis = (System.nanoTime() - start) / 1_000_000 / PERFORMANCE_ITERATIONS;
        if (PERFORMANCE_ITERATIONS > 1) {
            System.out.format("Load GIF ~time after %d iterations %d ms%n", PERFORMANCE_ITERATIONS, deltaMillis);
        }
        // The time is not asserted: the first load in a new JVM depends on the machine that runs the test.
        assertNotNull(image.getUrl());
        assertThat(image.getRawData()).isNotEmpty();
    }

    private byte[] readFileBytes() throws IOException {
        byte[] bytes = null;
        try (InputStream stream = this.getClass().getResourceAsStream("/imageTest/ImageTest.png")) {
            if (stream != null) {
                bytes = stream.readAllBytes();
            }
        }
        return bytes;
    }

    @Test
    void shouldDetectIndexedColorGif() throws Exception {
        // Load H.gif which is an indexed color GIF
        String fileName = "src/test/resources/H.gif";
        Image image = Image.getInstance(fileName);

        assertNotNull(image);
        // colorspace should be 1 for indexed images (not 3 for RGB)
        assertThat(image.getColorspace()).isEqualTo(1);

        // Verify that additional colorspace info is set for indexed images
        assertThat(image.getAdditional()).isNotNull();
        assertThat(image.getAdditional().get(PdfName.COLORSPACE)).isNotNull();
    }

    @Test
    void shouldDetectIndexedColorFromBufferedImage() throws Exception {
        // Create an indexed color BufferedImage programmatically
        int width = 10;
        int height = 10;

        // Create a simple 4-color palette (red, green, blue, black)
        byte[] reds = {(byte) 255, 0, 0, 0};
        byte[] greens = {0, (byte) 255, 0, 0};
        byte[] blues = {0, 0, (byte) 255, 0};

        IndexColorModel colorModel = new IndexColorModel(
                2, // 2 bits per pixel (4 colors)
                4, // 4 colors in palette
                reds, greens, blues
        );

        BufferedImage bufferedImage = new BufferedImage(
                width, height, BufferedImage.TYPE_BYTE_INDEXED, colorModel
        );

        // Fill with some pattern
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                bufferedImage.getRaster().setSample(x, y, 0, (x + y) % 4);
            }
        }

        // Convert to Image
        Image image = Image.getInstance(bufferedImage, null);

        assertNotNull(image);
        // Should be indexed (colorspace = 1), not RGB (colorspace = 3)
        assertThat(image.getColorspace()).isEqualTo(1);

        // Verify that additional colorspace info is set
        assertThat(image.getAdditional()).isNotNull();
        assertThat(image.getAdditional().get(PdfName.COLORSPACE)).isNotNull();
    }

    @Test
    void shouldFallbackToRgbWhenIndexedColorHasTransparency() throws Exception {
        int width = 10;
        int height = 10;

        byte[] reds = {(byte) 255, 0, 0, 0};
        byte[] greens = {0, (byte) 255, 0, 0};
        byte[] blues = {0, 0, (byte) 255, 0};
        byte[] alphas = {0, (byte) 128, (byte) 255, (byte) 255};

        IndexColorModel colorModel = new IndexColorModel(
                2,
                4,
                reds, greens, blues, alphas
        );

        BufferedImage bufferedImage = new BufferedImage(
                width, height, BufferedImage.TYPE_BYTE_INDEXED, colorModel
        );

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                bufferedImage.getRaster().setSample(x, y, 0, (x + y) % 4);
            }
        }

        Image image = Image.getInstance(bufferedImage, null);

        assertNotNull(image);
        assertThat(image.getColorspace()).isEqualTo(3);
        assertThat(image.getImageMask()).isNotNull();
        assertThat(image.getImageMask().isMask()).isTrue();
        assertThat(image.isSmask()).isTrue();
    }

    @Test
    void shouldPreservePaletteFor1BitIndexedImage() throws Exception {
        // Palette with index 0 = white, index 1 = black, as produced when reading a
        // bilevel TIFF with PhotometricInterpretation "WhiteIsZero" (issue #1534)
        byte[] whiteBlack = {(byte) 255, 0};
        IndexColorModel colorModel = new IndexColorModel(1, 2, whiteBlack, whiteBlack, whiteBlack);
        BufferedImage bufferedImage = new BufferedImage(16, 16, BufferedImage.TYPE_BYTE_BINARY, colorModel);
        Graphics2D g = bufferedImage.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 16, 16);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 8, 16);
        g.dispose();

        Image image = Image.getInstance(bufferedImage, null);

        // Must stay a raw 1-bit indexed image; CCITT encoding would drop the palette and invert the colors
        assertThat(image.getBpc()).isEqualTo(1);
        assertThat(image.getColorspace()).isEqualTo(1);
        assertImageMatches(bufferedImage, image);
    }

    @Test
    void shouldRenderBlackAndWhitePngWithCorrectColors() throws Exception {
        // Black text on white background, encoded to PNG bytes as in issue #1534
        BufferedImage bufferedImage = new BufferedImage(16, 16, BufferedImage.TYPE_BYTE_BINARY);
        Graphics2D g = bufferedImage.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 16, 16);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 8, 16);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(bufferedImage, "png", baos);

        Image image = Image.getInstance(baos.toByteArray());

        assertThat(image.getBpc()).isEqualTo(1);
        assertImageMatches(bufferedImage, image);
    }

    /**
     * Resolves each pixel of a raw 1-bit indexed {@link Image} through its palette and compares it to the
     * corresponding pixel of the original {@link BufferedImage}.
     */
    private static void assertImageMatches(BufferedImage expected, Image image) {
        PdfArray colorspace = (PdfArray) image.getAdditional().get(PdfName.COLORSPACE);
        assertThat(colorspace).isNotNull();
        assertThat(colorspace.getPdfObject(0)).isEqualTo(PdfName.INDEXED);
        byte[] palette = ((PdfString) colorspace.getPdfObject(3)).getBytes();

        byte[] data = image.getRawData();
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int rowStride = (width + 7) / 8;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = (data[y * rowStride + x / 8] >> (7 - x % 8)) & 1;
                int rgb = 0xff000000
                        | ((palette[index * 3] & 0xff) << 16)
                        | ((palette[index * 3 + 1] & 0xff) << 8)
                        | (palette[index * 3 + 2] & 0xff);
                assertThat(rgb)
                        .as("pixel at (%d, %d)", x, y)
                        .isEqualTo(expected.getRGB(x, y));
            }
        }
    }

}
