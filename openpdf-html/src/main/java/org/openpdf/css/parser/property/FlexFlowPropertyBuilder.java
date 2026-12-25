/*
 * {{{ header & license
 * Copyright (c) 2007 Wisconsin Court System
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public License
 * as published by the Free Software Foundation; either version 2.1
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * }}}
 */
package org.openpdf.css.parser.property;

import org.openpdf.css.constants.CSSName;
import org.openpdf.css.constants.IdentValue;
import org.openpdf.css.parser.CSSParseException;
import org.openpdf.css.parser.PropertyValue;
import org.openpdf.css.sheet.PropertyDeclaration;
import org.openpdf.css.sheet.StylesheetInfo.Origin;
import org.w3c.dom.css.CSSPrimitiveValue;

import java.util.List;

import static java.util.Arrays.asList;

/**
 * The {@code flex-flow} shorthand: a {@code flex-direction}, a {@code flex-wrap}, or both in any order.
 */
public class FlexFlowPropertyBuilder extends AbstractPropertyBuilder {
    private static final CSSName[] ALL = {CSSName.FLEX_DIRECTION, CSSName.FLEX_WRAP};

    @Override
    public List<PropertyDeclaration> buildDeclarations(CSSName cssName, List<? extends CSSPrimitiveValue> values,
            Origin origin, boolean important, boolean inheritAllowed) {
        List<PropertyDeclaration> result = checkInheritAll(ALL, values, origin, important, inheritAllowed);
        if (result != null) {
            return result;
        }
        assertFoundUpToValues(cssName, values, 2);

        PropertyValue direction = null;
        PropertyValue wrap = null;
        for (CSSPrimitiveValue value : values) {
            checkIdentType(cssName, value);
            IdentValue ident = checkIdent(value);
            boolean isWrap = ident == IdentValue.NOWRAP || ident == IdentValue.WRAP
                    || ident == IdentValue.WRAP_REVERSE;
            boolean isDirection = ident == IdentValue.ROW || ident == IdentValue.ROW_REVERSE
                    || ident == IdentValue.COLUMN || ident == IdentValue.COLUMN_REVERSE;
            if (isWrap && wrap == null) {
                wrap = (PropertyValue) value;
            } else if (isDirection && direction == null) {
                direction = (PropertyValue) value;
            } else {
                throw new CSSParseException("Value " + ident + " is not valid for " + cssName, -1);
            }
        }
        if (direction == null) {
            direction = new PropertyValue(IdentValue.ROW);
        }
        if (wrap == null) {
            wrap = new PropertyValue(IdentValue.NOWRAP);
        }
        return asList(
                new PropertyDeclaration(CSSName.FLEX_DIRECTION, direction, important, origin),
                new PropertyDeclaration(CSSName.FLEX_WRAP, wrap, important, origin));
    }
}
