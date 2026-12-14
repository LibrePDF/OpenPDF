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

import org.jspecify.annotations.Nullable;
import org.openpdf.css.constants.CSSName;
import org.openpdf.css.constants.IdentValue;
import org.openpdf.css.parser.CSSParseException;
import org.openpdf.css.parser.CSSParser;
import org.openpdf.css.parser.CustomProperties;
import org.openpdf.css.parser.PropertyValue;
import org.openpdf.css.sheet.StylesheetInfo.Origin;
import org.openpdf.util.XRLog;
import org.w3c.dom.css.CSSPrimitiveValue;

import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * A declaration whose value refers to a custom property with <code>var()</code>, such as
 * <code>color: var(--accent)</code>. Its value is not known before the custom properties of the element are:
 * {@link #resolve(Map)} gives the declarations for an element. Until then {@link #getValue()} is the text of the
 * value, as a string.
 *
 * <p>The property may be a shorthand property, such as <code>margin</code>. The declaration then stands for the
 * declarations of all the properties of the shorthand.
 */
public final class PendingDeclaration extends PropertyDeclaration {
    private final String text;
    @Nullable
    private final String uri;
    private final boolean cmykColors;

    /**
     * Creates a declaration that waits for the custom properties of an element.
     *
     * @param cssName    the property, which may be a shorthand property
     * @param text       the value as it is written in the style sheet, without <code>!important</code>
     * @param important  whether the declaration has <code>!important</code>
     * @param origin     the origin of the style sheet of the declaration
     * @param uri        the URI of the style sheet, for the messages about the declaration
     * @param cmykColors whether the value may have a <code>cmyk()</code> color
     */
    public PendingDeclaration(CSSName cssName, String text, boolean important, Origin origin,
            @Nullable String uri, boolean cmykColors) {
        super(cssName, new PropertyValue(CSSPrimitiveValue.CSS_STRING, text, text), important, origin);
        this.text = text;
        this.uri = uri;
        this.cmykColors = cmykColors;
    }

    /**
     * Returns the declarations that this declaration is for an element with the given custom properties.
     *
     * @param customProperties the values of the custom properties of the element, by name
     * @return the declarations, or null if a custom property of the value has no value, or if the value is not
     *         valid for the property with the custom properties in it. The properties of
     *         {@link #getProperties()} then have the value they have without any declaration.
     */
    @Nullable
    public List<PropertyDeclaration> resolve(Map<String, String> customProperties) {
        String value = CustomProperties.substitute(text, customProperties);
        if (value == null) {
            XRLog.cssParse(Level.WARNING, "(" + uri + ") A custom property of the value " + text + " of "
                    + getCSSName() + " has no value. Ignoring declaration.");
            return null;
        }
        CSSParser parser = new CSSParser((source, message) ->
                XRLog.cssParse(Level.WARNING, "(" + source + ") " + message));
        parser.setSupportCMYKColors(cmykColors);
        return parser.parseDeclarationValue(getCSSName(), value, getOrigin(), isImportant(), uri);
    }

    /**
     * Returns the properties that the declaration sets: the property itself, or the properties of a shorthand
     * property.
     */
    public List<CSSName> getProperties() {
        try {
            // a shorthand property gives the keyword inherit to all of its properties
            List<CSSName> properties = CSSName.getPropertyBuilder(getCSSName())
                    .buildDeclarations(getCSSName(), List.of(new PropertyValue(IdentValue.INHERIT)), getOrigin(),
                            false, true)
                    .stream()
                    .map(PropertyDeclaration::getCSSName)
                    .toList();
            return properties.isEmpty() ? List.of(getCSSName()) : properties;
        } catch (CSSParseException e) {
            // a property that is not a shorthand property and does not know the keyword
            return List.of(getCSSName());
        }
    }

    /**
     * Returns a text that is the same only for declarations that are the same declarations for an element.
     */
    @Override
    public String getFingerprint() {
        return (cmykColors ? "W" : "V") + getCSSName().FS_ID + ':' + text.length() + ':' + text + ';';
    }
}
