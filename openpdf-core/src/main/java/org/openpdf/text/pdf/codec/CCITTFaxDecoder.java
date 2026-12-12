package org.openpdf.text.pdf.codec;

import java.io.IOException;
import java.util.Arrays;

/**
 * Decodes data in the CCITT fax formats of the {@code CCITTFaxDecode} filter (ISO 32000-1, 7.4.6): Group 4
 * (ITU-T T.6), which most scanned documents use, and Group 3 with one-dimensional and with mixed one- and
 * two-dimensional coding (ITU-T T.4).
 * <p>
 * The result has one bit per pixel, and every row starts at a byte boundary. The data is untrusted: a code that is
 * not valid ends the decoding, and the rows that follow are white, as in other readers. The size of the result is
 * limited, because a few bytes of fax data can stand for any number of pixels.
 *
 * @since 4.0.1
 */
public final class CCITTFaxDecoder {

    /**
     * The largest number of pixels in a row.
     */
    public static final int MAX_COLUMNS = 1 << 20;

    /**
     * The largest size of the decoded data in bytes, which is 2 gigapixels.
     */
    public static final int MAX_DECODED_SIZE = 1 << 28;

    private static final int LOOKUP_BITS = 13;
    private static final int EOL_BITS = 12;

    /**
     * The codes of the white runs as bit length, code and run length (ITU-T T.4, tables 2 and 3).
     */
    private static final int[] WHITE_CODES = {
            8, 0x35, 0, 6, 0x7, 1, 4, 0x7, 2, 4, 0x8, 3,
            4, 0xB, 4, 4, 0xC, 5, 4, 0xE, 6, 4, 0xF, 7,
            5, 0x13, 8, 5, 0x14, 9, 5, 0x7, 10, 5, 0x8, 11,
            6, 0x8, 12, 6, 0x3, 13, 6, 0x34, 14, 6, 0x35, 15,
            6, 0x2A, 16, 6, 0x2B, 17, 7, 0x27, 18, 7, 0xC, 19,
            7, 0x8, 20, 7, 0x17, 21, 7, 0x3, 22, 7, 0x4, 23,
            7, 0x28, 24, 7, 0x2B, 25, 7, 0x13, 26, 7, 0x24, 27,
            7, 0x18, 28, 8, 0x2, 29, 8, 0x3, 30, 8, 0x1A, 31,
            8, 0x1B, 32, 8, 0x12, 33, 8, 0x13, 34, 8, 0x14, 35,
            8, 0x15, 36, 8, 0x16, 37, 8, 0x17, 38, 8, 0x28, 39,
            8, 0x29, 40, 8, 0x2A, 41, 8, 0x2B, 42, 8, 0x2C, 43,
            8, 0x2D, 44, 8, 0x4, 45, 8, 0x5, 46, 8, 0xA, 47,
            8, 0xB, 48, 8, 0x52, 49, 8, 0x53, 50, 8, 0x54, 51,
            8, 0x55, 52, 8, 0x24, 53, 8, 0x25, 54, 8, 0x58, 55,
            8, 0x59, 56, 8, 0x5A, 57, 8, 0x5B, 58, 8, 0x4A, 59,
            8, 0x4B, 60, 8, 0x32, 61, 8, 0x33, 62, 8, 0x34, 63,
            5, 0x1B, 64, 5, 0x12, 128, 6, 0x17, 192, 7, 0x37, 256,
            8, 0x36, 320, 8, 0x37, 384, 8, 0x64, 448, 8, 0x65, 512,
            8, 0x68, 576, 8, 0x67, 640, 9, 0xCC, 704, 9, 0xCD, 768,
            9, 0xD2, 832, 9, 0xD3, 896, 9, 0xD4, 960, 9, 0xD5, 1024,
            9, 0xD6, 1088, 9, 0xD7, 1152, 9, 0xD8, 1216, 9, 0xD9, 1280,
            9, 0xDA, 1344, 9, 0xDB, 1408, 9, 0x98, 1472, 9, 0x99, 1536,
            9, 0x9A, 1600, 6, 0x18, 1664, 9, 0x9B, 1728, 11, 0x8, 1792,
            11, 0xC, 1856, 11, 0xD, 1920, 12, 0x12, 1984, 12, 0x13, 2048,
            12, 0x14, 2112, 12, 0x15, 2176, 12, 0x16, 2240, 12, 0x17, 2304,
            12, 0x1C, 2368, 12, 0x1D, 2432, 12, 0x1E, 2496, 12, 0x1F, 2560
    };

    /**
     * The codes of the black runs as bit length, code and run length (ITU-T T.4, tables 2 and 3).
     */
    private static final int[] BLACK_CODES = {
            10, 0x37, 0, 3, 0x2, 1, 2, 0x3, 2, 2, 0x2, 3,
            3, 0x3, 4, 4, 0x3, 5, 4, 0x2, 6, 5, 0x3, 7,
            6, 0x5, 8, 6, 0x4, 9, 7, 0x4, 10, 7, 0x5, 11,
            7, 0x7, 12, 8, 0x4, 13, 8, 0x7, 14, 9, 0x18, 15,
            10, 0x17, 16, 10, 0x18, 17, 10, 0x8, 18, 11, 0x67, 19,
            11, 0x68, 20, 11, 0x6C, 21, 11, 0x37, 22, 11, 0x28, 23,
            11, 0x17, 24, 11, 0x18, 25, 12, 0xCA, 26, 12, 0xCB, 27,
            12, 0xCC, 28, 12, 0xCD, 29, 12, 0x68, 30, 12, 0x69, 31,
            12, 0x6A, 32, 12, 0x6B, 33, 12, 0xD2, 34, 12, 0xD3, 35,
            12, 0xD4, 36, 12, 0xD5, 37, 12, 0xD6, 38, 12, 0xD7, 39,
            12, 0x6C, 40, 12, 0x6D, 41, 12, 0xDA, 42, 12, 0xDB, 43,
            12, 0x54, 44, 12, 0x55, 45, 12, 0x56, 46, 12, 0x57, 47,
            12, 0x64, 48, 12, 0x65, 49, 12, 0x52, 50, 12, 0x53, 51,
            12, 0x24, 52, 12, 0x37, 53, 12, 0x38, 54, 12, 0x27, 55,
            12, 0x28, 56, 12, 0x58, 57, 12, 0x59, 58, 12, 0x2B, 59,
            12, 0x2C, 60, 12, 0x5A, 61, 12, 0x66, 62, 12, 0x67, 63,
            10, 0xF, 64, 12, 0xC8, 128, 12, 0xC9, 192, 12, 0x5B, 256,
            12, 0x33, 320, 12, 0x34, 384, 12, 0x35, 448, 13, 0x6C, 512,
            13, 0x6D, 576, 13, 0x4A, 640, 13, 0x4B, 704, 13, 0x4C, 768,
            13, 0x4D, 832, 13, 0x72, 896, 13, 0x73, 960, 13, 0x74, 1024,
            13, 0x75, 1088, 13, 0x76, 1152, 13, 0x77, 1216, 13, 0x52, 1280,
            13, 0x53, 1344, 13, 0x54, 1408, 13, 0x55, 1472, 13, 0x5A, 1536,
            13, 0x5B, 1600, 13, 0x64, 1664, 13, 0x65, 1728, 11, 0x8, 1792,
            11, 0xC, 1856, 11, 0xD, 1920, 12, 0x12, 1984, 12, 0x13, 2048,
            12, 0x14, 2112, 12, 0x15, 2176, 12, 0x16, 2240, 12, 0x17, 2304,
            12, 0x1C, 2368, 12, 0x1D, 2432, 12, 0x1E, 2496, 12, 0x1F, 2560
    };

    private static final int[] WHITE_LOOKUP = lookup(WHITE_CODES);
    private static final int[] BLACK_LOOKUP = lookup(BLACK_CODES);

    private static final int MODE_PASS = 100;
    private static final int MODE_HORIZONTAL = 101;
    private static final int MODE_INVALID = 102;

    private static final int ROW_END = 0;
    private static final int ROW_ONE_DIMENSIONAL = 1;
    private static final int ROW_TWO_DIMENSIONAL = 2;

    private final byte[] data;
    private final int columns;
    private final int rowBytes;
    private final boolean blackIs1;
    private final long bitCount;
    private long bitPosition;

    /**
     * The positions in the row above where the colour changes, starting with a change to black.
     */
    private int[] reference = new int[64];
    private int referenceCount;
    private int[] current = new int[64];
    private int currentCount;

    /**
     * The state of a row with two-dimensional coding: a0, the colour of the run that starts there, and the index
     * of b1 in the changes of the row above.
     */
    private int rowPosition;
    private boolean rowBlack;
    private int referenceIndex;

    private CCITTFaxDecoder(byte[] data, int columns, boolean blackIs1) {
        this.data = data;
        this.columns = columns;
        this.rowBytes = (columns + 7) / 8;
        this.blackIs1 = blackIs1;
        this.bitCount = (long) data.length * 8;
    }

    /**
     * Decodes fax data.
     *
     * @param data             the encoded data
     * @param columns          the number of pixels in a row, the {@code Columns} parameter of the filter
     * @param rows             the number of rows, the {@code Rows} parameter of the filter or the height of the
     *                         image, or 0 or less to decode the rows that the data has
     * @param k                the {@code K} parameter of the filter: less than 0 for Group 4, 0 for Group 3 with
     *                         one-dimensional coding, and more than 0 for Group 3 with mixed coding
     * @param encodedByteAlign the {@code EncodedByteAlign} parameter: true if every encoded row starts at a byte
     *                         boundary
     * @param blackIs1         the {@code BlackIs1} parameter: true if a black pixel is a 1 bit in the result, false
     *                         if it is a 0 bit
     * @return the pixels, one bit per pixel, in rows of {@code (columns + 7) / 8} bytes. With {@code rows} more than
     *         0 there are that many rows
     * @throws IOException if the number of columns is not valid, or the result is larger than
     *                     {@link #MAX_DECODED_SIZE}
     */
    public static byte[] decode(byte[] data, int columns, int rows, int k, boolean encodedByteAlign,
            boolean blackIs1) throws IOException {
        if (columns <= 0 || columns > MAX_COLUMNS) {
            throw new IOException("The number of columns of the CCITT fax data is not valid: " + columns);
        }
        CCITTFaxDecoder decoder = new CCITTFaxDecoder(data, columns, blackIs1);
        if (rows > 0 && (long) rows * decoder.rowBytes > MAX_DECODED_SIZE) {
            throw new IOException("The CCITT fax data is too large: " + columns + " x " + rows);
        }
        return decoder.decodeRows(rows, k, encodedByteAlign);
    }

    private static int[] lookup(int[] codes) {
        // every entry that starts with the bits of a code holds its run length and its bit length
        int[] table = new int[1 << LOOKUP_BITS];
        for (int i = 0; i < codes.length; i += 3) {
            int length = codes[i];
            int first = codes[i + 1] << (LOOKUP_BITS - length);
            int count = 1 << (LOOKUP_BITS - length);
            Arrays.fill(table, first, first + count, (codes[i + 2] << 4) | length);
        }
        return table;
    }

    private byte[] decodeRows(int rows, int k, boolean encodedByteAlign) throws IOException {
        byte white = (byte) (blackIs1 ? 0x00 : 0xFF);
        byte[] out = new byte[Math.max(rowBytes, Math.min(rows > 0 ? rows * rowBytes : 0, 1 << 16))];
        int size = 0;
        int row = 0;
        while (rows <= 0 || row < rows) {
            if (encodedByteAlign) {
                bitPosition = (bitPosition + 7) & ~7L;
            }
            int coding = startRow(k);
            if (coding == ROW_END) {
                break;
            }
            out = ensureRoom(out, size, row);
            Arrays.fill(out, size, size + rowBytes, white);
            currentCount = 0;
            boolean complete = coding == ROW_TWO_DIMENSIONAL
                    ? decodeTwoDimensionalRow(out, size) : decodeOneDimensionalRow(out, size);
            if (!complete) {
                // the row is damaged: it is left out, and so is what follows it
                Arrays.fill(out, size, size + rowBytes, white);
                break;
            }
            size += rowBytes;
            row++;
            int[] swap = reference;
            reference = current;
            referenceCount = currentCount;
            current = swap;
        }
        int wanted = rows > 0 ? rows * rowBytes : size;
        byte[] result = Arrays.copyOf(out, wanted);
        if (wanted > size) {
            Arrays.fill(result, size, wanted, white);
        }
        return result;
    }

    /**
     * Reads what comes before a row: the end-of-line code and the tag bit of Group 3, or the end of the data.
     *
     * @return {@link #ROW_ONE_DIMENSIONAL}, {@link #ROW_TWO_DIMENSIONAL}, or {@link #ROW_END} if there are no more
     *         rows
     */
    private int startRow(int k) {
        int coding = ROW_TWO_DIMENSIONAL;
        if (k >= 0) {
            int endOfLines = skipEndOfLines(k > 0);
            if (endOfLines > 1) {
                // the end of the data is marked with several end-of-line codes
                return ROW_END;
            }
            boolean tagged = endOfLines == 1 && k > 0;
            coding = tagged && readBit() == 0 ? ROW_TWO_DIMENSIONAL : ROW_ONE_DIMENSIONAL;
        } else if (peek(EOL_BITS) == 1) {
            // the end-of-facsimile-block of Group 4
            return ROW_END;
        }
        return bitPosition >= bitCount ? ROW_END : coding;
    }

    /**
     * Makes room for one more row.
     *
     * @throws IOException if the result gets larger than {@link #MAX_DECODED_SIZE}
     */
    private byte[] ensureRoom(byte[] out, int size, int row) throws IOException {
        if (size > MAX_DECODED_SIZE - rowBytes) {
            throw new IOException("The CCITT fax data is too large: more than " + row + " rows of " + columns);
        }
        if (size + rowBytes <= out.length) {
            return out;
        }
        return Arrays.copyOf(out, (int) Math.min((long) out.length * 2 + rowBytes, MAX_DECODED_SIZE));
    }

    /**
     * Skips the end-of-line codes of Group 3, and the fill bits before them, at the start of a row.
     *
     * @param tagged true if a tag bit follows every end-of-line code, which is not skipped after the last one
     * @return the number of end-of-line codes that were skipped
     */
    private int skipEndOfLines(boolean tagged) {
        int count = 0;
        // a code of a row never starts with 11 zero bits
        while (bitPosition < bitCount && peek(EOL_BITS - 1) == 0) {
            if (peek(EOL_BITS) == 1) {
                bitPosition += EOL_BITS;
                count++;
                if (tagged && peekAt(bitPosition + 1, EOL_BITS) == 1) {
                    // the tag bit of an end-of-line code that is followed by another one
                    bitPosition++;
                }
            } else {
                bitPosition++;
            }
        }
        return count;
    }

    private boolean decodeOneDimensionalRow(byte[] out, int offset) {
        int position = 0;
        boolean black = false;
        while (position < columns) {
            int run = readRun(black);
            if (run < 0) {
                return false;
            }
            int end = (int) Math.min((long) position + run, columns);
            if (black) {
                paint(out, offset, position, end);
            }
            addChange(end);
            position = end;
            black = !black;
        }
        return true;
    }

    private boolean decodeTwoDimensionalRow(byte[] out, int offset) {
        // a0 is the position where the next run starts: before the row at first
        rowPosition = -1;
        rowBlack = false;
        referenceIndex = 0;
        while (rowPosition < columns) {
            findReferenceChange();
            int mode = readMode();
            boolean valid;
            if (mode == MODE_PASS) {
                valid = decodePass(out, offset);
            } else if (mode == MODE_HORIZONTAL) {
                valid = decodeHorizontal(out, offset);
            } else {
                valid = mode != MODE_INVALID && decodeVertical(out, offset, mode);
            }
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    /**
     * Moves {@link #referenceIndex} to b1: the first change in the row above after a0 to the colour that is not
     * the current one. The change after it is b2.
     */
    private void findReferenceChange() {
        int index = referenceIndex;
        while (index > 0 && reference[index - 1] > rowPosition) {
            index--;
        }
        while (index < referenceCount && reference[index] <= rowPosition) {
            index++;
        }
        if ((index & 1) != (rowBlack ? 1 : 0)) {
            index++;
        }
        referenceIndex = index;
    }

    private int referenceChange(int index) {
        return index < referenceCount ? reference[index] : columns;
    }

    /**
     * Pass mode: the run goes on to b2, below a run of the row above.
     */
    private boolean decodePass(byte[] out, int offset) {
        int b2 = referenceChange(referenceIndex + 1);
        if (rowBlack) {
            paint(out, offset, Math.max(rowPosition, 0), b2);
        }
        rowPosition = b2;
        return true;
    }

    /**
     * Horizontal mode: a run of the current colour and a run of the other colour, as in one-dimensional coding.
     */
    private boolean decodeHorizontal(byte[] out, int offset) {
        int first = readRun(rowBlack);
        int second = first < 0 ? -1 : readRun(!rowBlack);
        if (second < 0 || (first + second == 0 && rowPosition >= 0)) {
            return false;
        }
        int start = Math.max(rowPosition, 0);
        int a1 = (int) Math.min((long) start + first, columns);
        int a2 = (int) Math.min((long) a1 + second, columns);
        paint(out, offset, rowBlack ? start : a1, rowBlack ? a1 : a2);
        addChange(a1);
        addChange(a2);
        rowPosition = a2;
        return true;
    }

    /**
     * Vertical mode: the run ends at most 3 pixels to the left or the right of b1.
     */
    private boolean decodeVertical(byte[] out, int offset, int distance) {
        int a1 = referenceChange(referenceIndex) + distance;
        if (a1 > columns || a1 < 0 || (a1 <= rowPosition && rowPosition >= 0)) {
            return false;
        }
        if (rowBlack) {
            paint(out, offset, Math.max(rowPosition, 0), a1);
        }
        addChange(a1);
        rowPosition = a1;
        rowBlack = !rowBlack;
        return true;
    }

    /**
     * Reads the code of a mode of two-dimensional coding (ITU-T T.4, table 4).
     *
     * @return {@link #MODE_PASS}, {@link #MODE_HORIZONTAL}, {@link #MODE_INVALID}, or for the vertical mode the
     *         distance from b1, which is -3 to 3
     */
    private int readMode() {
        int bits = peek(7);
        if ((bits & 0x40) != 0) {
            bitPosition += 1;
            return 0;
        }
        switch (bits >> 4) {
            case 3 -> {
                bitPosition += 3;
                return 1;
            }
            case 2 -> {
                bitPosition += 3;
                return -1;
            }
            case 1 -> {
                bitPosition += 3;
                return MODE_HORIZONTAL;
            }
            default -> {
                // the codes that start with 000
            }
        }
        if ((bits >> 3) == 1) {
            bitPosition += 4;
            return MODE_PASS;
        }
        switch (bits) {
            case 0b0000110, 0b0000111 -> {
                bitPosition += 6;
                return 2;
            }
            case 0b0000100, 0b0000101 -> {
                bitPosition += 6;
                return -2;
            }
            case 0b0000011 -> {
                bitPosition += 7;
                return 3;
            }
            case 0b0000010 -> {
                bitPosition += 7;
                return -3;
            }
            default -> {
                // an end-of-line code, or the uncompressed mode, which is not supported
                return MODE_INVALID;
            }
        }
    }

    /**
     * Reads a run length: any number of make-up codes and a terminating code.
     *
     * @return the run length, or -1 if a code is not valid
     */
    private int readRun(boolean black) {
        int[] table = black ? BLACK_LOOKUP : WHITE_LOOKUP;
        long total = 0;
        while (true) {
            int entry = table[peek(LOOKUP_BITS)];
            if (entry == 0 || bitPosition >= bitCount) {
                return -1;
            }
            bitPosition += entry & 0xF;
            int run = entry >> 4;
            total += run;
            if (run < 64) {
                return (int) Math.min(total, columns);
            }
            if (total > columns) {
                // more make-up codes than a row has pixels
                total = columns;
            }
        }
    }

    private void addChange(int position) {
        if (currentCount == current.length) {
            current = Arrays.copyOf(current, current.length * 2);
        }
        current[currentCount++] = position;
    }

    /**
     * Makes the pixels from {@code from} to {@code to}, which is not included, black.
     */
    private void paint(byte[] out, int offset, int from, int to) {
        for (int x = from; x < to; ) {
            int at = offset + (x >> 3);
            if ((x & 7) == 0 && to - x >= 8) {
                out[at] = (byte) (blackIs1 ? 0xFF : 0x00);
                x += 8;
            } else {
                int mask = 0x80 >> (x & 7);
                if (blackIs1) {
                    out[at] |= (byte) mask;
                } else {
                    out[at] &= (byte) ~mask;
                }
                x++;
            }
        }
    }

    private int readBit() {
        int bit = peek(1);
        bitPosition++;
        return bit;
    }

    /**
     * The next bits of the data, with zero bits after its end.
     */
    private int peek(int count) {
        return peekAt(bitPosition, count);
    }

    private int peekAt(long position, int count) {
        int index = (int) (position >> 3);
        int value = 0;
        for (int i = 0; i < 3; i++) {
            value = (value << 8) | (index + i < data.length ? data[index + i] & 0xFF : 0);
        }
        return (value >> (24 - (int) (position & 7) - count)) & ((1 << count) - 1);
    }
}
