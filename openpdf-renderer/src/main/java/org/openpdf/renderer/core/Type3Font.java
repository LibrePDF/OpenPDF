/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import java.awt.geom.AffineTransform;

import org.openpdf.text.pdf.PRIndirectReference;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;

/**
 * A Type 3 font (PDF 32000-1, section 9.6.5): a font whose glyphs are content streams.
 *
 * <p>The glyph of a character code is found through the {@code /Differences} array of the encoding, which
 * names the glyph, and the {@code /CharProcs} dictionary, which holds the content stream for that name.</p>
 */
final class Type3Font {

    private static final int CODES = 256;
    private static final PdfName TYPE3 = new PdfName("Type3");

    private final PRStream[] glyphs = new PRStream[CODES];
    private final float[] widths = new float[CODES];
    private final AffineTransform fontMatrix;
    private final PdfDictionary resources;

    private Type3Font(PdfDictionary font) {
        PdfArray matrix = font.getAsArray(PdfName.FONTMATRIX);
        if (matrix != null && matrix.size() >= 6) {
            fontMatrix = new AffineTransform(
                    OpenPdfCorePageRenderer.floatAt(matrix, 0), OpenPdfCorePageRenderer.floatAt(matrix, 1),
                    OpenPdfCorePageRenderer.floatAt(matrix, 2), OpenPdfCorePageRenderer.floatAt(matrix, 3),
                    OpenPdfCorePageRenderer.floatAt(matrix, 4), OpenPdfCorePageRenderer.floatAt(matrix, 5));
        } else {
            fontMatrix = AffineTransform.getScaleInstance(0.001, 0.001);
        }
        resources = font.getAsDict(PdfName.RESOURCES);
        readGlyphs(font);
        readWidths(font);
    }

    /**
     * Reads a font dictionary.
     *
     * @param font the font dictionary
     * @return the font, or {@code null} if the dictionary is not a Type 3 font
     */
    static Type3Font of(PdfDictionary font) {
        if (font == null || !TYPE3.equals(font.getAsName(PdfName.SUBTYPE))) {
            return null;
        }
        return new Type3Font(font);
    }

    private void readGlyphs(PdfDictionary font) {
        PdfDictionary procedures = font.getAsDict(PdfName.CHARPROCS);
        PdfDictionary encoding = font.getAsDict(PdfName.ENCODING);
        PdfArray differences = encoding == null ? null : encoding.getAsArray(PdfName.DIFFERENCES);
        if (procedures == null || differences == null) {
            return;
        }
        int code = 0;
        for (int k = 0; k < differences.size(); k++) {
            PdfObject entry = differences.getDirectObject(k);
            if (entry instanceof PdfNumber number) {
                code = number.intValue();
            } else if (entry instanceof PdfName name) {
                if (code >= 0 && code < CODES) {
                    glyphs[code] = stream(procedures.get(name));
                }
                code++;
            }
        }
    }

    private void readWidths(PdfDictionary font) {
        PdfNumber firstChar = font.getAsNumber(PdfName.FIRSTCHAR);
        PdfArray values = font.getAsArray(PdfName.WIDTHS);
        if (firstChar == null || values == null) {
            return;
        }
        int first = firstChar.intValue();
        for (int k = 0; k < values.size(); k++) {
            long code = (long) first + k;
            PdfNumber width = values.getAsNumber(k);
            if (code >= 0 && code < CODES && width != null) {
                widths[(int) code] = width.floatValue();
            }
        }
    }

    private static PRStream stream(PdfObject object) {
        PdfObject direct = object instanceof PRIndirectReference reference
                ? PdfReader.getPdfObject(reference) : object;
        return direct instanceof PRStream stream ? stream : null;
    }

    /**
     * Gets the content stream that draws a character.
     *
     * @param code the character code, 0 to 255
     * @return the content stream, or {@code null} if the font has no glyph for the code
     */
    PRStream glyph(int code) {
        return glyphs[code & 0xFF];
    }

    /**
     * Gets the width of a character in text space, for a font size of 1.
     *
     * @param code the character code, 0 to 255
     * @return the width
     */
    float width(int code) {
        return (float) (widths[code & 0xFF] * fontMatrix.getScaleX());
    }

    /**
     * The matrix that maps the coordinates of the glyphs to text space.
     */
    AffineTransform fontMatrix() {
        return new AffineTransform(fontMatrix);
    }

    /**
     * The resources of the glyphs, or {@code null} if they use the resources of the page.
     */
    PdfDictionary resources() {
        return resources;
    }
}
