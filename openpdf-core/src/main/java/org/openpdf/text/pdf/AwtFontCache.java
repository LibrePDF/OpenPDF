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

package org.openpdf.text.pdf;

import java.awt.Font;
import java.lang.ref.SoftReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Font cache for AWT fonts
 * <p>
 * java.awt.Font.createFont() creates a temporary file for each call. These files are not
 * purged, as long as the JVM is running. For long-running processes it is important to
 * limit the number of these files. This can be achieved with this cache.
 * <p>
 * see also org.apache.pdfbox.glyphlayout.awt.AwtFontCache
 * @author Volker Kunert
 */
public class AwtFontCache
{
    private static final AwtFontCache awtFontCache = new AwtFontCache();
    private final Map<String, SoftReference<Font>> cache = new ConcurrentHashMap<>();

    /**
     * Forbid construction
     */
    private AwtFontCache()
    {
    }

    /**
     * Get the cache instance
     *
     * @return the instance of the cache
     */
    public static AwtFontCache getInstance()
    {
        return awtFontCache;
    }

    /**
     * Insert a font into the cache
     */
    public void put(String key, Font font)
    {
        cache.put(key, new SoftReference<>(font));
    }

    /**
     * Get a font from the cache
     * @return the font or null
     */
    public Font get(String key)
    {
        SoftReference<Font> reference = cache.get(key);
        return reference != null ? reference.get() : null;
    }
}
