/*
 * {{{ header & license
 * Copyright (c) 2026 OpenPDF contributors
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public License
 * as published by the Free Software Foundation; either version 2.1
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA  02111-1307, USA.
 * }}}
 */
package org.openpdf.css.sheet;

import org.openpdf.css.sheet.StylesheetInfo.Origin;

/**
 * The declaration of a custom property, such as <code>--accent: #0a7</code>. Other declarations refer to the
 * custom property with <code>var(--accent)</code>.
 *
 * @param name      the name of the custom property, with its two hyphens. It is case-sensitive.
 * @param value     the value as it is written in the style sheet, without <code>!important</code>
 * @param important whether the declaration has <code>!important</code>
 * @param origin    the origin of the style sheet of the declaration
 */
public record CustomPropertyDeclaration(String name, String value, boolean important, Origin origin) {

    /**
     * Returns the place of the declaration in the cascade, as {@link PropertyDeclaration#getImportanceAndOrigin()}
     * does.
     */
    public int getImportanceAndOrigin() {
        return PropertyDeclaration.importanceAndOrigin(origin, important);
    }

    /**
     * Returns a text that is the same for declarations with the same name and value only.
     */
    public String getFingerprint() {
        return "C" + name.length() + ':' + name + value.length() + ':' + value + ';';
    }
}
