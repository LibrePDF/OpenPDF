/*
 * Copyright 2020-2026 Volker Kunert.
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

package org.openpdf.text.pdf;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.font.TextAttribute;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.openpdf.text.DocumentException;
import org.openpdf.text.FontFactory;
import org.openpdf.text.error_messages.MessageLocalization;

/**
 * Provides font loading for GlyphLayoutManager
 */
public class GlyphLayoutFontManager {

    private final Map<BaseFont, Font> awtFontMap = new HashMap<>();
    private FontOptions defaultFontOptions = new FontOptions();
    private FontCaching fontCaching = FontCaching.DEFAULT;

    /**
     * Creates a byte array from an input stream
     *
     * @param inputStream the input stream
     * @return a byte array
     * @throws IOException if input stream can not be read
     */
    protected static byte[] createByteArray(InputStream inputStream) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        int count;
        byte[] buffer = new byte[8192];
        while ((count = inputStream.read(buffer)) > 0) {
            outputStream.write(buffer, 0, count);
        }
        return outputStream.toByteArray();
    }

    /**
     * Set font caching
     *
     * @param fontCaching Strategy for font caching: DEFAULT, ON or OFF
     * @return this GlyphLayoutFontManager
     */
    public GlyphLayoutFontManager setFontCaching(FontCaching fontCaching) {
        this.fontCaching = fontCaching;
        return this;
    }

    /**
     * Checks if the baseFont is loaded and supported
     *
     * @param baseFont BaseFont
     * @return true if the baseFont is supported
     * @throws UnsupportedOperationException if the font has not been loaded with GlyphLayoutManager.loadFont
     */
    public boolean supportsFont(BaseFont baseFont) {
        boolean isSupported = awtFontMap.get(baseFont) != null;
        if (!isSupported) {
            throw new UnsupportedOperationException(
                    "Font " + baseFont.getPostscriptFontName()
                            + " has not been loaded"
                            + " with GlyphLayoutManager.loadFont(...)");
        }
        return true;
    }

    /**
     * Returns the AWT font for the given baseFont
     *
     * @param baseFont base font
     * @param fontSize size of the font
     * @return the AWT-Font for the given baseFont
     */
    public Font getAwtFont(BaseFont baseFont, float fontSize) {
        return awtFontMap.get(baseFont).deriveFont(fontSize);
    }

    /**
     * Returns the AWT font for the given baseFont
     * Used for testing
     *
     * @param baseFont base font
     * @return the AWT-Font for the given baseFont
     */
    public Font getAwtFont(BaseFont baseFont) {
        return awtFontMap.get(baseFont);
    }

    /**
     * Loads OpenPdf font and AWT font from path with alias Sets textAttributes for AWT font
     *
     * @param inputStream inputStream or font
     * @param fontSize    font size
     * @return Loaded OpenPdf font
     * @throws FontLoadException if the font can not be loaded
     */
    public org.openpdf.text.Font loadFont(String name, InputStream inputStream, float fontSize)
            throws FontLoadException {
        return loadFont(name, inputStream, fontSize, null);
    }

    /**
     * Loads OpenPdf font and AWT font from path with alias Sets textAttributes for AWT font
     *
     * @param inputStream inputStream or font
     * @param fontSize    font size
     * @param fontOptions Options for the AWT-font
     * @return Loaded OpenPdf font
     * @throws FontLoadException if the font can not be loaded
     */
    public org.openpdf.text.Font loadFont(String name, InputStream inputStream, float fontSize,
            FontOptions fontOptions) throws FontLoadException {

        Objects.requireNonNull(inputStream, "inputStream is null for " + name);

        if (!(name.toLowerCase().endsWith(".ttf")
                || name.toLowerCase().endsWith(".otf")
                || name.toLowerCase().contains(".ttc,"))) {
            throw new FontLoadException("Name has to end with '.ttf', 'otf', or '.ttc,[number]'. name=" + name);
        }

        org.openpdf.text.Font openPdfFont = null;
        Map<TextAttribute, Object> textAttributes = getTextAttributes(fontOptions);
        boolean caching = isCaching(fontOptions);

        // See AdvanceTypographyTest
        // Load font from inputStream
        byte[] fontBytes = null;
        try {
            fontBytes = createByteArray(inputStream);
        } catch (IOException e) {
            throw new FontLoadException("Inputstream can not be read. Name=" + name, e);
        }

        BaseFont baseFont = null;
        try {
            baseFont = BaseFont.createFont(name, BaseFont.IDENTITY_H,
                    BaseFont.EMBEDDED, caching, fontBytes, null, false, false);
        } catch (DocumentException | IOException e) {
            throw new FontLoadException("Exception loading baseFont from inputStream for " + name, e);
        }

        openPdfFont = new org.openpdf.text.Font(baseFont, fontSize);

        if (!(baseFont instanceof TrueTypeFontUnicode)) {
            throw new FontLoadException("Only OpenType/TrueTypeFonts are allowed. Font=" + name);
        }
        if (awtFontMap.get(baseFont) == null) {
            InputStream inputStream2 = new ByteArrayInputStream(fontBytes);
            try {
                loadAwtFontFromInputStream(textAttributes, inputStream2, baseFont);
            } catch (IOException | FontFormatException e) {
                throw new FontLoadException("Exception loading AWT font from inputStream for " + name, e);
            }
        }
        return openPdfFont;
    }

    /**
     * Loads OpenPdf font and AWT font from the given path with alias
     *
     * @param path     Path of font file
     * @param fontSize font size
     * @return Loaded OpenPdf font
     * @throws FontLoadException if the font can not be loaded
     */
    public org.openpdf.text.Font loadFont(String path, float fontSize) throws FontLoadException {
        return loadFont(path, fontSize, null);

    }

    /**
     * Loads OpenPdf font and AWT font from path with alias Sets textAttributes for AWT font
     *
     * @param path        Path of font file
     * @param fontSize    font size
     * @param fontOptions Options for the AWT-font
     * @return Loaded OpenPdf font
     * @throws FontLoadException if the font can not be loaded
     */
    public org.openpdf.text.Font loadFont(String path, float fontSize, FontOptions fontOptions)
            throws FontLoadException {
        org.openpdf.text.Font openPdfFont = null;
        Map<TextAttribute, Object> textAttributes = getTextAttributes(fontOptions);
        try {
            FontFactory.register(path, null);
            boolean caching = isCaching(fontOptions);
            openPdfFont = FontFactory.getFont(path, BaseFont.IDENTITY_H, true, fontSize,
                    org.openpdf.text.Font.UNDEFINED,
                    null, caching);
        } catch (Exception e) {
            throw new FontLoadException("Error loading OpenPdf font. Path=" + path, e);
        }
        BaseFont baseFont = openPdfFont.getBaseFont();
        if (!(baseFont instanceof TrueTypeFontUnicode)) {
            throw new FontLoadException("Only OpenType/TrueTypeFonts are allowed. Path=" + path);
        }
        loadAwtFont(openPdfFont, path, textAttributes);
        return openPdfFont;
    }

    /**
     * Set default font options for all AWT-fonts loaded by this class
     *
     * @param fontOptions font options
     * @return this GlyphLayoutFontManager
     */
    public GlyphLayoutFontManager setDefaultFontOptions(FontOptions fontOptions) {
        defaultFontOptions = fontOptions;
        return this;
    }

    protected boolean isCaching(FontOptions fontOptions) {
        // cached has to be set to 'false', to allow different text attributes for instances of one font
        return switch (fontCaching) {
            case DEFAULT -> fontOptions == null && defaultFontOptions.getTextAttributes().isEmpty();
            case ON -> true;
            case OFF -> false;
        };
    }

    protected Map<TextAttribute, Object> getTextAttributes(FontOptions fontOptions) {
        Map<TextAttribute, Object> textAttributes = new HashMap<>(defaultFontOptions.getTextAttributes());
        if (fontOptions != null) {
            textAttributes.putAll(fontOptions.getTextAttributes());
        }
        return textAttributes;
    }

    protected InputStream getInputStream(String filename) throws FontLoadException {
        // getting the inputStream is adapted from org.openpdf.text.pdf.RandomAccessFileOrArray
        InputStream inputStream = null;
        Exception exception = null;

        try {
            File file = new File(filename);
            if (!file.exists() && FontFactory.isRegistered(filename)) {
                String fontPath = (String) FontFactory.getFontImp().getFontPath(filename);
                file = new File(fontPath);
            }
            if (file.canRead()) {
                inputStream = Files.newInputStream(file.toPath());
            } else if ("-".equals(filename)) {
                inputStream = System.in;
            } else {
                inputStream = BaseFont.getResourceStream(filename);
            }
        } catch (IOException e) {
            exception = e;
        }
        if (inputStream == null) {
            throw new FontLoadException(
                    MessageLocalization.getComposedMessage("1.not.found.as.file.or.resource", filename), exception);
        }
        return inputStream;
    }

    /**
     * Loads the AWT font needed for layout using given text attributes
     * <p>
     * If baseFont is not instanceof TrueTypeFontUnicode *no* font is loaded.
     *
     * @param openPdfFont    OpenPdf  font
     * @param filename       of the font file
     * @param textAttributes test attributes of the font
     * @throws FontLoadException if font can not be loaded
     */
    protected void loadAwtFont(org.openpdf.text.Font openPdfFont, String filename,
            Map<TextAttribute, Object> textAttributes) throws FontLoadException {

        BaseFont baseFont = openPdfFont.getBaseFont();

        if (awtFontMap.get(baseFont) != null) {
            return;
        }
        if (!(baseFont instanceof TrueTypeFontUnicode)) {
            throw new IllegalArgumentException("Only OpenType/TrueTypeFonts are allowed. Path=" + filename);
        }
        Font awtFont = awtFontMap.get(baseFont);
        if (awtFont == null) {
            try (InputStream inputStream = getInputStream(filename)) {
                loadAwtFontFromInputStream(textAttributes, inputStream, baseFont);
            } catch (IOException | FontFormatException e) {
                throw new FontLoadException("Exception loading AWT font from " + filename, e);
            }
        }
    }

    /**
     * Create a key for the font
     *
     * @param fontBytes bytes of font
     * @return key for cache
     * <p>
     * Created with Copilot
     */
    protected static String fontKey(byte[] fontBytes) {
        byte[] digest = null;
        final String algorithm = "SHA-256";
        try {
            digest = MessageDigest.getInstance(algorithm).digest(fontBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(algorithm + "not available", e);
        }
        StringBuilder key = new StringBuilder(digest.length * 2);

        for (byte b : digest) {
            key.append(String.format("%02x", b & 0xff));
        }
        return key.toString();
    }

    /**
     * Creates an AWT font from an input stream
     *
     * @param textAttributes text attributes
     * @param inputStream    input stream
     * @param baseFont       base font
     * @throws IOException         if an IO error occurs
     * @throws FontFormatException if the font format is wrong
     */
    protected void loadAwtFontFromInputStream(Map<TextAttribute, Object> textAttributes, InputStream inputStream,
            BaseFont baseFont) throws FontFormatException, IOException {

        byte[] fontBytes = inputStream.readAllBytes();
        try (ByteArrayInputStream bais = new ByteArrayInputStream(fontBytes)) {
            String key = fontKey(fontBytes);
            Font derivedAwtFont = getOrCreateAwtFont(textAttributes, bais, key);
            awtFontMap.put(baseFont, derivedAwtFont);
        }
    }

    /**
     * Returns a string for attributes, usable as key
     *
     * @return string for attributes Created with GitHub Copilot
     */
    public String getAttributeString(Map<TextAttribute, Object> textAttributes) {
        Objects.requireNonNull(textAttributes);
        return textAttributes.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getKey().toString()))
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("-", "-", "-"));
    }


    /**
     * Get AWT font from cache or create a new font object, and put this into the cache
     *
     * @param inputStream    input stream of the font
     * @param key            key for cache
     * @param textAttributes options for the font, like ligature or kerning
     * @return AWT font
     * @throws IOException         if an i/o error occurs
     * @throws FontFormatException if the font format is wrong
     */
    protected Font getOrCreateAwtFont(Map<TextAttribute, Object> textAttributes, InputStream inputStream, String key)
            throws IOException, FontFormatException {
        AwtFontCache awtFontCache = AwtFontCache.getInstance();
        boolean fontHasAttributes = textAttributes != null && !textAttributes.isEmpty();
        String keyWithAttributes = fontHasAttributes ?
                key + "-" + getAttributeString(textAttributes) :
                key;

        synchronized (awtFontCache) {
            // first lookup with attributes
            Font awtFont = awtFontCache.get(keyWithAttributes);
            if (awtFont == null) {
                // second lookup without attributes, if there are any attributes
                if (fontHasAttributes) {
                    awtFont = awtFontCache.get(key);
                }
                // not found, has to be created
                if (awtFont == null) {
                    awtFont = Font.createFont(Font.TRUETYPE_FONT, inputStream);
                    awtFontCache.put(key, awtFont);
                }
                if (fontHasAttributes) {
                    // if there are attributes, we derive the font and put the derived font also into the cache
                    awtFont = awtFont.deriveFont(textAttributes);
                    awtFontCache.put(keyWithAttributes, awtFont);
                }
            }
            return awtFont;
        }
    }

    /**
     * Enum to control font caching
     */
    public enum FontCaching {
        DEFAULT,
        ON,
        OFF
    }

    /**
     * FontLoadException
     */
    public static class FontLoadException extends Exception {

        public FontLoadException(String s, Exception e) {
            super(s, e);
        }

        public FontLoadException(String s) {
            super(s);
        }


        @Override
        public String toString() {
            return super.toString() + (getCause() == null ? "" : "\n    Cause: " + getCause().toString());
        }
    }

    /**
     * Specify Options for an AWT font
     */
    public static class FontOptions {

        private final Map<TextAttribute, Object> textAttributes = new HashMap<>();

        public Map<TextAttribute, Object> getTextAttributes() {
            // always return an unmodifiableMap, so that internal state can not be changed
            // by changing the returned map
            return Collections.unmodifiableMap(textAttributes);
        }

        public FontOptions setKerningOn() {
            textAttributes.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
            return this;
        }

        public FontOptions setLigaturesOn() {
            textAttributes.put(TextAttribute.LIGATURES, TextAttribute.LIGATURES_ON);
            return this;
        }

        public FontOptions setRunDirectionLtr() {
            textAttributes.put(TextAttribute.RUN_DIRECTION, TextAttribute.RUN_DIRECTION_LTR);
            return this;
        }

        public FontOptions setRunDirectionRtl() {
            textAttributes.put(TextAttribute.RUN_DIRECTION, TextAttribute.RUN_DIRECTION_RTL);
            return this;
        }
    }
}
