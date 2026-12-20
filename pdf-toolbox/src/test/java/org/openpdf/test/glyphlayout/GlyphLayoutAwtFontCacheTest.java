/*
 * Copyright 2026 Volker Kunert.
 *
 * The contents of this file are subject to the Mozilla Public License Version 1.1
 * (the "License"); you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.mozilla.org/MPL/
 *
 * Software distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTY OF ANY KIND, either express or implied. See the License
 * for the specific language governing rights and limitations under the License.
 *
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

package org.openpdf.test.glyphlayout;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.GlyphLayoutFontManager;
import org.openpdf.text.pdf.GlyphLayoutFontManager.FontLoadException;

/**
 * Test of caching. Without caching every creation of an awt.Font object creates a temporary file, temp space is filling
 * up for long-running programs.
 * <p>
 * With caching, only one awt.Font is created for a font and the font attributes, only few temp files are needed.
 *
 * @author Volker Kunert
 */
class GlyphLayoutAwtFontCacheTest {

    /**
     * The test checks, that loading the same font results in the same font object, and Font.createFont is called only
     * once.
     *
     * @throws IOException
     * @throws FontFormatException
     */
    @Test
    void testCachingSameFont() throws IOException, FontFormatException, FontLoadException {
        final int n = 2;
        Font[] awtFonts = new Font[n];
        for (int i = 0; i < n; i++) {
            GlyphLayoutFontManager fontManager = new GlyphLayoutFontManager();
            String fontDir = "/org/openpdf/examples/fonts/noto/";
            String fontName = "NotoSerif-Regular.ttf";
            String fontPath = fontDir + fontName;
            float fontSize = 12.0f;

            try (InputStream fontStream = GlyphLayoutAwtFontCacheTest.class.getResourceAsStream(fontPath)) {
                org.openpdf.text.Font font = fontManager.loadFont(fontName, fontStream, fontSize);
                awtFonts[i] = fontManager.getAwtFont(font.getBaseFont());
            }
        }
        assertSame(awtFonts[0], awtFonts[1], "Equal fonts are not identical, cache is not working");
    }

    /**
     * The test checks, that loading the same font results in the same font object, and Font.createFont is called only
     * once.
     *
     * @throws IOException
     * @throws FontFormatException
     */
    @Test
    void testCachingDifferentFont() throws IOException, FontFormatException, FontLoadException {
        String fontDir = "/org/openpdf/examples/fonts/noto/";
        float fontSize = 12.0f;

        final int n = 4;
        String[] fontPaths = new String[]{
                fontDir + "NotoSansArabic-Regular.ttf",
                fontDir + "NotoSerif-Regular.ttf"};

        Font[] awtFonts = new Font[n];
        for (int i = 0; i < n; i++) {
            GlyphLayoutFontManager fontManager = new GlyphLayoutFontManager();
            try (InputStream fontStream = GlyphLayoutAwtFontCacheTest.class.getResourceAsStream(fontPaths[i % 2])) {
                org.openpdf.text.Font font = fontManager.loadFont(fontPaths[i % 2], fontStream, fontSize);
                awtFonts[i] = fontManager.getAwtFont(font.getBaseFont());
            }
        }
        assertNotSame(awtFonts[0], awtFonts[1], "Different fonts are identical, cache is not working");
        assertSame(awtFonts[0], awtFonts[2], "Equal fonts (0,2) are not identical, cache is not working");
        assertSame(awtFonts[1], awtFonts[3], "Equal fonts (1,3) are not identical, cache is not working");
    }

    /**
     * The test checks, that loading the same font with tha same options results in the same font object, and
     * Font.createFont is called only once. Different Options result in different font objects
     *
     * @throws IOException
     * @throws FontFormatException
     */
    @Test
    void testCachingDifferentOptions() throws IOException, FontFormatException, FontLoadException {
        String fontDir = "/org/openpdf/examples/fonts/noto/";
        String fontName = "NotoSerif-Regular.ttf";
        String fontPath = fontDir + fontName;
        float fontSize = 12.0f;

        GlyphLayoutFontManager.FontOptions[] fontOptions = new GlyphLayoutFontManager.FontOptions[]
                {
                        new GlyphLayoutFontManager.FontOptions(),
                        new GlyphLayoutFontManager.FontOptions(),
                        new GlyphLayoutFontManager.FontOptions().setLigaturesOn(),
                        new GlyphLayoutFontManager.FontOptions().setLigaturesOn(),
                        new GlyphLayoutFontManager.FontOptions().setKerningOn(),
                        new GlyphLayoutFontManager.FontOptions().setKerningOn(),
                        new GlyphLayoutFontManager.FontOptions().setLigaturesOn().setKerningOn(),
                        new GlyphLayoutFontManager.FontOptions().setLigaturesOn().setKerningOn()
                };
        int n = fontOptions.length;

        Font[] awtFonts = new Font[fontOptions.length];
        for (int i = 0; i < n; i++) {
            GlyphLayoutFontManager fontManager = new GlyphLayoutFontManager();

            try (InputStream fontStream = GlyphLayoutAwtFontCacheTest.class.getResourceAsStream(fontPath)) {
                org.openpdf.text.Font font = fontManager.loadFont(fontName, fontStream, fontSize, fontOptions[i]);
                awtFonts[i] = fontManager.getAwtFont(font.getBaseFont());
            }
            if (i > 0) {
                if (i % 2 == 1) {
                    assertSame(awtFonts[i - 1], awtFonts[i], "Equal fonts are not identical, cache is not working");
                } else {
                    assertNotSame(awtFonts[i - 1], awtFonts[i], "Different fonts are identical, cache is not working");
                }
            }
        }
    }
}
