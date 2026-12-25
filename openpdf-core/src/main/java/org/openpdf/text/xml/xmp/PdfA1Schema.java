/*
 * $Id: PdfA1Schema.java 3373 2008-05-12 16:21:24Z xlv $
 *
 * Copyright 2005 by Bruno Lowagie.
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
 * the Initial Developer are Copyright (C) 1999-2005 by Bruno Lowagie.
 * All Rights Reserved.
 * Co-Developer of the code is Paulo Soares. Portions created by the Co-Developer
 * are Copyright (C) 2000-2005 by Paulo Soares. All Rights Reserved.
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
 * of this file under either the MPL or the GNU LIBRARY GENERAL PUBLIC LICENSE
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the MPL as stated above or under the terms of the GNU
 * Library General Public License as published by the Free Software Foundation;
 * either version 2 of the License, or any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU LIBRARY GENERAL PUBLIC LICENSE for more
 * details.
 *
 * If you didn't download this code from the following link, you should check if
 * you aren't using an obsolete version:
 * https://github.com/LibrePDF/OpenPDF
 */

package org.openpdf.text.xml.xmp;

/**
 * An implementation of an XmpSchema.
 */
public class PdfA1Schema extends XmpSchema {

    /**
     * default namespace identifier
     */
    public static final String DEFAULT_XPATH_ID = "pdfaid";
    /**
     * default namespace uri
     */
    public static final String DEFAULT_XPATH_URI = "http://www.aiim.org/pdfa/ns/id/";
    /**
     * Part of ISO 19005: 1, 2, 3 or 4.
     */
    public static final String PART = "pdfaid:part";
    /**
     * Conformance: A, B or U for part 1 to 3, E or F for part 4.
     */
    public static final String CONFORMANCE = "pdfaid:conformance";
    /**
     * Revision, the year of publication of the part, which PDF/A-4 requires: 2020.
     */
    public static final String REV = "pdfaid:rev";
    private static final long serialVersionUID = 5300646133692948168L;

    public PdfA1Schema() {
        super("xmlns:" + DEFAULT_XPATH_ID + "=\"" + DEFAULT_XPATH_URI + "\"");
        addPart("1");
    }

    /**
     * Adds part.
     *
     * @param part part
     */
    public void addPart(String part) {
        setProperty(PART, part);
    }

    /**
     * Adds the conformance.
     *
     * @param conformance conformance
     */
    public void addConformance(String conformance) {
        setProperty(CONFORMANCE, conformance);
    }

    /**
     * Adds the revision, the four digit year of publication of the part, for example 2020 for PDF/A-4.
     *
     * @param rev revision
     */
    public void addRev(String rev) {
        setProperty(REV, rev);
    }
}