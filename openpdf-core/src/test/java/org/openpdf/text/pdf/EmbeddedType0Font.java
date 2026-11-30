package org.openpdf.text.pdf;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Test-only view of an embedded Type0 (composite) font dictionary, giving the CIDs used
 * in a content stream their meaning per the PDF specification: the glyph index a CID
 * selects through the CIDToGIDMap of the CIDFontType2 descendant (or the Identity
 * mapping), the Unicode text of the ToUnicode CMap, and the per CID widths of the W
 * array with the DW default width.
 */
class EmbeddedType0Font {

    private static final Pattern HEX_STRING = Pattern.compile("<([0-9A-Fa-f\\s]*)>");
    private static final Pattern CODEPOINT = Pattern.compile("[0-9A-Fa-f]{4}|[0-9A-Fa-f]{2}");

    private final PdfDictionary type0;
    private final PdfDictionary descendant;
    private final byte[] cidToGidMap;
    private final boolean identityCidToGidMap;
    private final Map<Integer, Float> widths = new HashMap<>();
    private final float defaultWidth;
    private final Map<Integer, String> toUnicode;
    private final byte[] fontProgram;
    private final byte[] appearanceContent;

    private EmbeddedType0Font(PdfDictionary type0, byte[] appearanceContent) throws IOException {
        this.type0 = type0;
        this.appearanceContent = appearanceContent;
        this.descendant = type0.getAsArray(PdfName.DESCENDANTFONTS).getAsDict(0);
        PdfObject mapObject = PdfReader.getPdfObject(descendant.get(PdfName.CIDTOGIDMAP));
        this.identityCidToGidMap = PdfName.IDENTITY.equals(mapObject);
        this.cidToGidMap = mapObject instanceof PRStream ? PdfReader.getStreamBytes((PRStream) mapObject) : null;
        PdfNumber dw = descendant.getAsNumber(PdfName.DW);
        this.defaultWidth = dw == null ? 1000f : dw.floatValue();
        parseWidths();
        this.toUnicode = parseToUnicode();
        this.fontProgram = readFontProgram();
    }

    /**
     * Resolves the Type0 font dictionary the given form field's appearance stream shows its
     * text with.
     */
    static EmbeddedType0Font ofFieldAppearance(PdfReader reader, AcroFields fields, String fieldName)
            throws IOException {
        PdfDictionary widget = fields.getFieldItem(fieldName).getWidget(0);
        PdfStream appearance = (PdfStream) PdfReader.getPdfObject(widget.getAsDict(PdfName.AP).get(PdfName.N));
        byte[] content = PdfReader.getStreamBytes((PRStream) appearance);
        PdfDictionary resources = appearance.getAsDict(PdfName.RESOURCES);
        PdfDictionary fonts = resources == null ? null : resources.getAsDict(PdfName.FONT);
        String fontName = firstTextFontName(content);
        if (fonts == null || fontName == null) {
            throw new IllegalStateException("no font resource referenced by the field appearance of " + fieldName);
        }
        for (PdfName key : fonts.getKeys()) {
            if (key.toString().equals("/" + fontName)) {
                return new EmbeddedType0Font((PdfDictionary) PdfReader.getPdfObject(fonts.get(key)), content);
            }
        }
        throw new IllegalStateException("font /" + fontName + " not in the field appearance resources");
    }

    /**
     * Resolves the single Type0 font dictionary of a page's resource dictionary.
     */
    static EmbeddedType0Font ofSinglePageFont(PdfReader reader) throws IOException {
        PdfDictionary fonts = reader.getPageN(1).getAsDict(PdfName.RESOURCES).getAsDict(PdfName.FONT);
        PdfDictionary type0 = null;
        for (PdfName key : fonts.getKeys()) {
            PdfDictionary font = (PdfDictionary) PdfReader.getPdfObject(fonts.get(key));
            if (PdfName.TYPE0.equals(font.getAsName(PdfName.SUBTYPE))) {
                if (type0 != null) {
                    throw new IllegalStateException("expected a single Type0 font in the page resources");
                }
                type0 = font;
            }
        }
        if (type0 == null) {
            throw new IllegalStateException("no Type0 font in the page resources");
        }
        return new EmbeddedType0Font(type0, null);
    }

    /**
     * The raw bytes of all strings the underlying appearance stream shows with Tj, TJ, ' or
     * " operators, in stream order.
     */
    List<byte[]> shownStrings() throws IOException {
        if (appearanceContent == null) {
            throw new IllegalStateException("this font was not resolved from an appearance stream");
        }
        return shownStrings(appearanceContent);
    }

    String encodingName() {
        PdfName encoding = type0.getAsName(PdfName.ENCODING);
        return encoding == null ? null : encoding.toString();
    }

    String descendantSubtype() {
        PdfName subtype = descendant.getAsName(PdfName.SUBTYPE);
        return subtype == null ? null : subtype.toString();
    }

    boolean hasCidToGidMapEntry() {
        return descendant.get(PdfName.CIDTOGIDMAP) != null;
    }

    boolean isIdentityCidToGidMap() {
        return identityCidToGidMap;
    }

    byte[] cidToGidMap() {
        return cidToGidMap;
    }

    byte[] fontProgram() {
        return fontProgram;
    }

    /** The glyph index the given CID selects. */
    int glyphIndexForCid(int cid) {
        if (cidToGidMap == null) {
            return cid;
        }
        assertThatMapCovers(cid);
        int entry = cid * 2;
        return ((cidToGidMap[entry] & 0xFF) << 8) | (cidToGidMap[entry + 1] & 0xFF);
    }

    /** The Unicode text the ToUnicode CMap maps the given CID to, or U+FFFD if unmapped. */
    String unicodeForCid(int cid) {
        String unicode = toUnicode.get(cid);
        return unicode == null ? "\uFFFD" : unicode;
    }

    /** The effective width of the given CID: its W entry, else DW, else the default 1000. */
    float widthForCid(int cid) {
        Float width = widths.get(cid);
        return width == null ? defaultWidth : width;
    }

    /**
     * The raw bytes of all strings the content stream shows with Tj, TJ, ' or " operators,
     * in stream order. Each string's bytes concatenate the operands of one show operator.
     */
    static List<byte[]> shownStrings(byte[] content) throws IOException {
        List<byte[]> shown = new ArrayList<>();
        List<byte[]> pending = new ArrayList<>();
        PRTokeniser tokeniser = new PRTokeniser(content);
        while (tokeniser.nextToken()) {
            switch (tokeniser.getTokenType()) {
                case PRTokeniser.TK_STRING:
                    pending.add(tokeniser.getStringValue().getBytes(StandardCharsets.ISO_8859_1));
                    break;
                case PRTokeniser.TK_OTHER:
                    String operator = tokeniser.getStringValue();
                    if ("Tj".equals(operator) || "TJ".equals(operator) || "'".equals(operator)
                            || "\"".equals(operator)) {
                        shown.add(concat(pending));
                    }
                    pending.clear();
                    break;
                default:
                    break;
            }
        }
        return shown;
    }

    /** The CIDs of the bytes a show operator placed in the content stream. */
    static int[] cidsOf(byte[] shownString) {
        if (shownString.length % 2 != 0) {
            throw new IllegalStateException("identity encoded text must have an even byte count: "
                    + shownString.length);
        }
        int[] cids = new int[shownString.length / 2];
        for (int i = 0; i < cids.length; i++) {
            cids[i] = ((shownString[i * 2] & 0xFF) << 8) | (shownString[i * 2 + 1] & 0xFF);
        }
        return cids;
    }

    /** The Unicode text of the bytes a show operator placed in the content stream. */
    String decode(byte[] shownString) {
        StringBuilder text = new StringBuilder();
        for (int cid : cidsOf(shownString)) {
            text.append(unicodeForCid(cid));
        }
        return text.toString();
    }

    private void assertThatMapCovers(int cid) {
        if (cidToGidMap.length < (cid + 1) * 2) {
            throw new IllegalStateException("CIDToGIDMap stream of " + cidToGidMap.length
                    + " bytes does not cover CID " + cid);
        }
    }

    private static byte[] concat(List<byte[]> pending) {
        int length = 0;
        for (byte[] bytes : pending) {
            length += bytes.length;
        }
        byte[] all = new byte[length];
        int position = 0;
        for (byte[] bytes : pending) {
            System.arraycopy(bytes, 0, all, position, bytes.length);
            position += bytes.length;
        }
        return all;
    }

    private static String firstTextFontName(byte[] content) throws IOException {
        PRTokeniser tokeniser = new PRTokeniser(content);
        String previousResourceName = null;
        while (tokeniser.nextToken()) {
            if (tokeniser.getTokenType() == PRTokeniser.TK_NAME) {
                previousResourceName = tokeniser.getStringValue();
            } else if (tokeniser.getTokenType() == PRTokeniser.TK_OTHER
                    && "Tf".equals(tokeniser.getStringValue())) {
                return previousResourceName;
            }
        }
        return null;
    }

    private void parseWidths() {
        PdfArray w = descendant.getAsArray(PdfName.W);
        if (w == null) {
            return;
        }
        for (int i = 0; i + 1 < w.size(); i += 2) {
            PdfNumber first = w.getAsNumber(i);
            PdfObject second = PdfReader.getPdfObject(w.getPdfObject(i + 1));
            if (second instanceof PdfArray) {
                PdfArray widthArray = (PdfArray) second;
                for (int j = 0; j < widthArray.size(); j++) {
                    widths.put(first.intValue() + j, widthArray.getAsNumber(j).floatValue());
                }
            } else {
                widths.put(first.intValue(), ((PdfNumber) second).floatValue());
            }
        }
    }

    private Map<Integer, String> parseToUnicode() throws IOException {
        Map<Integer, String> mappings = new HashMap<>();
        PdfObject toUnicode = PdfReader.getPdfObject(type0.get(PdfName.TOUNICODE));
        if (!(toUnicode instanceof PRStream)) {
            return mappings;
        }
        String cmap = new String(PdfReader.getStreamBytes((PRStream) toUnicode), StandardCharsets.ISO_8859_1);
        String block = null;
        for (String line : cmap.split("\\r?\\n")) {
            if (line.contains("beginbfchar")) {
                block = "bfchar";
            } else if (line.contains("beginbfrange")) {
                block = "bfrange";
            } else if (line.contains("endbfchar") || line.contains("endbfrange")) {
                block = null;
            } else if (block != null) {
                List<String> hex = hexStringsOf(line);
                if (hex.isEmpty()) {
                    continue;
                }
                if ("bfchar".equals(block)) {
                    mappings.put(cidOf(hex.get(0)), unicodeOf(hex.get(1)));
                } else {
                    int first = cidOf(hex.get(0));
                    int last = cidOf(hex.get(1));
                    List<String> destinations = hex.subList(2, hex.size());
                    for (int cid = first; cid <= last; cid++) {
                        String destination = destinations.size() == 1
                                ? destinations.get(0)
                                : destinations.get(cid - first);
                        mappings.put(cid, unicodeOf(destination));
                    }
                }
            }
        }
        return mappings;
    }

    private static List<String> hexStringsOf(String line) {
        List<String> hex = new ArrayList<>();
        Matcher matcher = HEX_STRING.matcher(line);
        while (matcher.find()) {
            String digits = matcher.group(1).replaceAll("\\s", "");
            if (!digits.isEmpty() && digits.length() % 2 == 0) {
                hex.add(digits);
            }
        }
        return hex;
    }

    private static int cidOf(String hex) {
        return Integer.parseInt(hex, 16);
    }

    private static String unicodeOf(String hex) {
        StringBuilder text = new StringBuilder();
        Matcher matcher = CODEPOINT.matcher(hex);
        while (matcher.find()) {
            text.append((char) Integer.parseInt(matcher.group(), 16));
        }
        return text.toString();
    }

    private byte[] readFontProgram() throws IOException {
        PdfDictionary descriptor = descendant.getAsDict(PdfName.FONTDESCRIPTOR);
        for (PdfName key : new PdfName[]{PdfName.FONTFILE2, PdfName.FONTFILE3}) {
            PdfObject fontFile = PdfReader.getPdfObject(descriptor.get(key));
            if (fontFile instanceof PRStream) {
                return PdfReader.getStreamBytes((PRStream) fontFile);
            }
        }
        throw new IllegalStateException("the font descriptor embeds no font program");
    }
}
