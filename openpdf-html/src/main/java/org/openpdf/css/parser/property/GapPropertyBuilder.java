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
 * The {@code gap} shorthand: one value for both gaps, or the row gap and then the column gap.
 */
public class GapPropertyBuilder extends AbstractPropertyBuilder {
    private static final CSSName[] ALL = {CSSName.ROW_GAP, CSSName.COLUMN_GAP};

    @Override
    public List<PropertyDeclaration> buildDeclarations(CSSName cssName, List<? extends CSSPrimitiveValue> values,
            Origin origin, boolean important, boolean inheritAllowed) {
        List<PropertyDeclaration> result = checkInheritAll(ALL, values, origin, important, inheritAllowed);
        if (result != null) {
            return result;
        }
        assertFoundUpToValues(cssName, values, 2);

        PropertyValue row = checkGap(this, cssName, (PropertyValue) values.getFirst());
        PropertyValue column = values.size() == 1 ? row : checkGap(this, cssName, (PropertyValue) values.get(1));
        return asList(
                new PropertyDeclaration(CSSName.ROW_GAP, row, important, origin),
                new PropertyDeclaration(CSSName.COLUMN_GAP, column, important, origin));
    }

    /**
     * Checks the value of a gap.
     *
     * @return the value, or a length of zero for {@code normal}
     */
    static PropertyValue checkGap(AbstractPropertyBuilder builder, CSSName cssName, PropertyValue value) {
        if (value.getPrimitiveType() == CSSPrimitiveValue.CSS_IDENT) {
            if (builder.checkIdent(value) != IdentValue.NORMAL) {
                throw new CSSParseException("Value for " + cssName + " must be a length, a percentage or normal", -1);
            }
            return new PropertyValue(CSSPrimitiveValue.CSS_PX, 0f, "0px");
        }
        builder.checkLengthOrPercentType(cssName, value);
        if (value.getFloatValue() < 0.0f) {
            throw new CSSParseException(cssName + " may not be negative", -1);
        }
        return value;
    }
}
