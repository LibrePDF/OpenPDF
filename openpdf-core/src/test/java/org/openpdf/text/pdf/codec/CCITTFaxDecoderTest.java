package org.openpdf.text.pdf.codec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import javax.imageio.plugins.tiff.TIFFTag;
import javax.imageio.stream.ImageOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Image;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

/**
 * {@link CCITTFaxDecoder} is checked against two encoders: {@link CCITTG4Encoder} of OpenPDF, and the TIFF writer
 * of the JDK, which writes Group 3 with one- and two-dimensional coding and Group 4.
 */
class CCITTFaxDecoderTest {

    private static final int TAG_COMPRESSION = 259;
    private static final int TAG_FILL_ORDER = 266;
    private static final int TAG_STRIP_OFFSETS = 273;
    private static final int TAG_ROWS_PER_STRIP = 278;
    private static final int TAG_STRIP_BYTE_COUNTS = 279;

    /**
     * Rows of pixels, 1 for black, with text-like runs, noise, long runs, empty rows and full rows.
     */
    private static boolean[][] picture(int width, int height, long seed) {
        Random random = new Random(seed);
        boolean[][] pixels = new boolean[height][width];
        for (int y = 0; y < height; y++) {
            int kind = y % 9;
            if (kind == 0) {
                continue;
            }
            if (kind == 1) {
                java.util.Arrays.fill(pixels[y], true);
                continue;
            }
            if (kind == 2 && y > 0) {
                // the same as the row above, which two-dimensional coding writes with one bit per change
                pixels[y] = pixels[y - 1].clone();
                continue;
            }
            int x = kind == 3 ? 0 : random.nextInt(Math.max(1, width / 4));
            boolean black = kind == 4;
            while (x < width) {
                int run = kind == 5 ? 1 + random.nextInt(3) : 1 + random.nextInt(Math.max(2, width / 3));
                for (int i = x; i < Math.min(width, x + run); i++) {
                    pixels[y][i] = black;
                }
                x += run;
                black = !black;
            }
        }
        return pixels;
    }

    /**
     * Packs pixels with one bit per pixel and rows that start at a byte boundary.
     */
    private static byte[] pack(boolean[][] pixels, boolean blackIs1) {
        int width = pixels[0].length;
        int rowBytes = (width + 7) / 8;
        byte[] packed = new byte[rowBytes * pixels.length];
        for (int y = 0; y < pixels.length; y++) {
            for (int x = 0; x < width; x++) {
                if (pixels[y][x] == blackIs1) {
                    packed[y * rowBytes + (x >> 3)] |= (byte) (0x80 >> (x & 7));
                }
            }
        }
        return packed;
    }

    private static void assertPixels(byte[] decoded, boolean[][] pixels, boolean blackIs1) {
        int width = pixels[0].length;
        int rowBytes = (width + 7) / 8;
        assertThat(decoded).hasSize(rowBytes * pixels.length);
        for (int y = 0; y < pixels.length; y++) {
            for (int x = 0; x < width; x++) {
                boolean bit = (decoded[y * rowBytes + (x >> 3)] & (0x80 >> (x & 7))) != 0;
                if (bit != (pixels[y][x] == blackIs1)) {
                    throw new AssertionError("pixel " + x + "," + y + " of " + width + "x" + pixels.length
                            + " is " + (bit == blackIs1 ? "black" : "white"));
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 7, 8, 9, 31, 64, 65, 200, 1728, 2600, 6001})
    void decodesGroup4OfTheEncoderOfOpenPdf(int width) throws IOException {
        boolean[][] pixels = picture(width, 40, width);
        byte[] encoded = CCITTG4Encoder.compress(pack(pixels, true), width, pixels.length);

        assertPixels(CCITTFaxDecoder.decode(encoded, width, pixels.length, -1, false, true), pixels, true);
        assertPixels(CCITTFaxDecoder.decode(encoded, width, pixels.length, -1, false, false), pixels, false);
        // without the number of rows, the rows up to the end of the data are decoded
        assertPixels(CCITTFaxDecoder.decode(encoded, width, 0, -1, false, true), pixels, true);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 9, 65, 200, 1728, 2600})
    void decodesGroup4OfTheJdk(int width) throws IOException {
        boolean[][] pixels = picture(width, 37, 100 + width);
        Strip strip = tiffStrip(pixels, "CCITT T.6", 0);

        assertPixels(CCITTFaxDecoder.decode(strip.data, width, pixels.length, -1, false, true), pixels, true);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 9, 65, 200, 1728, 2600})
    void decodesGroup3OneDimensionalOfTheJdk(int width) throws IOException {
        boolean[][] pixels = picture(width, 37, 200 + width);
        Strip strip = tiffStrip(pixels, "CCITT T.4", 0);

        assertPixels(CCITTFaxDecoder.decode(strip.data, width, pixels.length, 0, false, true), pixels, true);
        assertPixels(CCITTFaxDecoder.decode(strip.data, width, 0, 0, false, true), pixels, true);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 9, 65, 200, 1728, 2600})
    void decodesGroup3TwoDimensionalOfTheJdk(int width) throws IOException {
        boolean[][] pixels = picture(width, 37, 300 + width);
        // bit 0 of T4Options: two-dimensional coding
        Strip strip = tiffStrip(pixels, "CCITT T.4", 1);
        if (width > 8) {
            assertThat(strip.data).as("two-dimensional coding is not the one-dimensional coding")
                    .isNotEqualTo(tiffStrip(pixels, "CCITT T.4", 0).data);
        }

        assertPixels(CCITTFaxDecoder.decode(strip.data, width, pixels.length, 4, false, true), pixels, true);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 9, 65, 200, 1728, 2600})
    void decodesByteAlignedRowsWithoutEndOfLineOfTheJdk(int width) throws IOException {
        boolean[][] pixels = picture(width, 37, 400 + width);
        // the modified Huffman compression of TIFF: one-dimensional rows that start at a byte boundary
        Strip strip = tiffStrip(pixels, "CCITT RLE", 0);

        assertPixels(CCITTFaxDecoder.decode(strip.data, width, pixels.length, 0, true, true), pixels, true);
    }

    @Test
    void rowsAfterTheEndOfTheDataAreWhite() throws IOException {
        int width = 100;
        boolean[][] pixels = picture(width, 20, 5);
        byte[] encoded = CCITTG4Encoder.compress(pack(pixels, true), width, pixels.length);
        boolean[][] expected = new boolean[30][width];
        System.arraycopy(pixels, 0, expected, 0, pixels.length);

        assertPixels(CCITTFaxDecoder.decode(encoded, width, 30, -1, false, true), expected, true);
        assertPixels(CCITTFaxDecoder.decode(encoded, width, 30, -1, false, false), expected, false);
    }

    @Test
    void damagedDataGivesRowsOfTheRightSizeAndNoOtherException() throws IOException {
        Random random = new Random(42);
        int width = 300;
        boolean[][] pixels = picture(width, 50, 7);
        byte[] valid = CCITTG4Encoder.compress(pack(pixels, true), width, pixels.length);
        for (int i = 0; i < 3000; i++) {
            byte[] data;
            if (i % 3 == 0) {
                data = new byte[random.nextInt(200)];
                random.nextBytes(data);
            } else {
                data = java.util.Arrays.copyOf(valid, i % 3 == 1 ? valid.length : random.nextInt(valid.length));
                for (int flips = 1 + random.nextInt(4); flips > 0 && data.length > 0; flips--) {
                    data[random.nextInt(data.length)] ^= (byte) (1 << random.nextInt(8));
                }
            }
            int k = random.nextInt(3) - 1;
            boolean align = random.nextBoolean();
            assertThat(CCITTFaxDecoder.decode(data, width, 50, k, align, true)).hasSize(50 * 38);
            assertThat(CCITTFaxDecoder.decode(data, width, 0, k, align, false).length % 38).isZero();
        }
    }

    @Test
    void sizeOfTheResultIsLimited() {
        byte[] data = new byte[100];
        assertThatThrownBy(() -> CCITTFaxDecoder.decode(data, 0, 10, -1, false, false))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> CCITTFaxDecoder.decode(data, CCITTFaxDecoder.MAX_COLUMNS + 1, 10, -1, false, false))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> CCITTFaxDecoder.decode(data, CCITTFaxDecoder.MAX_COLUMNS, 1 << 20, -1, false, false))
                .isInstanceOf(IOException.class);
    }

    @Test
    void rowsWithoutANumberOfRowsAreLimitedToTheData() throws IOException {
        // in Group 4 one bit is a row that is the same as the row above: 800 rows from 100 bytes
        byte[] data = new byte[100];
        java.util.Arrays.fill(data, (byte) 0xFF);
        byte[] decoded = CCITTFaxDecoder.decode(data, 10000, 0, -1, false, false);

        assertThat(decoded).hasSize(800 * 1250);
    }

    @Test
    void pdfReaderDecodesTheStreamOfAnImageWithCcittFaxDecode() throws Exception {
        int width = 61;
        boolean[][] pixels = picture(width, 23, 9);
        // OpenPDF writes an image of one bit per pixel with Group 4, and with BlackIs1
        Image image = Image.getInstance(width, pixels.length, 1, 1, pack(pixels, true));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(image);
        }
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PRStream stream = null;
            for (int i = 1; i < reader.getXrefSize(); i++) {
                if (reader.getPdfObject(i) instanceof PRStream candidate
                        && PdfName.IMAGE.equals(candidate.get(PdfName.SUBTYPE))) {
                    stream = candidate;
                }
            }
            assertThat(stream).as("the image of the document").isNotNull();
            assertThat(stream.get(PdfName.FILTER)).isEqualTo(PdfName.CCITTFAXDECODE);

            assertPixels(PdfReader.getStreamBytes(stream), pixels, true);
        }
    }

    private record Strip(byte[] data) {

    }

    /**
     * Writes the pixels as a TIFF file with the JDK and returns the encoded data of its strip.
     */
    private static Strip tiffStrip(boolean[][] pixels, String compression, int t4Options) throws IOException {
        int width = pixels[0].length;
        BufferedImage image = new BufferedImage(width, pixels.length, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < pixels.length; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, pixels[y][x] ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("tiff").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionType(compression);
        IIOMetadata metadata = writer.getDefaultImageMetadata(
                ImageTypeSpecifier.createFromRenderedImage(image), param);
        TIFFDirectory directory = TIFFDirectory.createFromMetadata(metadata);
        BaselineTIFFTagSet tags = BaselineTIFFTagSet.getInstance();
        directory.addTIFFField(new TIFFField(tags.getTag(BaselineTIFFTagSet.TAG_ROWS_PER_STRIP), pixels.length));
        if ("CCITT T.4".equals(compression)) {
            directory.addTIFFField(new TIFFField(tags.getTag(BaselineTIFFTagSet.TAG_T4_OPTIONS), TIFFTag.TIFF_LONG,
                    1, new long[]{t4Options}));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, directory.getAsMetadata()), param);
        } finally {
            writer.dispose();
        }
        return readStrip(out.toByteArray(), pixels.length);
    }

    private static Strip readStrip(byte[] tiff, int height) {
        ByteBuffer buffer = ByteBuffer.wrap(tiff);
        buffer.order(tiff[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int directory = buffer.getInt(4);
        int entries = buffer.getShort(directory) & 0xFFFF;
        Map<Integer, long[]> fields = new HashMap<>();
        for (int i = 0; i < entries; i++) {
            int at = directory + 2 + i * 12;
            int tag = buffer.getShort(at) & 0xFFFF;
            int type = buffer.getShort(at + 2) & 0xFFFF;
            int count = buffer.getInt(at + 4);
            // only values that are in the entry itself are needed here
            long value = type == 3 ? buffer.getShort(at + 8) & 0xFFFF : buffer.getInt(at + 8) & 0xFFFFFFFFL;
            fields.put(tag, new long[]{count, value});
        }
        assertThat(fields.get(TAG_COMPRESSION)[1]).as("a CCITT compression").isBetween(2L, 4L);
        assertThat(fields.get(TAG_ROWS_PER_STRIP)[1]).as("the rows of the strip").isGreaterThanOrEqualTo(height);
        assertThat(fields.get(TAG_STRIP_OFFSETS)[0]).as("the number of strips").isEqualTo(1);
        assertThat(fields.containsKey(TAG_FILL_ORDER) ? fields.get(TAG_FILL_ORDER)[1] : 1)
                .as("the most significant bit first").isEqualTo(1);
        int offset = (int) fields.get(TAG_STRIP_OFFSETS)[1];
        int length = (int) fields.get(TAG_STRIP_BYTE_COUNTS)[1];
        return new Strip(java.util.Arrays.copyOfRange(tiff, offset, offset + length));
    }
}
