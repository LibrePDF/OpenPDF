package org.openpdf.text.pdf;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Test-only reader for the tables of a TrueType font program. It also covers CFF based
 * OpenType fonts ({@code OTTO} signature), whose {@code head}, {@code hhea},
 * {@code hmtx} and {@code cmap} tables use the same layout.
 *
 * <p>This class is the independent oracle of the font embedding tests: expected glyph
 * indices, advance widths and glyph outlines are derived here from the font's own
 * {@code cmap}, {@code hmtx}, {@code loca} and {@code glyf} tables as specified by the
 * OpenType specification, never from OpenPDF implementation details.</p>
 */
class TrueTypeTableReader {

    private static final String SFNT_TRUE_TYPE = "00010000";
    private static final String SFNT_OPEN_TYPE_CFF = "4F54544F";

    private final byte[] data;
    private final Map<String, int[]> tables = new HashMap<>();
    private final Map<String, Map<Integer, Integer>> cmaps = new HashMap<>();
    private final Map<Long, Integer> variationSelectorGlyphs = new HashMap<>();
    private final int unitsPerEm;
    private final int numberOfHMetrics;
    private final int indexToLocFormat;

    TrueTypeTableReader(byte[] data) {
        this.data = data;
        String version = hex(u32(0));
        if (!SFNT_TRUE_TYPE.equals(version) && !SFNT_OPEN_TYPE_CFF.equals(version)) {
            throw new IllegalArgumentException("not a TrueType or OpenType font program: version " + version);
        }
        int numTables = u16(4);
        for (int i = 0; i < numTables; i++) {
            int record = 12 + i * 16;
            String tag = new String(data, record, 4, StandardCharsets.ISO_8859_1);
            tables.put(tag, new int[]{u32(record + 8), u32(record + 12)});
        }
        int[] head = table("head");
        this.unitsPerEm = u16(head[0] + 18);
        this.indexToLocFormat = u16(head[0] + 50);
        this.numberOfHMetrics = u16(table("hhea")[0] + 34);
    }

    static TrueTypeTableReader fromFile(String path) throws IOException {
        return new TrueTypeTableReader(Files.readAllBytes(Path.of(path)));
    }

    int unitsPerEm() {
        return unitsPerEm;
    }

    /**
     * The glyph index the font's Unicode cmap maps the given code point to, or {@code -1}
     * if the font has no mapping. The (3,10) format 12 subtable is preferred over the
     * (3,1) format 4 subtable, mirroring the Unicode cmap lookup order.
     */
    int glyphOf(int codePoint) {
        Integer glyph = cmap(3, 10).get(codePoint);
        if (glyph == null) {
            glyph = cmap(3, 1).get(codePoint);
        }
        return glyph == null ? -1 : glyph;
    }

    /**
     * The glyph index of the ideographic variation sequence, from the (0,5) format 14
     * cmap subtable, or {@code -1} if the font has no mapping for the sequence.
     */
    int ivsGlyphOf(int baseCodePoint, int variationSelector) {
        readFormat14();
        Integer glyph = variationSelectorGlyphs.get(((long) baseCodePoint << 24) | variationSelector);
        return glyph == null ? -1 : glyph;
    }

    /**
     * The glyph index a symbolic font maps the given low byte code to. Symbolic fonts
     * key their (3,0) format 4 subtable by codes in the 0xF000..0xF0FF range that are
     * conventionally masked down to the low byte.
     */
    int symbolicGlyphOf(int byteCode) {
        Map<Integer, Integer> cmap = cmap(3, 0);
        Integer glyph = cmap.get(0xF000 | (byteCode & 0xFF));
        if (glyph == null) {
            glyph = cmap.get(byteCode & 0xFF);
        }
        return glyph == null ? -1 : glyph;
    }

    boolean hasCmapSubtable(int platformId, int encodingId) {
        int[] cmapTable = table("cmap");
        int numSubtables = u16(cmapTable[0] + 2);
        for (int i = 0; i < numSubtables; i++) {
            int record = cmapTable[0] + 4 + i * 8;
            if (u16(record) == platformId && u16(record + 2) == encodingId) {
                return true;
            }
        }
        return false;
    }

    /**
     * The advance width of the glyph in units per em, scaled to the PDF glyph space of
     * 1000 units per em.
     */
    double advanceWidthPerMille(int glyphId) {
        int[] hmtx = table("hmtx");
        int metric = Math.min(glyphId, numberOfHMetrics - 1);
        return u16(hmtx[0] + metric * 4) * 1000.0 / unitsPerEm;
    }

    /**
     * The raw {@code glyf} outline bytes of the glyph, or {@code null} if the font has no
     * {@code glyf} table (a CFF based OpenType font).
     */
    byte[] glyphOutline(int glyphId) {
        int[] loca = tables.get("loca");
        int[] glyf = tables.get("glyf");
        if (loca == null || glyf == null) {
            return null;
        }
        int start = locaValue(glyphId);
        int end = locaValue(glyphId + 1);
        if (end < start) {
            throw new IllegalArgumentException("inconsistent loca entries for glyph " + glyphId);
        }
        byte[] outline = new byte[end - start];
        System.arraycopy(data, glyf[0] + start, outline, 0, outline.length);
        return outline;
    }

    private int locaValue(int index) {
        int[] loca = table("loca");
        if (indexToLocFormat == 0) {
            return u16(loca[0] + index * 2) * 2;
        }
        return u32(loca[0] + index * 4);
    }

    private int[] table(String tag) {
        int[] location = tables.get(tag);
        if (location == null) {
            throw new IllegalArgumentException("font has no " + tag + " table");
        }
        return location;
    }

    private Map<Integer, Integer> cmap(int platformId, int encodingId) {
        String key = platformId + "/" + encodingId;
        Map<Integer, Integer> cached = cmaps.get(key);
        if (cached != null) {
            return cached;
        }
        Map<Integer, Integer> parsed = new HashMap<>();
        int[] cmapTable = table("cmap");
        int numSubtables = u16(cmapTable[0] + 2);
        for (int i = 0; i < numSubtables; i++) {
            int record = cmapTable[0] + 4 + i * 8;
            if (u16(record) == platformId && u16(record + 2) == encodingId) {
                int subtable = cmapTable[0] + u32(record + 4);
                int format = u16(subtable);
                switch (format) {
                    case 0:
                        parseFormat0(subtable, parsed);
                        break;
                    case 4:
                        parseFormat4(subtable, parsed);
                        break;
                    case 6:
                        parseFormat6(subtable, parsed);
                        break;
                    case 12:
                        parseFormat12(subtable, parsed);
                        break;
                    default:
                        throw new IllegalArgumentException("unsupported cmap subtable format " + format);
                }
                break;
            }
        }
        cmaps.put(key, parsed);
        return parsed;
    }

    private void parseFormat0(int subtable, Map<Integer, Integer> parsed) {
        for (int code = 0; code < 256; code++) {
            parsed.put(code, u8(subtable + 6 + code));
        }
    }

    private void parseFormat4(int subtable, Map<Integer, Integer> parsed) {
        int length = u16(subtable + 2);
        int segCount = u16(subtable + 6) / 2;
        int endOfCodes = subtable + 14;
        int startOfCodes = endOfCodes + 2 * segCount + 2;
        int deltaOfCodes = startOfCodes + 2 * segCount;
        int rangeOfCodes = deltaOfCodes + 2 * segCount;
        int glyphIdArray = rangeOfCodes + 2 * segCount;
        for (int segment = 0; segment < segCount; segment++) {
            int endCode = u16(endOfCodes + segment * 2);
            int startCode = u16(startOfCodes + segment * 2);
            int idDelta = u16(deltaOfCodes + segment * 2);
            int idRangeOffset = u16(rangeOfCodes + segment * 2);
            for (int code = startCode; code <= endCode && code != 0xFFFF; code++) {
                int glyph;
                if (idRangeOffset == 0) {
                    glyph = (code + idDelta) & 0xFFFF;
                } else {
                    int index = idRangeOffset / 2 + (code - startCode) + segment - segCount;
                    int position = glyphIdArray + index * 2;
                    if (position < subtable || position + 1 >= subtable + length) {
                        continue;
                    }
                    glyph = (u16(position) + idDelta) & 0xFFFF;
                }
                parsed.put(code, glyph);
            }
        }
    }

    private void parseFormat6(int subtable, Map<Integer, Integer> parsed) {
        int firstCode = u16(subtable + 6);
        int entryCount = u16(subtable + 8);
        for (int i = 0; i < entryCount; i++) {
            parsed.put(firstCode + i, u16(subtable + 10 + i * 2));
        }
    }

    private void parseFormat12(int subtable, Map<Integer, Integer> parsed) {
        int numGroups = u32(subtable + 12);
        for (int i = 0; i < numGroups; i++) {
            int group = subtable + 16 + i * 12;
            int startCharCode = u32(group);
            int endCharCode = u32(group + 4);
            int startGlyphId = u32(group + 8);
            for (int code = startCharCode; code <= endCharCode; code++) {
                parsed.put(code, startGlyphId + (code - startCharCode));
            }
        }
    }

    private void readFormat14() {
        if (!variationSelectorGlyphs.isEmpty()) {
            return;
        }
        int[] cmapTable = table("cmap");
        int numSubtables = u16(cmapTable[0] + 2);
        for (int i = 0; i < numSubtables; i++) {
            int record = cmapTable[0] + 4 + i * 8;
            if (u16(record) == 0 && u16(record + 2) == 5) {
                parseFormat14(cmapTable[0] + u32(record + 4));
                return;
            }
        }
    }

    private void parseFormat14(int subtable) {
        if (u16(subtable) != 14) {
            return;
        }
        int numSelectors = u32(subtable + 6);
        for (int i = 0; i < numSelectors; i++) {
            int selectorRecord = subtable + 10 + i * 11;
            int selector = u24(selectorRecord);
            int nonDefaultOffset = u32(selectorRecord + 7);
            if (nonDefaultOffset <= 0) {
                continue;
            }
            int mappings = subtable + nonDefaultOffset;
            int numMappings = u32(mappings);
            for (int m = 0; m < numMappings; m++) {
                int mapping = mappings + 4 + m * 5;
                int baseCodePoint = u24(mapping);
                int glyphId = u16(mapping + 3);
                variationSelectorGlyphs.put(((long) baseCodePoint << 24) | selector, glyphId);
            }
        }
    }

    private int u8(int offset) {
        return data[offset] & 0xFF;
    }

    private int u16(int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private int u24(int offset) {
        return (u16(offset) << 8) | u8(offset + 2);
    }

    private int u32(int offset) {
        return (u16(offset) << 16) | u16(offset + 2);
    }

    private static String hex(int value) {
        return String.format("%08X", value);
    }
}
