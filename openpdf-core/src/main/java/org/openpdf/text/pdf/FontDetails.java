/*
 * $Id: FontDetails.java 4024 2009-07-12 00:33:57Z xlv $
 *
 * Copyright 2001, 2002 by Paulo Soares.
 *
 * The contents of this file are subject to the Mozilla Public License Version 1.1
 * (the "License"); you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.mozilla.org/MPL/
 *
 * Software distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTY OF ANY KIND, either express or implied. See the License
 * for the specific language governing rights and limitations under the License.
 *
 * The Original Code is 'iText, a free JAVA-PDF library'.
 *
 * The Initial Developer of the Original Code is Bruno Lowagie. Portions created by
 * the Initial Developer are Copyright (C) 1999, 2000, 2001, 2002 by Bruno Lowagie.
 * All Rights Reserved.
 * Co-Developer of the code is Paulo Soares. Portions created by the Co-Developer
 * are Copyright (C) 2000, 2001, 2002 by Paulo Soares. All Rights Reserved.
 *
 * Contributor(s): all the names of the contributors are added in the source code
 * where applicable.
 *
 * Alternatively, the contents of this file may be used under the terms of the
 * LGPL license (the "GNU LIBRARY GENERAL PUBLIC LICENSE"), in which case the
 * provisions of LGPL are applicable instead of those above.  If you wish to
 * allow use of your version of this file only under the terms of the LGPL
 * License and not to allow others to use your version of this file under
 * the MPL, indicate your decision by deleting the provisions above and
 * replace them with the notice and other provisions required by the LGPL.
 * If you do not delete the provisions above, a recipient may use your version
 * of this file under either the MPL or the GNU LIBRARY GENERAL PUBLIC LICENSE.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the MPL as stated above or under the terms of the GNU
 * Library General Public License as published by the Free Software Foundation;
 * either version 2 of the License, or any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Library general Public License for more
 * details.
 *
 * If you didn't download this code from the following link, you should check if
 * you aren't using an obsolete version:
 * https://github.com/LibrePDF/OpenPDF
 */

package org.openpdf.text.pdf;

import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.TextRenderingOptions;
import org.openpdf.text.Utilities;
import java.awt.font.GlyphVector;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Each font in the document will have an instance of this class where the characters used will be represented.
 *
 * @author Paulo Soares (psoares@consiste.pt)
 */
class FontDetails {

    /**
     * Indicates if only a subset of the glyphs and widths for that particular encoding should be included in the
     * document.
     */
    protected boolean subset = true;
    /**
     * The indirect reference to this font
     */
    PdfIndirectReference indirectReference;
    /**
     * The font name that appears in the document body stream
     */
    PdfName fontName;
    /**
     * The font
     */
    BaseFont baseFont;
    /**
     * The font if it's an instance of <CODE>TrueTypeFontUnicode</CODE>
     */
    TrueTypeFontUnicode ttu;
    /**
     * The font if it's an instance of <CODE>CJKFont</CODE>
     */
    CJKFont cjkFont;
    /**
     * The array used with single byte encodings
     */
    byte[] shortTag;
    /**
     * The map used with double byte encodings. The key is Integer(glyph) and the value is int[]{glyph, width, Unicode
     * code}
     */
    HashMap<Integer, int[]> longTag;
    /**
     * IntHashtable with CIDs of CJK glyphs that are used in the text.
     */
    IntHashtable cjkTag;
    /**
     * The font type
     */
    int fontType;
    /**
     * <CODE>true</CODE> if the font is symbolic
     */
    boolean symbolic;
    /** true if glyph substitution or GlyphVector paths emitted glyph-code CIDs, disabling unicode CID mode in writeFont */
    boolean glyphCodeCidsUsed;
    /**
     * <CODE>true</CODE> once the plain text path emitted a Unicode code point as CID. Glyph-code
     * paths must then translate to Unicode CIDs instead of switching the font to glyph-code CIDs.
     */
    private boolean unicodeCidsEmitted;
    /**
     * Contain glyphs that used but missing in Cmap. the value is int[]{glyph, Unicode code}
     */
    private Map<Integer, int[]> fillerCmap;
    /**
     * CIDs assigned to glyphs that cannot use a BMP character code as their CID.
     * The set reserves the font's BMP cmap and previously assigned fallback CIDs.
     */
    private final Map<Integer, Integer> glyphCids = new HashMap<>();
    private BitSet reservedCids;
    private int nextFallbackCid = Character.MAX_VALUE;


    /**
     * Each font used in a document has an instance of this class. This class stores the characters used in the document
     * and other specifics unique to the current working document.
     *
     * @param fontName          the font name
     * @param indirectReference the indirect reference to the font
     * @param baseFont          the <CODE>BaseFont</CODE>
     */
    FontDetails(PdfName fontName, PdfIndirectReference indirectReference, BaseFont baseFont) {
        this.fontName = fontName;
        this.indirectReference = indirectReference;
        this.baseFont = baseFont;
        fontType = baseFont.getFontType();
        switch (fontType) {
            case BaseFont.FONT_TYPE_T1, BaseFont.FONT_TYPE_TT -> shortTag = new byte[256];
            case BaseFont.FONT_TYPE_CJK -> {
                cjkTag = new IntHashtable();
                cjkFont = (CJKFont) baseFont;
            }
            case BaseFont.FONT_TYPE_TTUNI -> {
                longTag = new HashMap<>();
                fillerCmap = new HashMap<>();
                ttu = (TrueTypeFontUnicode) baseFont;
                symbolic = baseFont.isFontSpecific();
            }
        }
    }

    Map<Integer, int[]> getFillerCmap() {
        return fillerCmap;
    }

    void putFillerCmap(Integer key, int[] value) {
        fillerCmap.put(key, value);
    }

    void addMissingCmapEntries(String text, GlyphVector glyphVector, BaseFont baseFont) {

        if (baseFont instanceof TrueTypeFontUnicode trueTypeFont && getFillerCmap() != null) {
            int[][] localCmap = trueTypeFont.getSentenceMissingCmap(text, glyphVector);

            for (int[] ints : localCmap) {
                putFillerCmap(ints[0], new int[]{ints[0], ints[1]});
            }
        }
    }


    /**
     * Gets the indirect reference to this font.
     *
     * @return the indirect reference to this font
     */
    PdfIndirectReference getIndirectReference() {
        return indirectReference;
    }

    /**
     * Gets the font name as it appears in the document body.
     *
     * @return the font name
     */
    PdfName getFontName() {
        return fontName;
    }

    /**
     * Gets the <CODE>BaseFont</CODE> of this font.
     *
     * @return the <CODE>BaseFont</CODE> of this font
     */
    BaseFont getBaseFont() {
        return baseFont;
    }

    /**
     * Converts the text into bytes to be placed in the document. The conversion is done according to the font and the
     * encoding and the characters used are stored.
     *
     * @param text the text to convert
     * @return the conversion
     */
    byte[] convertToBytes(String text, TextRenderingOptions options) {
        byte[] b = null;
        switch (fontType) {
            case BaseFont.FONT_TYPE_T3 -> {
                return baseFont.convertToBytes(text);
            }
            case BaseFont.FONT_TYPE_T1, BaseFont.FONT_TYPE_TT -> {
                b = baseFont.convertToBytes(text);
                if (b == null) {
                    break;
                }

                for (byte b1 : b) {
                    shortTag[b1 & 0xff] = 1;
                }
            }
            case BaseFont.FONT_TYPE_CJK -> {
                int len = text.length();
                for (int k = 0; k < len; ++k) {
                    cjkTag.put(cjkFont.getCidCode(text.charAt(k)), 0);
                }
                b = baseFont.convertToBytes(text);
            }
            case BaseFont.FONT_TYPE_DOCUMENT -> {
                b = baseFont.convertToBytes(text);
            }
            case BaseFont.FONT_TYPE_TTUNI -> {
                try {
                    int len = text.length();
                    int[] metrics = null;
                    char[] glyph = new char[len];
                    int i = 0;
                    if (symbolic) {
                        b = PdfEncodings.convertToBytes(text, "symboltt");
                        len = b.length;
                        for (int k = 0; k < len; ++k) {
                            metrics = ttu.getMetricsTT(b[k] & 0xff);
                            if (metrics == null) {
                                continue;
                            }
                            longTag.put(metrics[0],
                                    new int[]{metrics[0], metrics[1], ttu.getUnicodeDifferences(b[k] & 0xff)});
                            glyph[i++] = (char) metrics[0];
                        }
                        String s = new String(glyph, 0, i);
                        b = s.getBytes(CJKFont.CJK_ENCODING);

                    } else if (options.isGlyphSubstitutionEnabled() && !unicodeCidsEmitted
                            && !ttu.getGlyphSubstitution().isEmpty()) {
                        // glyph substitution emits glyph-code CIDs; once the document contains
                        // unicode CIDs for this font, the unicode CID mode is kept instead
                        glyphCodeCidsUsed = true;
                        return convertToBytesWithSubstitutedGlyphs(text, options.getDocumentLanguage());
                    } else {
                        return convertToBytesWithGlyphs(text);
                    }
                } catch (UnsupportedEncodingException e) {
                    throw new ExceptionConverter(e);
                }
            }
        }
        return b;
    }

    /**
     * Converts the text to glyph-code CIDs after the glyph substitution of the font. Characters the font has no glyph
     * for are left out.
     */
    private byte[] convertToBytesWithSubstitutedGlyphs(String text, String language) {
        List<GlyphSubstitution.Glyph> glyphs = new ArrayList<>(text.length());
        text.codePoints().forEach(codePoint -> {
            int[] metrics = ttu.getMetricsTT(codePoint);
            if (metrics != null) {
                glyphs.add(new GlyphSubstitution.Glyph(metrics[0], codePoint));
            }
        });
        List<GlyphSubstitution.Glyph> substituted = ttu.getGlyphSubstitution().substitute(glyphs, language);
        int[] cids = new int[substituted.size()];
        int size = 0;
        for (GlyphSubstitution.Glyph glyph : substituted) {
            int code = glyph.code();
            longTag.computeIfAbsent(code, _ -> new int[]{code, ttu.getGlyphWidth(code), glyph.codePoint()});
            cids[size++] = code;
        }
        return getCJKEncodingBytes(cids, size);
    }

    private byte[] convertToBytesWithGlyphs(String text) throws UnsupportedEncodingException {
        int len = text.length();
        int[] glyph = new int[len * 2];
        int i = 0;
        int k = 0;

        while (k < len) {
            int baseCp;
            int charCount;

            if (Utilities.isSurrogatePair(text, k)) {
                baseCp = Utilities.convertToUtf32(text, k);
                charCount = 2;
            } else {
                baseCp = text.charAt(k);
                charCount = 1;
            }

            // try to process IVS
            IVSResult ivsResult = tryProcessIVS(text, k + charCount, baseCp);
            if (ivsResult.found()) {
                glyph[i++] = cidForGlyph(ivsResult.glyphCode());
                k += charCount + ivsResult.vsCharCount();
                continue;
            }
            // common glyph searching
            int[] metrics = ttu.getMetricsTT(baseCp);
            if (metrics != null) {
                int m0 = metrics[0];
                longTag.computeIfAbsent(m0, _ -> new int[]{m0, metrics[1], baseCp});
                if (!glyphCodeCidsUsed && !ttu.cff && baseCp <= 0xFFFF) {
                    glyph[i++] = baseCp;
                    unicodeCidsEmitted = true;
                } else {
                    glyph[i++] = cidForGlyph(m0);
                }
            }

            k += charCount;
        }

        return getCJKEncodingBytes(glyph, i);
    }

    /**
     * Keeps the glyph index when it is free. Otherwise assigns an unused two-byte CID,
     * reserving BMP entries even for characters that a later text operation might draw.
     */
    private int cidForGlyph(int glyph) {
        if (glyphCodeCidsUsed || ttu.cff) {
            return glyph;
        }
        return glyphCids.computeIfAbsent(glyph, _ -> {
            if (reservedCids == null) {
                reservedCids = ttu.reservedUnicodeCids();
            }
            int cid = glyph;
            if (reservedCids.get(cid)) {
                cid = reservedCids.previousClearBit(nextFallbackCid);
                if (cid < 0) {
                    throw new IllegalStateException("No unused two-byte CID for glyph " + glyph);
                }
                nextFallbackCid = cid - 1;
                unicodeCidsEmitted = true;
            }
            reservedCids.set(cid);
            return cid;
        });
    }

    private IVSResult tryProcessIVS(String text, int vsStartIndex, int baseCp) {
        if (vsStartIndex >= text.length()) {
            return IVSResult.NOT_FOUND;
        }

        int vsCp;
        int vsCharCount;

        if (Utilities.isSurrogatePair(text, vsStartIndex)) {
            vsCp = Utilities.convertToUtf32(text, vsStartIndex);
            vsCharCount = 2;
        } else {
            vsCp = text.charAt(vsStartIndex);
            vsCharCount = 1;
        }

        if (!isVariationSelector(vsCp)) {
            return IVSResult.NOT_FOUND;
        }

        int[] format14Metrics = ttu.getFormat14MetricsTT(baseCp, vsCp);
        if (format14Metrics == null) {
            return IVSResult.NOT_FOUND;
        }

        int glyphCode = format14Metrics[0];
        Integer gl = glyphCode;
        longTag.computeIfAbsent(gl, _ -> new int[]{glyphCode, format14Metrics[1], baseCp, vsCp});
        // also record the default glyph of the base character, so the base code point keeps a
        // deterministic glyph when a viewer regenerates the text without the variation selector
        int[] baseMetrics = ttu.getMetricsTT(baseCp);
        if (baseMetrics != null) {
            longTag.computeIfAbsent(baseMetrics[0],
                    _ -> new int[]{baseMetrics[0], baseMetrics[1], baseCp});
        }
        return new IVSResult(true, glyphCode, vsCharCount);
    }

    private static boolean isVariationSelector(int codePoint) {
        return (codePoint >= 0xFE00 && codePoint <= 0xFE0F) ||
                (codePoint >= 0xE0100 && codePoint <= 0xE01EF);
    }

    private byte[] getCJKEncodingBytes(int[] glyph, int size) {
        byte[] result = new byte[size * 2];
        for (int i = 0; i < size; i++) {
            int g = glyph[i];
            result[i * 2] = (byte) (g >> 8);
            result[i * 2 + 1] = (byte) (g & 0xFF);
        }
        return result;
    }

    /**
     * Convert a glyph code to bytes
     *
     * @param glyphCodes List of glyph codes
     * @return byte array with one or two bytes as UTF-16BE representation of the glyph code
     * @see <CODE>convertToBytes(GlyphVector glyphVector,...)</CODE>
     */
    byte[] convertToBytes(final List<Integer> glyphCodes) {
        if (fontType != BaseFont.FONT_TYPE_TTUNI) {
            throw new UnsupportedOperationException("Only supported for True Type Unicode fonts");
        }
        if (unicodeCidsEmitted) {
            return convertToBytesInUnicodeCidMode(glyphCodes, true);
        }
        glyphCodeCidsUsed = true;
        List<Integer> codePoints = new ArrayList<>();
        for (int glyphCode : glyphCodes) {
            if (glyphCode == 0xFFFE || glyphCode == 0xFFFF) {
                // considered non-glyphs by AWT
                return new byte[]{};
            }
            codePoints.add(glyphCode);
            if (!longTag.containsKey(glyphCode)) {
                int glyphWidth = ttu.getGlyphWidth(glyphCode);
                Integer charCode = ttu.getCharacterCode(glyphCode);
                int[] metrics = charCode != null ? new int[]{glyphCode, glyphWidth, charCode} : new int[]{
                        glyphCode, glyphWidth};
                longTag.put(glyphCode, metrics);
            }
        }
        return getBytesFromCodePoints(codePoints);
    }

    /**
     * Writes every glyph code as two bytes, big-endian. A glyph code is not a character: going through a
     * {@code String} would replace the codes 0xD800 to 0xDFFF, which are surrogates in UTF-16, with U+FFFD.
     */
    private static byte[] getBytesFromCodePoints(List<Integer> codePoints) {
        byte[] result = new byte[codePoints.size() * 2];
        for (int i = 0; i < codePoints.size(); i++) {
            int code = codePoints.get(i);
            result[i * 2] = (byte) (code >> 8);
            result[i * 2 + 1] = (byte) (code & 0xFF);
        }
        return result;
    }

    /**
     * Converts glyph codes to bytes while the font is in unicode CID mode. Glyphs with a Unicode
     * mapping emit their code point as CID; astral characters and glyphs without a Unicode
     * mapping use a distinct CID that selects the original glyph in the CIDToGIDMap.
     *
     * @param glyphCodes       list of glyph codes
     * @param abortOnNonGlyphs if <CODE>true</CODE>, an AWT non-glyph code aborts with an empty
     *                         result, otherwise it is skipped
     * @return the bytes in the CJK encoding
     */
    private byte[] convertToBytesInUnicodeCidMode(List<Integer> glyphCodes, boolean abortOnNonGlyphs) {
        int[] cids = new int[glyphCodes.size()];
        int i = 0;
        for (int glyphCode : glyphCodes) {
            if (isAwtNonGlyph(glyphCode)) {
                if (abortOnNonGlyphs) {
                    return new byte[]{};
                }
                continue;
            }
            Integer charCode = codePointOfGlyph(glyphCode);
            if (charCode != null && charCode <= 0xFFFF) {
                cids[i++] = charCode;
            } else {
                cids[i++] = cidForGlyph(glyphCode);
            }
            // the code point of an astral character is kept, so the ToUnicode map can map the
            // glyph-code CID back to it
            longTag.computeIfAbsent(glyphCode, _ -> charCode != null
                    ? new int[]{glyphCode, ttu.getGlyphWidth(glyphCode), charCode}
                    : new int[]{glyphCode, ttu.getGlyphWidth(glyphCode)});
        }
        return getCJKEncodingBytes(cids, i);
    }

    /**
     * Tells the glyph codes that AWT uses for characters without a glyph.
     */
    static boolean isAwtNonGlyph(int glyphCode) {
        return glyphCode == 0xFFFE || glyphCode == 0xFFFF;
    }

    /**
     * Returns the code point of a glyph. The code point that this document already associated with the glyph
     * is preferred; a glyph-only entry or a variation sequence glyph has no single BMP code point.
     *
     * @return the code point, or <CODE>null</CODE> if the glyph has none
     */
    private Integer codePointOfGlyph(int glyphCode) {
        int[] known = longTag.get(glyphCode);
        if (known != null) {
            return known.length == 3 && known[2] <= 0xFFFF ? known[2] : null;
        }
        Integer mapped = ttu.getCharacterCode(glyphCode);
        return mapped != null ? mapped : unicodeOfFillerGlyph(glyphCode);
    }

    private Integer unicodeOfFillerGlyph(int glyphCode) {
        int[] row = fillerCmap.get(glyphCode);
        return row != null ? row[1] : null;
    }

    byte[] convertToBytes(GlyphVector glyphVector, int beginIndex, int endIndex) {
        if (fontType != BaseFont.FONT_TYPE_TTUNI || symbolic) {
            throw new UnsupportedOperationException("Only supported for True Type Unicode fonts");
        }
        List<Integer> glyphCodes = new ArrayList<>();
        for (int i = beginIndex; i < endIndex; i++) {
            int code = glyphVector.getGlyphCode(i);
            if (!isAwtNonGlyph(code)) {
                glyphCodes.add(code);
            }
        }
        if (unicodeCidsEmitted) {
            return convertToBytesInUnicodeCidMode(glyphCodes, false);
        }
        glyphCodeCidsUsed = true;
        for (Integer code : glyphCodes) {
            if (!longTag.containsKey(code)) {
                int glyphWidth = ttu.getGlyphWidth(code);
                Integer charCode = ttu.getCharacterCode(code);
                int[] metrics = charCode != null ? new int[]{code, glyphWidth, charCode} : new int[]{
                        code, glyphWidth};
                longTag.put(code, metrics);
            }
        }
        return getBytesFromCodePoints(glyphCodes);
    }


    /**
     * Writes the font definition to the document.
     *
     * @param writer the <CODE>PdfWriter</CODE> of this document
     */
    void writeFont(PdfWriter writer) {
        try {
            switch (fontType) {
                case BaseFont.FONT_TYPE_T3 -> baseFont.writeFont(writer, indirectReference, null);
                case BaseFont.FONT_TYPE_T1, BaseFont.FONT_TYPE_TT -> {
                    int firstChar;
                    int lastChar;
                    for (firstChar = 0; firstChar < 256; ++firstChar) {
                        if (shortTag[firstChar] != 0) {
                            break;
                        }
                    }
                    for (lastChar = 255; lastChar >= firstChar; --lastChar) {
                        if (shortTag[lastChar] != 0) {
                            break;
                        }
                    }
                    if (firstChar > 255) {
                        firstChar = 255;
                        lastChar = 255;
                    }
                    baseFont.writeFont(writer, indirectReference, new Object[]{firstChar, lastChar, shortTag, subset});
                }
                case BaseFont.FONT_TYPE_CJK -> baseFont.writeFont(writer, indirectReference, new Object[]{cjkTag});
                case BaseFont.FONT_TYPE_TTUNI -> baseFont.writeFont(writer, indirectReference,
                        new Object[]{longTag, subset, getFillerCmap(), glyphCodeCidsUsed,
                                glyphCids});
            }
        } catch (Exception e) {
            throw new ExceptionConverter(e);
        }
    }

    /**
     * Indicates if all the glyphs and widths for that particular encoding should be included in the document.
     *
     * @return <CODE>false</CODE> to include all the glyphs and widths.
     */
    public boolean isSubset() {
        return subset;
    }

    /**
     * Indicates if all the glyphs and widths for that particular encoding should be included in the document. Set to
     * <CODE>false</CODE> to include all.
     *
     * @param subset new value of property subset
     */
    public void setSubset(boolean subset) {
        this.subset = subset;
    }

    private record IVSResult(boolean found, int glyphCode, int vsCharCount) {

        static final IVSResult NOT_FOUND = new IVSResult(false, 0, 0);
    }
}
