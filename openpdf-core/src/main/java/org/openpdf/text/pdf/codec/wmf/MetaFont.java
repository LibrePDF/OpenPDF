/*
 * $Id: MetaFont.java 3373 2008-05-12 16:21:24Z xlv $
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

package org.openpdf.text.pdf.codec.wmf;

import org.openpdf.text.Document;
import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.pdf.BaseFont;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.Locale;

public class MetaFont extends MetaObject {

    static final String[] fontNames = {
            "Courier", "Courier-Bold", "Courier-Oblique", "Courier-BoldOblique",
            "Helvetica", "Helvetica-Bold", "Helvetica-Oblique", "Helvetica-BoldOblique",
            "Times-Roman", "Times-Bold", "Times-Italic", "Times-BoldItalic",
            "Symbol", "ZapfDingbats"};

    static final int MARKER_BOLD = 1;
    static final int MARKER_ITALIC = 2;
    static final int MARKER_COURIER = 0;
    static final int MARKER_HELVETICA = 4;
    static final int MARKER_TIMES = 8;
    static final int MARKER_SYMBOL = 12;

    static final int DEFAULT_PITCH = 0;
    static final int FIXED_PITCH = 1;
    static final int VARIABLE_PITCH = 2;
    static final int FF_DONTCARE = 0;
    static final int FF_ROMAN = 1;
    static final int FF_SWISS = 2;
    static final int FF_MODERN = 3;
    static final int FF_SCRIPT = 4;
    static final int FF_DECORATIVE = 5;
    static final int BOLDTHRESHOLD = 600;
    static final int nameSize = 32;
    static final int ETO_OPAQUE = 2;
    static final int ETO_CLIPPED = 4;

    int height;
    float angle;
    int bold;
    int italic;
    boolean underline;
    boolean strikeout;
    int charset;
    int pitchAndFamily;
    String faceName = "arial";
    BaseFont font = null;
    private int simulatedStyle = Font.NORMAL;

    public MetaFont() {
        type = META_FONT;
    }

    public void init(InputMeta in) throws IOException {
        height = Math.abs(in.readShort());
        in.skip(2);
        angle = (float) (in.readShort() / 1800.0 * Math.PI);
        in.skip(2);
        bold = (in.readShort() >= BOLDTHRESHOLD ? MARKER_BOLD : 0);
        italic = (in.readByte() != 0 ? MARKER_ITALIC : 0);
        underline = (in.readByte() != 0);
        strikeout = (in.readByte() != 0);
        charset = in.readByte();
        in.skip(3);
        pitchAndFamily = in.readByte();
        byte[] name = new byte[nameSize];
        int k;
        for (k = 0; k < nameSize; ++k) {
            int c = in.readByte();
            if (c == 0) {
                break;
            }
            name[k] = (byte) c;
        }
        try {
            faceName = new String(name, 0, k, "Cp1252");
        } catch (UnsupportedEncodingException _) {
            faceName = new String(name, 0, k);
        }
        faceName = faceName.toLowerCase(Locale.ROOT);
    }

    public BaseFont getFont() {
        if (font != null) {
            return font;
        }
        // the face name comes from the image, so it is only looked up as a font name, never as a file or URL
        Font ff2 = FontFactory.getFontImp().getRegisteredFont(faceName, BaseFont.CP1252, true, 10,
                ((italic != 0) ? Font.ITALIC : 0) | ((bold != 0) ? Font.BOLD : 0), null);
        font = ff2.getBaseFont();
        if (font != null) {
            simulatedStyle = ff2.getStyle();
            return font;
        }
        String fontName;
        if (faceName.contains("courier") || faceName.contains("terminal")
                || faceName.contains("fixedsys")) {
            fontName = fontNames[MARKER_COURIER + italic + bold];
        } else if (faceName.contains("ms sans serif") || faceName.contains("arial")
                || faceName.contains("system")) {
            fontName = fontNames[MARKER_HELVETICA + italic + bold];
        } else if (faceName.contains("arial black")) {
            fontName = fontNames[MARKER_HELVETICA + italic + MARKER_BOLD];
        } else if (faceName.contains("times") || faceName.contains("ms serif")
                || faceName.contains("roman")) {
            fontName = fontNames[MARKER_TIMES + italic + bold];
        } else if (faceName.contains("symbol")) {
            fontName = fontNames[MARKER_SYMBOL];
        } else {
            int pitch = pitchAndFamily & 3;
            int family = (pitchAndFamily >> 4) & 7;
            switch (family) {
                case FF_MODERN -> fontName = fontNames[MARKER_COURIER + italic + bold];
                case FF_ROMAN -> fontName = fontNames[MARKER_TIMES + italic + bold];
                case FF_SWISS, FF_SCRIPT, FF_DECORATIVE -> fontName = fontNames[MARKER_HELVETICA + italic + bold];
                default -> {
                    fontName = switch (pitch) {
                        case FIXED_PITCH -> fontNames[MARKER_COURIER + italic + bold];
                        default -> fontNames[MARKER_HELVETICA + italic + bold];
                    };
                }
            }
        }
        try {
            font = BaseFont.createFont(fontName, "Cp1252", false);
        } catch (Exception e) {
            throw new ExceptionConverter(e);
        }

        return font;
    }

    /**
     * Gets the styles that the font of {@link #getFont()} does not have itself, so they have to be simulated.
     *
     * @return a combination of {@link Font#BOLD} and {@link Font#ITALIC}, or {@link Font#NORMAL}
     */
    int getSimulatedStyle() {
        getFont();
        return simulatedStyle;
    }

    public float getAngle() {
        return angle;
    }

    public boolean isUnderline() {
        return underline;
    }

    public boolean isStrikeout() {
        return strikeout;
    }

    public float getFontSize(MetaState state) {
        return Math.abs(state.transformY(height) - state.transformY(0)) * Document.wmfFontCorrection;
    }
}
