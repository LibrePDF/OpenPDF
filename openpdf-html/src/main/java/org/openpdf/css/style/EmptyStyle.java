/*
 * EmptyStyle.java
 * Copyright (c) 2004, 2005 Torbjoern Gannholm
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
 *
 */
package org.openpdf.css.style;

import java.util.Map;

/**
 * Represents the outer box to be used for evaluating positioning of internal
 * boxes
 *
 * @author Torbjoern Gannholm
 */
public class EmptyStyle extends CalculatedStyle {

    public EmptyStyle() {
    }

    /**
     * Creates a style without properties that has custom properties. A style that is derived from it can refer
     * to them with <code>var()</code>.
     *
     * @param customProperties the values of the custom properties, by name
     */
    public EmptyStyle(Map<String, String> customProperties) {
        super(Map.copyOf(customProperties));
    }
}

