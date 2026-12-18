/*
 * $Id: TrueTypeFontUnicode.java 4065 2009-09-16 23:09:11Z psoares33 $
 *
 * Copyright 2001, 2002 Paulo Soares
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

import org.openpdf.text.DocumentException;
import org.openpdf.text.Utilities;
import org.openpdf.text.error_messages.MessageLocalization;
import java.awt.font.GlyphVector;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Represents a True Type font with Unicode encoding. All the character in the font can be used directly by using the
 * encoding Identity-H or Identity-V. This is the only way to represent some character sets such as Thai.
 *
 * @author Paulo Soares (psoares@consiste.pt)
 */
class TrueTypeFontUnicode extends TrueTypeFont implements Comparator<int[]> {

    private static final byte[] rotbits = {(byte) 0x80, (byte) 0x40, (byte) 0x20, (byte) 0x10, (byte) 0x08, (byte) 0x04,
            (byte) 0x02, (byte) 0x01};

    /**
     * <CODE>true</CODE> if the encoding is vertical.
     */
    boolean vertical;

    Map<Integer, Integer> inverseCmap;

    /**
     * The glyph substitution of the font, read when it is first used.
     */
    private volatile GlyphSubstitution glyphSubstitution;

    /**
     * Creates a new TrueType font addressed by Unicode characters. The font will always be embedded.
     *
     * @param ttFile the location of the font on file. The file must end in '.ttf'. The modifiers after the name are
     *               ignored.
     * @param enc    the encoding to be applied to this font
     * @param emb    true if the font is to be embedded in the PDF
     * @param ttfAfm the font as a <CODE>byte</CODE> array
     * @throws DocumentException the font is invalid
     * @throws IOException       the font file could not be read
     */
    TrueTypeFontUnicode(String ttFile, String enc, boolean emb, byte[] ttfAfm, boolean forceRead)
            throws DocumentException, IOException {
        String nameBase = getBaseName(ttFile);
        String ttcName = getTTCName(nameBase);
        if (nameBase.length() < ttFile.length()) {
            style = ttFile.substring(nameBase.length());
        }
        encoding = enc;
        embedded = emb;
        fileName = ttcName;
        ttcIndex = "";
        if (ttcName.length() < nameBase.length()) {
            ttcIndex = nameBase.substring(ttcName.length() + 1);
        }
        fontType = FONT_TYPE_TTUNI;
        if ((fileName.toLowerCase().endsWith(".ttf") || fileName.toLowerCase().endsWith(".otf")
                || fileName.toLowerCase().endsWith(".ttc")) && ((enc.equals(IDENTITY_H) || enc.equals(IDENTITY_V))
                && emb)) {
            process(ttfAfm, forceRead);
            if (os_2.fsType == 2) {
                throw new DocumentException(
                        MessageLocalization.getComposedMessage("1.cannot.be.embedded.due.to.licensing.restrictions",
                                fileName + style));
            }
            // Sivan
            if ((cmap31 == null && !fontSpecific) || (cmap10 == null && fontSpecific)) {
                directTextToByte = true;
            }
            if (fontSpecific) {
                fontSpecific = false;
                String tempEncoding = encoding;
                encoding = "";
                createEncoding();
                encoding = tempEncoding;
                fontSpecific = true;
            }
        } else {
            throw new DocumentException(
                    MessageLocalization.getComposedMessage("1.2.is.not.a.ttf.font.file", fileName, style));
        }
        vertical = enc.endsWith("V");
    }

    private static String toHex4(int n) {
        String s = "0000" + Integer.toHexString(n);
        return s.substring(s.length() - 4);
    }

    /**
     * Gets an hex string in the format "&lt;HHHH&gt;".
     *
     * @param n the number
     * @return the hex string
     */
    static String toHex(int n) {
        if (n < 0x10000) {
            return "<" + toHex4(n) + ">";
        }
        n -= 0x10000;
        int high = (n / 0x400) + 0xd800;
        int low = (n % 0x400) + 0xdc00;
        return "[<" + toHex4(high) + toHex4(low) + ">]";
    }

    @Override
    void readCMaps() throws DocumentException, IOException {
        super.readCMaps();

        Map<Integer, int[]> cmap = null;
        if (cmapExt != null) {
            cmap = cmapExt;
        } else if (cmap31 != null) {
            cmap = cmap31;
        }

        if (cmap != null) {
            inverseCmap = new HashMap<>();
            for (Map.Entry<Integer, int[]> entry : cmap.entrySet()) {
                Integer code = entry.getKey();
                int[] metrics = entry.getValue();
                inverseCmap.put(metrics[0], code);
            }
        }
    }

    protected Integer getCharacterCode(int code) {
        return inverseCmap == null ? null : inverseCmap.get(code);
    }


    /**
     * Gets the width of a <CODE>char</CODE> in normalized 1000 units.
     *
     * @param char1 the unicode <CODE>char</CODE> to get the width of
     * @return the width in normalized 1000 units
     */
    @Override
    public int getWidth(int char1) {
        if (vertical) {
            return 1000;
        }
        if (fontSpecific) {
            if ((char1 & 0xff00) == 0 || (char1 & 0xff00) == 0xf000) {
                return getRawWidth(char1 & 0xff, null);
            } else {
                return 0;
            }
        } else {
            return getRawWidth(char1, encoding);
        }
    }

    /**
     * Gets the width of a <CODE>String</CODE> in normalized 1000 units.
     *
     * @param text the <CODE>String</CODE> to get the width of
     * @return the width in normalized 1000 units
     */
    @Override
    public int getWidth(String text) {
        if (vertical) {
            return text.length() * 1000;
        }
        int total = 0;
        if (fontSpecific) {
            char[] cc = text.toCharArray();
            for (char c : cc) {
                if ((c & 0xff00) == 0 || (c & 0xff00) == 0xf000) {
                    total += getRawWidth(c & 0xff, null);
                }
            }
        } else {
            if (KhmerShaper.containsKhmer(text) && !getGlyphSubstitution().isEmpty()) {
                // subscript consonants and vowel signs are narrower than the characters they are written with
                for (GlyphSubstitution.Glyph glyph : substituteGlyphs(text, null)) {
                    total += getGlyphWidth(glyph.code());
                }
                return total;
            }
            int len = text.length();
            for (int k = 0; k < len; ++k) {
                if (Utilities.isSurrogatePair(text, k)) {
                    total += getRawWidth(Utilities.convertToUtf32(text, k), encoding);
                    ++k;
                } else {
                    total += getRawWidth(text.charAt(k), encoding);
                }
            }
        }
        return total;
    }

    /**
     * Converts a text to the glyphs of the font after its glyph substitution, with the characters of Khmer
     * syllables in the order they are written.
     *
     * @param text     the text
     * @param language the language of the text, an OpenType language tag, or {@code null} for the default
     * @return the glyphs; characters the font has no glyph for are left out
     */
    List<GlyphSubstitution.Glyph> substituteGlyphs(String text, String language) {
        List<GlyphSubstitution.Glyph> glyphs;
        if (KhmerShaper.containsKhmer(text)) {
            glyphs = KhmerShaper.glyphs(text, codePoint -> {
                int[] metrics = getMetricsTT(codePoint);
                return metrics == null ? -1 : metrics[0];
            });
        } else {
            glyphs = new ArrayList<>(text.length());
            text.codePoints().forEach(codePoint -> {
                int[] metrics = getMetricsTT(codePoint);
                if (metrics != null) {
                    glyphs.add(new GlyphSubstitution.Glyph(metrics[0], codePoint));
                }
            });
        }
        return getGlyphSubstitution().substitute(glyphs, language);
    }

    int[][] getSentenceMissingCmap(String text, GlyphVector glyphVector) {
        char[] chars = text.toCharArray();
        int[] glyphCodes = glyphVector.getGlyphCodes(0, glyphVector.getNumGlyphs(),
                new int[glyphVector.getNumGlyphs()]);

        List<int[]> missingCmapList = new ArrayList<>();
        for (int i = 0; i < glyphCodes.length; i++) {
            int charIndex = glyphVector.getGlyphCharIndex(i);
            int glyphCode = glyphCodes[i];
            Integer cmapCharactherCode = getCharacterCode(glyphCode);
            if (cmapCharactherCode == null) {
                missingCmapList.add(new int[]{glyphCode, chars[charIndex]});
            }
        }

        return missingCmapList.toArray(new int[missingCmapList.size()][]);
    }

    /**
     * Creates a ToUnicode CMap to allow copy and paste from Acrobat.
     *
     * @param metrics metrics[0] contains the glyph index and metrics[2] contains the Unicode code
     * @return the stream representing this CMap or <CODE>null</CODE>
     */
    private PdfStream getToUnicode(int[][] metrics, boolean unicodeAtZero) {
        metrics = filterCmapMetrics(metrics);
        if (metrics.length == 0) {
            return null;
        }
        StringBuilder buf = new StringBuilder(
                """
                        /CIDInit /ProcSet findresource begin
                        12 dict begin
                        begincmap
                        /CIDSystemInfo
                        << /Registry (TTX+0)
                        /Ordering (T42UV)
                        /Supplement 0
                        >> def
                        /CMapName /TTX+0 def
                        /CMapType 2 def
                        1 begincodespacerange
                        <0000><FFFF>
                        endcodespacerange
                        """);
        int size = 0;
        for (int k = 0; k < metrics.length; ++k) {
            if (size == 0) {
                if (k != 0) {
                    buf.append("endbfrange\n");
                }
                size = Math.min(100, metrics.length - k);
                buf.append(size).append(" beginbfrange\n");
            }
            --size;
            int[] metric = metrics[k];
            String fromTo = toHex(metric[0]);
            String unicode;
            if (metric.length == 4) {
                unicode = toHex(metric[2], metric[3]);
            } else if (unicodeAtZero && metric[2] <= 0xFFFF) {
                unicode = fromTo;
            } else {
                unicode = toHex(metric[2]);
            }
            buf.append(fromTo).append(fromTo).append(unicode).append('\n');
        }
        buf.append(
                """
                        endbfrange
                        endcmap
                        CMapName currentdict /CMap defineresource pop
                        end end
                        """);
        String s = buf.toString();
        PdfStream stream = new PdfStream(PdfEncodings.convertToBytes(s, null));
        stream.flateCompress(compressionLevel);
        return stream;
    }

    private int[][] filterCmapMetrics(int[][] metrics) {
        if (metrics.length == 0) {
            return metrics;
        }

        List<int[]> cmapMetrics = new ArrayList<>(metrics.length);
        for (int[] metric : metrics) {
            // PdfContentByte.showText(GlyphVector) uses glyphs that might not
            // map to a character.
            // the glyphs are included in the metrics array, but we need to
            // exclude them from the cmap.
            if (metric.length >= 3) {
                cmapMetrics.add(metric);
            }
        }

        if (cmapMetrics.size() == metrics.length) {
            return metrics;
        }

        return cmapMetrics.toArray(new int[0][]);
    }

    /**
     * Generates the CIDFontTyte2 dictionary.
     *
     * @param fontDescriptor the indirect reference to the font descriptor
     * @param subsetPrefix   the subset prefix
     * @param metrics        the horizontal width metrics
     * @return a stream
     */
    private PdfDictionary getCIDFontType2(PdfWriter writer, PdfIndirectReference fontDescriptor,
            String subsetPrefix, int[][] metrics, boolean unicodeMode,
            Map<Integer, Integer> glyphCids) throws DocumentException {
        PdfDictionary dic = new PdfDictionary(PdfName.FONT);
        if (cff) {
            dic.put(PdfName.SUBTYPE, PdfName.CIDFONTTYPE0);
            dic.put(PdfName.BASEFONT, new PdfName(subsetPrefix + fontName + "-" + encoding));
        } else {
            dic.put(PdfName.SUBTYPE, PdfName.CIDFONTTYPE2);
            dic.put(PdfName.BASEFONT, new PdfName(subsetPrefix + fontName));
        }
        dic.put(PdfName.FONTDESCRIPTOR, fontDescriptor);
        if (unicodeMode) {
            putCidToGidMap(writer, dic, metrics, glyphCids);
        } else if (!cff) {
            dic.put(PdfName.CIDTOGIDMAP, PdfName.IDENTITY);
        }
        PdfDictionary cdic = new PdfDictionary();
        cdic.put(PdfName.REGISTRY, new PdfString("Adobe"));
        cdic.put(PdfName.ORDERING, new PdfString("Identity"));
        cdic.put(PdfName.SUPPLEMENT, new PdfNumber(0));
        dic.put(PdfName.CIDSYSTEMINFO, cdic);
        if (!vertical) {
            dic.put(PdfName.DW, new PdfNumber(1000));
            PdfLiteral widths = buildWidthLiteral(metrics);
            if (widths != null) {
                dic.put(PdfName.W, widths);
            }
        }
        return dic;
    }

    /**
     * Writes the CIDToGIDMap as a flate compressed stream. Every Unicode code point CID maps to
     * its glyph, and each fallback CID maps to the glyph it was assigned to.
     */
    private void putCidToGidMap(PdfWriter writer, PdfDictionary dic, int[][] metrics,
            Map<Integer, Integer> glyphCids) throws DocumentException {
        try {
            byte[] cidToGid = new byte[65536 * 2];
            for (int[] metric : metrics) {
                if (isGlyphKeyedCidEntry(metric)) {
                    continue;
                }
                int cid = metric[0];
                int gid = metric[2];
                if (cid >= 0 && cid < 65536) {
                    cidToGid[cid * 2] = (byte) (gid >> 8);
                    cidToGid[cid * 2 + 1] = (byte) (gid & 0xff);
                }
            }
            glyphCids.forEach((glyph, cid) -> {
                cidToGid[cid * 2] = (byte) (glyph >> 8);
                cidToGid[cid * 2 + 1] = (byte) (glyph & 0xff);
            });
            PdfStream cidToGidStream = new PdfStream(cidToGid);
            cidToGidStream.flateCompress(compressionLevel);
            dic.put(PdfName.CIDTOGIDMAP, writer.addToBody(cidToGidStream).getIndirectReference());
        } catch (IOException e) {
            throw new DocumentException(e);
        }
    }

    /**
     * Builds the widths array keyed by CID, leaving out the glyphs that use the default width.
     */
    private static PdfLiteral buildWidthLiteral(int[][] metrics) {
        StringBuilder buf = new StringBuilder("[");
        int lastNumber = -10;
        boolean firstTime = true;
        for (int[] metric : metrics) {
            if (metric[1] == 1000) {
                continue;
            }
            int m = metric[0];
            if (m == lastNumber + 1) {
                buf.append(' ').append(metric[1]);
            } else {
                if (!firstTime) {
                    buf.append(']');
                }
                firstTime = false;
                buf.append(m).append('[').append(metric[1]);
            }
            lastNumber = m;
        }
        if (buf.length() > 1) {
            buf.append("]]");
            return new PdfLiteral(buf.toString());
        }
        return null;
    }

    /**
     * Generates the font dictionary.
     *
     * @param descendant   the descendant dictionary
     * @param subsetPrefix the subset prefix
     * @param toUnicode    the ToUnicode stream
     * @return the stream
     */
    private PdfDictionary getFontBaseType(PdfIndirectReference descendant, String subsetPrefix,
            PdfIndirectReference toUnicode) {
        PdfDictionary dic = new PdfDictionary(PdfName.FONT);

        dic.put(PdfName.SUBTYPE, PdfName.TYPE0);
        // The PDF Reference manual advises to add -encoding to CID font names
        if (cff) {
            dic.put(PdfName.BASEFONT, new PdfName(subsetPrefix + fontName + "-" + encoding));
        } else {
            dic.put(PdfName.BASEFONT, new PdfName(subsetPrefix + fontName));
        }
        dic.put(PdfName.ENCODING, new PdfName(encoding));
        dic.put(PdfName.DESCENDANTFONTS, new PdfArray(descendant));
        if (toUnicode != null) {
            dic.put(PdfName.TOUNICODE, toUnicode);
        }
        return dic;
    }

    /**
     * The method used to sort the metrics array.
     *
     * @param o1 the first element
     * @param o2 the second element
     * @return the comparison
     */
    public int compare(int[] o1, int[] o2) {
        int m1 = (o1)[0];
        int m2 = (o2)[0];
        return Integer.compare(m1, m2);
    }

    private static void checkWriteFontParams(Object[] params) {
        if (params == null || params.length < 3) {
            throw new IllegalArgumentException(
                    "The parameters must contain the used glyphs, the subset flag and the filler cmap");
        }
    }

    /**
     * Outputs to the writer the font dictionaries and streams.
     *
     * @param writer the writer for this document
     * @param ref    the font indirect reference
     * @param params several parameters that depend on the font type
     * @throws IOException       on error
     * @throws DocumentException error in generating the object
     */
    @Override
    @SuppressWarnings("unchecked")
    void writeFont(PdfWriter writer, PdfIndirectReference ref, Object[] params) throws DocumentException, IOException {
        checkWriteFontParams(params);
        HashMap<Integer, int[]> longTag = (HashMap<Integer, int[]>) params[0];
        Map<Integer, int[]> fillerCmap = (Map<Integer, int[]>) params[2];
        boolean glyphCodeCidsUsed = params.length > 3 && Boolean.TRUE.equals(params[3]);
        Map<Integer, Integer> glyphCids = params.length > 4 && params[4] instanceof Map<?, ?> emitted
                ? (Map<Integer, Integer>) emitted : Map.of();
        addRangeUni(longTag, true, subset);
        boolean unicodeMode = !cff && !fontSpecific && !glyphCodeCidsUsed;
        int[][] metrics;
        int[][] toUnicodeMetrics;
        if (unicodeMode) {
            UnicodeCidMetrics unicodeMetrics = buildUnicodeCidMetrics(longTag, fillerCmap, glyphCids);
            metrics = unicodeMetrics.widths();
            toUnicodeMetrics = unicodeMetrics.toUnicode();
        } else {
            metrics = longTag.values().toArray(new int[0][]);
            Arrays.sort(metrics, this);
            toUnicodeMetrics = mergeMetricsAndFillerCmap(metrics, fillerCmap);
        }
        PdfObject pobj;
        PdfIndirectObject obj;
        PdfIndirectReference cidset = writeCidSet(writer, metrics);
        PdfIndirectReference indFont = writeFontProgram(writer, longTag);
        String subsetPrefix = "";
        if (subset) {
            subsetPrefix = createSubsetPrefix();
        }
        PdfDictionary dic = getFontDescriptor(indFont, subsetPrefix, cidset);
        obj = writer.addToBody(dic);
        indFont = obj.getIndirectReference();

        pobj = getCIDFontType2(writer, indFont, subsetPrefix, metrics, unicodeMode, glyphCids);
        obj = writer.addToBody(pobj);
        indFont = obj.getIndirectReference();

        pobj = getToUnicode(toUnicodeMetrics, unicodeMode);
        PdfIndirectReference toUnicodeRef = null;

        if (pobj != null) {
            obj = writer.addToBody(pobj);
            toUnicodeRef = obj.getIndirectReference();
        }

        pobj = getFontBaseType(indFont, subsetPrefix, toUnicodeRef);
        writer.addToBody(pobj, ref);
    }

    /**
     * Writes the CIDSet stream, which has one bit for every CID that is used, when the document needs one.
     *
     * @param metrics the metrics of the used CIDs, sorted by CID
     * @return the reference of the stream, or <CODE>null</CODE> if the document does not need a CIDSet
     */
    private PdfIndirectReference writeCidSet(PdfWriter writer, int[][] metrics) throws IOException {
        if (!includeCidSet && writer.getPDFXConformance() != PdfWriter.PDFA1A
                && writer.getPDFXConformance() != PdfWriter.PDFA1B) {
            return null;
        }
        // PDF/A-2 and PDF/A-3 (rule 6.2.11.4.2) require a CIDSet to identify all CIDs of the font program, also of a
        // subset. The CIDSet is optional there, so it is left out. PDF 2.0, on which PDF/A-4 is based, deprecates it.
        if (writer.isPdfA2() || writer.isPdfA3() || writer.isPdfA4()) {
            return null;
        }
        // PDF/UA-1 (rule 7.21.4.2) has the same requirement. Only PDF/A-1 requires the CIDSet of a subset.
        if (writer.getPDFUAConformance() == PdfWriter.PDFUA1 && !writer.isPdfA1()) {
            return null;
        }
        PdfStream stream;
        if (metrics.length == 0) {
            stream = new PdfStream(new byte[]{(byte) 0x80});
        } else {
            int top = metrics[metrics.length - 1][0];
            byte[] bt = new byte[top / 8 + 1];
            for (int[] metric : metrics) {
                int v = metric[0];
                bt[v / 8] |= rotbits[v % 8];
            }
            stream = new PdfStream(bt);
            stream.flateCompress(compressionLevel);
        }
        return writer.addToBody(stream).getIndirectReference();
    }

    /**
     * Writes the font program: the CFF or the TrueType font, as a subset if the font is subsetted.
     *
     * @param longTag the used glyphs
     * @return the reference of the font program
     */
    private PdfIndirectReference writeFontProgram(PdfWriter writer, HashMap<Integer, int[]> longTag)
            throws IOException, DocumentException {
        PdfObject fontProgram;
        // sivan: cff
        if (cff) {
            byte[] b = readCffFont();
            if (subset || subsetRanges != null) {
                CFFFontSubset cffSubset = new CFFFontSubset(new RandomAccessFileOrArray(b), longTag);
                b = cffSubset.Process(cffSubset.getNames()[0]);
            }
            fontProgram = new StreamFont(b, "CIDFontType0C", compressionLevel);
        } else {
            byte[] b;
            if (subset || directoryOffset != 0) {
                TrueTypeFontSubSet sb = new TrueTypeFontSubSet(fileName, new RandomAccessFileOrArray(rf), longTag,
                        directoryOffset, false, false);
                b = sb.process();
            } else {
                b = getFullFont();
            }
            int[] lengths = new int[]{b.length};
            fontProgram = new StreamFont(b, lengths, compressionLevel);
        }
        return writer.addToBody(fontProgram).getIndirectReference();
    }

    /**
     * The metrics of a font written with Unicode code point CIDs. This is not a record, because a record compares
     * arrays by identity.
     */
    private static final class UnicodeCidMetrics {

        private final int[][] widths;
        private final int[][] toUnicode;

        UnicodeCidMetrics(int[][] widths, int[][] toUnicode) {
            this.widths = widths;
            this.toUnicode = toUnicode;
        }

        int[][] widths() {
            return widths;
        }

        int[][] toUnicode() {
            return toUnicode;
        }
    }

    /**
     * Includes the assigned CID in both the glyph width table and its Unicode mapping.
     */
    private UnicodeCidMetrics buildUnicodeCidMetrics(Map<Integer, int[]> longTag,
            Map<Integer, int[]> fillerCmap, Map<Integer, Integer> glyphCids) {
        Map<Integer, int[]> metricsMap = new HashMap<>();
        for (int[] m : buildUnicodeMetrics(longTag)) {
            metricsMap.put(m[0], m);
        }
        glyphCids.forEach((glyph, cid) -> {
            int[] metric = longTag.get(glyph).clone();
            metric[0] = cid;
            metricsMap.put(cid, metric);
        });
        int[][] widths = metricsMap.values().toArray(new int[0][]);
        Arrays.sort(widths, this);
        Map<Integer, int[]> toUnicodeMap = new HashMap<>(metricsMap);
        for (int[] row : fillerCmap.values()) {
            toUnicodeMap.putIfAbsent(row[1], new int[]{row[1], 0, row[0]});
        }
        int[][] toUnicode = toUnicodeMap.values().toArray(new int[0][]);
        Arrays.sort(toUnicode, this);
        return new UnicodeCidMetrics(widths, toUnicode);
    }

    /**
     * The Unicode CIDs a BMP character can require, even if it is emitted after a fallback glyph.
     */
    BitSet reservedUnicodeCids() {
        BitSet reserved = new BitSet();
        reserveBmpCids(reserved, cmapExt);
        reserveBmpCids(reserved, cmap31);
        reserveBmpCids(reserved, cmap10);
        return reserved;
    }

    private static void reserveBmpCids(BitSet reserved, Map<Integer, int[]> cmap) {
        if (cmap != null) {
            for (int unicode : cmap.keySet()) {
                if (unicode <= Character.MAX_VALUE) {
                    reserved.set(unicode);
                }
            }
        }
    }

    /**
     * Tells a metric that needs a fallback CID: a variation sequence glyph, a glyph
     * without a Unicode mapping or a character outside the BMP.
     */
    private static boolean isGlyphKeyedCidEntry(int[] metric) {
        return metric.length == 4 || metric.length < 3
                || (metric.length >= 3 && metric[2] > 0xFFFF);
    }

    private int[][] buildUnicodeMetrics(Map<Integer, int[]> longTag) {
        Set<Integer> usedGlyphs = longTag.keySet();
        Map<Integer, int[]> result = new HashMap<>();
        addBmpCmapEntries(result, cmapExt, usedGlyphs);
        addBmpCmapEntries(result, cmap31, usedGlyphs);
        addBmpCmapEntries(result, cmap10, usedGlyphs);
        for (int[] m : longTag.values()) {
            // Glyph-keyed entries have separate CIDs and must not claim the base code point.
            if (m == null || isGlyphKeyedCidEntry(m)) {
                continue;
            }
            result.putIfAbsent(m[2], new int[]{m[2], m[1], m[0]});
        }
        return result.values().toArray(new int[0][]);
    }

    private static void addBmpCmapEntries(Map<Integer, int[]> result,
            Map<Integer, int[]> cmap, Set<Integer> usedGlyphs) {
        if (cmap == null) {
            return;
        }
        for (Map.Entry<Integer, int[]> e : cmap.entrySet()) {
            int unicode = e.getKey();
            if (unicode > 0xFFFF) {
                continue;
            }
            int[] v = e.getValue();
            if (usedGlyphs.contains(v[0])) {
                result.putIfAbsent(unicode, new int[]{unicode, v[1], v[0]});
            }
        }
    }

    public int[][] mergeMetricsAndFillerCmap(int[][] metric, Map<Integer, int[]> fillerCmap) {
        Map<Integer, int[]> result = new HashMap<>();
        for (int[] ints : metric) {
            result.put(ints[0], ints);
        }

        for (Map.Entry<Integer, int[]> entry : fillerCmap.entrySet()) {
            int[] row = entry.getValue();
            result.put(entry.getKey(), new int[]{row[0], 0, row[1]});
        }

        return result.values().toArray(new int[0][]);
    }

    /**
     * Returns the glyph substitution of the font, read from its GSUB table when it is first used.
     *
     * @return the glyph substitution, {@link GlyphSubstitution#NONE} if the font has no usable GSUB table
     */
    GlyphSubstitution getGlyphSubstitution() {
        GlyphSubstitution result = glyphSubstitution;
        if (result == null) {
            result = GlyphSubstitution.of(readTable("GSUB"), readTable("GDEF"));
            glyphSubstitution = result;
        }
        return result;
    }

    private byte[] readTable(String name) {
        int[] location = tables == null ? null : tables.get(name);
        if (location == null || location[1] <= 0) {
            return null;
        }
        try (RandomAccessFileOrArray file = new RandomAccessFileOrArray(rf)) {
            file.reOpen();
            if ((long) location[0] + location[1] > file.length()) {
                return null;
            }
            byte[] table = new byte[location[1]];
            file.seek(location[0]);
            file.readFully(table);
            return table;
        } catch (IOException _) {
            return null;
        }
    }

    /**
     * Returns a PdfStream object with the full font program.
     *
     * @return a PdfStream with the font program
     * @since 2.1.3
     */
    @Override
    public PdfStream getFullFontStream() throws IOException, DocumentException {
        if (cff) {
            return new StreamFont(readCffFont(), "CIDFontType0C", compressionLevel);
        }
        return super.getFullFontStream();
    }

    /**
     * A forbidden operation. Will throw a null pointer exception.
     *
     * @param text the text
     * @return always <CODE>null</CODE>
     */
    @Override
    byte[] convertToBytes(String text) {
        return null;
    }

    @Override
    byte[] convertToBytes(int char1) {
        return null;
    }

    /**
     * Gets the glyph index and metrics for a character.
     *
     * @param c the character
     * @return an <CODE>int</CODE> array with {glyph index, width}
     */
    @Override
    public int[] getMetricsTT(int c) {
        if (cmapExt != null) {
            return cmapExt.get(c);
        }
        Map<Integer, int[]> map;
        if (fontSpecific) {
            map = cmap10;
        } else {
            map = cmap31;
        }
        if (map == null) {
            return null;
        }
        if (fontSpecific) {
            if ((c & 0xffffff00) == 0 || (c & 0xffffff00) == 0xf000) {
                return map.get(c & 0xff);
            } else {
                return null;
            }
        } else {
            return map.get(c);
        }
    }

    /**
     * Checks if a character exists in this font.
     *
     * @param c the character to check
     * @return <CODE>true</CODE> if the character has a glyph,
     * <CODE>false</CODE> otherwise
     */
    @Override
    public boolean charExists(int c) {
        return getMetricsTT(c) != null;
    }

    /**
     * Sets the character advance.
     *
     * @param c       the character
     * @param advance the character advance normalized to 1000 units
     * @return <CODE>true</CODE> if the advance was set,
     * <CODE>false</CODE> otherwise
     */
    @Override
    public boolean setCharAdvance(int c, int advance) {
        int[] m = getMetricsTT(c);
        if (m == null) {
            return false;
        }
        m[1] = advance;
        return true;
    }

    @Override
    public int[] getCharBBox(int c) {
        if (bboxes == null) {
            return null;
        }
        int[] m = getMetricsTT(c);
        if (m == null) {
            return null;
        }
        return bboxes[m[0]];
    }

    /**
     * Converts two Unicode code points to a combined hex string in the format [<hex1hex2>]
     *
     * @param codePoint1 The first Unicode code point to convert
     * @param codePoint2 The second Unicode code point to convert
     * @return Combined hex string with specified format
     */
    private String toHex(int codePoint1, int codePoint2) {
        String hexStr1 = convertCodePointToHex(codePoint1);
        String hexStr2 = convertCodePointToHex(codePoint2);
        return "[<" + hexStr1 + hexStr2 + ">]";
    }

    /**
     * Converts a single Unicode code point to 4-digit hex string
     * Handles both BMP (Basic Multilingual Plane) and supplementary plane characters
     */
    private String convertCodePointToHex(int codePoint) {
        final int BMP_MAX_CODE_POINT = 65536;
        final int SURROGATE_DIVISOR = 1024;
        final char HIGH_SURROGATE_BASE = '\ud800';
        final char LOW_SURROGATE_BASE = '\udc00';

        if (codePoint < BMP_MAX_CODE_POINT) {
            return toHex4(codePoint);
        } else {
            int adjustedCodePoint = codePoint - BMP_MAX_CODE_POINT;
            int highSurrogate = adjustedCodePoint / SURROGATE_DIVISOR + HIGH_SURROGATE_BASE;
            int lowSurrogate = adjustedCodePoint % SURROGATE_DIVISOR + LOW_SURROGATE_BASE;
            return toHex4(highSurrogate) + toHex4(lowSurrogate);
        }
    }

}
