package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

/**
 * The subset of a CFF font keeps the global subroutines that the glyphs of the subset call.
 */
class CFFFontSubsetTest {

    private static final String FONT_NAME = "Test";
    private static final int ENDCHAR = 14;
    private static final int RETURN = 11;
    private static final int RMOVETO = 21;
    private static final int CALLGSUBR = 29;
    /** The operand that selects subroutine 0 of an index with fewer than 1240 subroutines. */
    private static final int SUBR_ZERO = 139 - 107;
    private static final byte[] USED_GSUBR = {(byte) 239, (byte) 240, RMOVETO, RETURN};
    private static final byte[] UNUSED_GSUBR = {(byte) 241, (byte) 242, RMOVETO, RETURN};

    /**
     * Issue #1402: the digits of Noto Sans CJK are in a font dict without local subroutines. Their global
     * subroutines were removed from the subset, which garbled the glyphs.
     */
    @Test
    void globalSubrOfGlyphInFontDictWithoutLocalSubrsIsKept() throws IOException {
        byte[][] gsubrs = subsetGlobalSubrs(testFont(true));

        assertThat(gsubrs[0]).isEqualTo(USED_GSUBR);
        assertThat(gsubrs[1]).containsExactly(RETURN);
    }

    @Test
    void globalSubrOfGlyphInFontWithoutLocalSubrsIsKept() throws IOException {
        byte[][] gsubrs = subsetGlobalSubrs(testFont(false));

        assertThat(gsubrs[0]).isEqualTo(USED_GSUBR);
        assertThat(gsubrs[1]).containsExactly(RETURN);
    }

    /**
     * Subsets the test font to glyph 1 and returns the global subroutines of the subset.
     */
    private static byte[][] subsetGlobalSubrs(byte[] font) throws IOException {
        HashMap<Integer, int[]> glyphsUsed = new HashMap<>();
        glyphsUsed.put(0, null);
        glyphsUsed.put(1, null);
        byte[] subset = new CFFFontSubset(new RandomAccessFileOrArray(font), glyphsUsed).Process(FONT_NAME);
        assertThat(subset).isNotNull();

        int[] offsets = new CFFFont(new RandomAccessFileOrArray(subset)).gsubrOffsets;
        byte[][] gsubrs = new byte[offsets.length - 1][];
        for (int k = 0; k < gsubrs.length; ++k) {
            gsubrs[k] = Arrays.copyOfRange(subset, offsets[k], offsets[k + 1]);
        }
        return gsubrs;
    }

    /**
     * Creates a CFF font with two glyphs and two global subroutines, and without local subroutines. Glyph 1 calls
     * the first global subroutine.
     *
     * @param cid whether the font is a CID-keyed font, which has its private dict in a font dict
     */
    private static byte[] testFont(boolean cid) throws IOException {
        byte[] header = {1, 0, 4, 1};
        byte[] names = index(FONT_NAME.getBytes(StandardCharsets.ISO_8859_1));
        byte[] strings = index("Adobe".getBytes(StandardCharsets.ISO_8859_1),
                "Identity".getBytes(StandardCharsets.ISO_8859_1));
        byte[] gsubrs = index(USED_GSUBR, UNUSED_GSUBR);
        byte[] charset = cid ? new byte[]{2, 0, 1, 0, 0} : new byte[]{0, 0, 1};
        byte[] charStrings = index(new byte[]{ENDCHAR}, new byte[]{SUBR_ZERO, CALLGSUBR, ENDCHAR});
        byte[] fdSelect = {0, 0, 0};
        byte[] privateDict = {(byte) 239, 20};

        int topDictSize = cid ? 39 : 23;
        int charsetOffset = header.length + names.length + 5 + topDictSize + strings.length + gsubrs.length;
        int charStringsOffset = charsetOffset + charset.length;
        int fdSelectOffset = charStringsOffset + charStrings.length;
        int fdArrayOffset = fdSelectOffset + fdSelect.length;
        int privateOffset = cid ? fdArrayOffset + 16 : fdSelectOffset;

        ByteArrayOutputStream privateEntry = new ByteArrayOutputStream();
        writeNumber(privateEntry, privateDict.length);
        writeNumber(privateEntry, privateOffset);
        privateEntry.write(18);

        ByteArrayOutputStream topDict = new ByteArrayOutputStream();
        if (cid) {
            writeNumber(topDict, 391);
            writeNumber(topDict, 392);
            topDict.write(139);
            topDict.write(12);
            topDict.write(30);
        }
        writeNumber(topDict, charsetOffset);
        topDict.write(15);
        writeNumber(topDict, charStringsOffset);
        topDict.write(17);
        if (cid) {
            writeNumber(topDict, fdArrayOffset);
            topDict.write(12);
            topDict.write(36);
            writeNumber(topDict, fdSelectOffset);
            topDict.write(12);
            topDict.write(37);
        } else {
            topDict.write(privateEntry.toByteArray());
        }
        assertThat(topDict.size()).isEqualTo(topDictSize);

        ByteArrayOutputStream font = new ByteArrayOutputStream();
        font.write(header);
        font.write(names);
        font.write(index(topDict.toByteArray()));
        font.write(strings);
        font.write(gsubrs);
        font.write(charset);
        font.write(charStrings);
        if (cid) {
            font.write(fdSelect);
            font.write(index(privateEntry.toByteArray()));
        }
        assertThat(font.size()).isEqualTo(privateOffset);
        font.write(privateDict);
        return font.toByteArray();
    }

    /**
     * Creates an INDEX with offsets of one byte.
     */
    private static byte[] index(byte[]... objects) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0);
        out.write(objects.length);
        out.write(1);
        int offset = 1;
        out.write(offset);
        for (byte[] object : objects) {
            offset += object.length;
            out.write(offset);
        }
        for (byte[] object : objects) {
            out.write(object);
        }
        return out.toByteArray();
    }

    /**
     * Writes a number of a dict in the form that takes five bytes.
     */
    private static void writeNumber(ByteArrayOutputStream out, int value) {
        out.write(29);
        out.write(value >>> 24);
        out.write(value >>> 16);
        out.write(value >>> 8);
        out.write(value);
    }
}
