/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import java.io.IOException;
import java.util.Arrays;

import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;

/**
 * A Type 0 font with the {@code Identity-H} CMap (PDF 32000-1, section 9.7.5.2): every character code is two bytes
 * and is the CID of its glyph.
 *
 * <p>For a {@code CIDFontType2} font, whose glyphs are in a TrueType program, the {@code CIDToGIDMap} of the CIDFont
 * gives the glyph index of a CID (section 9.7.4.2). Without a map, or with {@code /Identity}, the CID is the glyph
 * index.</p>
 */
final class CidFont {

    private static final PdfName IDENTITY_H = new PdfName("Identity-H");
    private static final int MAX_MAP_BYTES = 0x10000 * 2;

    private final PdfDictionary descriptor;
    private final boolean trueType;
    private final byte[] cidToGidMap;

    private CidFont(PdfDictionary descriptor, boolean trueType, byte[] cidToGidMap) {
        this.descriptor = descriptor;
        this.trueType = trueType;
        this.cidToGidMap = cidToGidMap;
    }

    /**
     * Reads a font dictionary.
     *
     * @param font a font dictionary
     * @return the font, or {@code null} if it is not a Type 0 font with the {@code Identity-H} CMap
     */
    static CidFont of(PdfDictionary font) {
        if (!PdfName.TYPE0.equals(font.getAsName(PdfName.SUBTYPE))
                || !IDENTITY_H.equals(font.getAsName(PdfName.ENCODING))) {
            return null;
        }
        PdfArray descendants = font.getAsArray(PdfName.DESCENDANTFONTS);
        if (descendants == null || descendants.isEmpty()
                || !(PdfReader.getPdfObject(descendants.getPdfObject(0)) instanceof PdfDictionary cidFont)) {
            return null;
        }
        boolean trueType = PdfName.CIDFONTTYPE2.equals(cidFont.getAsName(PdfName.SUBTYPE));
        byte[] map = trueType ? readCidToGidMap(cidFont.get(PdfName.CIDTOGIDMAP)) : null;
        return new CidFont(cidFont.getAsDict(PdfName.FONTDESCRIPTOR), trueType, map);
    }

    private static byte[] readCidToGidMap(PdfObject entry) {
        if (!(PdfReader.getPdfObject(entry) instanceof PRStream stream)) {
            return null;
        }
        try {
            byte[] map = PdfReader.getStreamBytes(stream);
            return map.length > MAX_MAP_BYTES ? Arrays.copyOf(map, MAX_MAP_BYTES) : map;
        } catch (IOException | RuntimeException _) {
            return null;
        }
    }

    /**
     * @return the font descriptor of the CIDFont, or {@code null} if it has none
     */
    PdfDictionary descriptor() {
        return descriptor;
    }

    /**
     * @return whether the glyphs are in a TrueType program, so that a CID selects a glyph by its index
     */
    boolean isTrueType() {
        return trueType;
    }

    /**
     * @param cid a CID of the font
     * @return the index of the glyph of {@code cid} in the TrueType program, 0 if the map has no glyph for it
     */
    int glyphIndex(int cid) {
        if (cidToGidMap == null) {
            return cid;
        }
        int index = cid * 2;
        if (index + 1 >= cidToGidMap.length) {
            return 0;
        }
        return ((cidToGidMap[index] & 0xff) << 8) | (cidToGidMap[index + 1] & 0xff);
    }
}
