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
 * The {@code flex} shorthand: {@code none}, {@code auto}, or a {@code flex-grow} with an optional
 * {@code flex-shrink} and an optional {@code flex-basis}, or a {@code flex-basis} alone.
 */
public class FlexPropertyBuilder extends AbstractPropertyBuilder {
    private static final CSSName[] ALL = {CSSName.FLEX_GROW, CSSName.FLEX_SHRINK, CSSName.FLEX_BASIS};

    @Override
    public List<PropertyDeclaration> buildDeclarations(CSSName cssName, List<? extends CSSPrimitiveValue> values,
            Origin origin, boolean important, boolean inheritAllowed) {
        List<PropertyDeclaration> result = checkInheritAll(ALL, values, origin, important, inheritAllowed);
        if (result != null) {
            return result;
        }
        assertFoundUpToValues(cssName, values, 3);

        PropertyValue grow = null;
        PropertyValue shrink = null;
        PropertyValue basis = null;
        for (CSSPrimitiveValue primitive : values) {
            PropertyValue value = (PropertyValue) primitive;
            int type = value.getPrimitiveType();
            if (type == CSSPrimitiveValue.CSS_IDENT) {
                IdentValue ident = checkIdent(value);
                if (ident == IdentValue.NONE && values.size() == 1) {
                    grow = number(0);
                    shrink = number(0);
                    basis = new PropertyValue(IdentValue.AUTO);
                } else if ((ident == IdentValue.AUTO || ident == IdentValue.CONTENT) && basis == null) {
                    basis = value;
                } else {
                    throw new CSSParseException("Value " + ident + " is not valid for " + cssName, -1);
                }
            } else if (type == CSSPrimitiveValue.CSS_NUMBER && grow == null) {
                grow = checkFactor(cssName, value);
            } else if (type == CSSPrimitiveValue.CSS_NUMBER && shrink == null && basis == null) {
                shrink = checkFactor(cssName, value);
            } else if (basis == null) {
                // a length, a percentage, or a zero without a unit after the two numbers
                checkLengthOrPercentType(cssName, value);
                checkFactor(cssName, value);
                basis = value;
            } else {
                throw new CSSParseException("Value " + value.getCssText() + " is not valid for " + cssName, -1);
            }
        }

        if (basis == null) {
            // the basis is zero when the shorthand has numbers only
            basis = new PropertyValue(CSSPrimitiveValue.CSS_PX, 0f, "0px");
        }
        if (grow == null) {
            grow = number(1);
        }
        if (shrink == null) {
            shrink = number(1);
        }
        return asList(
                new PropertyDeclaration(CSSName.FLEX_GROW, grow, important, origin),
                new PropertyDeclaration(CSSName.FLEX_SHRINK, shrink, important, origin),
                new PropertyDeclaration(CSSName.FLEX_BASIS, basis, important, origin));
    }

    private static PropertyValue checkFactor(CSSName cssName, PropertyValue value) {
        if (value.getFloatValue() < 0.0f) {
            throw new CSSParseException(cssName + " may not be negative", -1);
        }
        return value;
    }

    private static PropertyValue number(int value) {
        return new PropertyValue(CSSPrimitiveValue.CSS_NUMBER, value, Integer.toString(value));
    }
}
