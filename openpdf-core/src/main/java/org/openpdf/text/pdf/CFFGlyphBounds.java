package org.openpdf.text.pdf;

/**
 * Calculates the bounding boxes of the glyphs of a CFF font, which has no table with them as a TrueType font has. The
 * Type 2 charstring of a glyph is interpreted for it.
 * <p>
 * The font is untrusted input: a glyph whose charstring is damaged, or that uses the arithmetic operators, which fonts
 * do not use in practice, has no bounding box.
 */
final class CFFGlyphBounds {

    private static final int MAX_STACK = 513;
    private static final int MAX_SUBR_DEPTH = 10;
    private static final int MAX_OPERATORS = 200_000;
    private static final int[] NO_INDEX = new int[0];

    private final byte[] data;
    private int[] charStrings = NO_INDEX;
    private int[] globalSubrs = NO_INDEX;
    /** The local subroutines of the font, or of every font dict of a CID-keyed font. */
    private int[][] localSubrs = {NO_INDEX};
    private int fdSelect = -1;
    private boolean type2 = true;

    private final double[] stack = new double[MAX_STACK];
    private int stackSize;
    private int[] subrs;
    private int stems;
    private int operators;
    private boolean ended;
    private double x;
    private double y;
    private boolean hasContour;
    private double minX;
    private double minY;
    private double maxX;
    private double maxY;

    /**
     * Reads the structure of the first font of a CFF table.
     *
     * @param cff the CFF table
     */
    CFFGlyphBounds(byte[] cff) {
        data = cff;
        try {
            readFont();
        } catch (RuntimeException e) {
            charStrings = NO_INDEX;
        }
    }

    /**
     * Returns the bounding box of the contours of a glyph.
     *
     * @param glyph the glyph index
     * @return the box as [llx, lly, urx, ury] in the units of the glyph coordinates, or {@code null} if the glyph has
     * no contours or its charstring cannot be read
     */
    synchronized double[] getBounds(int glyph) {
        if (!type2 || glyph < 0 || glyph >= charStrings.length - 1) {
            return null;
        }
        try {
            subrs = localSubrs[fontDict(glyph)];
            stackSize = 0;
            stems = 0;
            operators = 0;
            ended = false;
            x = 0;
            y = 0;
            hasContour = false;
            run(charStrings[glyph], charStrings[glyph + 1], 0);
        } catch (RuntimeException e) {
            return null;
        }
        return hasContour ? new double[]{minX, minY, maxX, maxY} : null;
    }

    private void readFont() {
        int nameIndex = u8(2);
        int topDictIndex = indexEnd(index(nameIndex), nameIndex);
        int[] topDicts = index(topDictIndex);
        int stringIndex = indexEnd(topDicts, topDictIndex);
        int globalSubrIndex = indexEnd(index(stringIndex), stringIndex);
        globalSubrs = index(globalSubrIndex);
        if (topDicts.length < 2) {
            return;
        }
        int charStringsOffset = -1;
        int fdArray = -1;
        int[] privateDict = null;
        DictReader dict = new DictReader(topDicts[0], topDicts[1]);
        while (dict.next()) {
            switch (dict.operator) {
                case 17 -> charStringsOffset = dict.operand(0);
                case 18 -> privateDict = new int[]{dict.operand(0), dict.operand(1)};
                case 0x0c06 -> type2 = dict.operand(0) == 2;
                case 0x0c24 -> fdArray = dict.operand(0);
                case 0x0c25 -> fdSelect = dict.operand(0);
                default -> {
                    // not needed for the outlines
                }
            }
        }
        if (charStringsOffset < 0) {
            return;
        }
        if (fdArray >= 0) {
            int[] fontDicts = index(fdArray);
            localSubrs = new int[Math.max(fontDicts.length - 1, 0)][];
            for (int k = 0; k < localSubrs.length; ++k) {
                int[] fdPrivate = null;
                DictReader fontDict = new DictReader(fontDicts[k], fontDicts[k + 1]);
                while (fontDict.next()) {
                    if (fontDict.operator == 18) {
                        fdPrivate = new int[]{fontDict.operand(0), fontDict.operand(1)};
                    }
                }
                localSubrs[k] = localSubrs(fdPrivate);
            }
        } else {
            localSubrs = new int[][]{localSubrs(privateDict)};
        }
        charStrings = index(charStringsOffset);
    }

    /**
     * Reads the local subroutines of a private dict.
     *
     * @param privateDict the size and the offset of the private dict, or {@code null}
     */
    private int[] localSubrs(int[] privateDict) {
        if (privateDict == null || privateDict[0] < 0 || privateDict[1] < 0
                || privateDict[1] > data.length - privateDict[0]) {
            return NO_INDEX;
        }
        int[] offsets = NO_INDEX;
        DictReader dict = new DictReader(privateDict[1], privateDict[1] + privateDict[0]);
        while (dict.next()) {
            if (dict.operator == 19) {
                offsets = index(privateDict[1] + dict.operand(0));
            }
        }
        return offsets;
    }

    /**
     * Returns the font dict of a glyph of a CID-keyed font, and 0 for another font.
     */
    private int fontDict(int glyph) {
        if (fdSelect < 0 || localSubrs.length == 1) {
            return 0;
        }
        int format = u8(fdSelect);
        if (format == 0) {
            return u8(fdSelect + 1 + glyph);
        }
        if (format != 3) {
            throw new IllegalArgumentException("Unknown FDSelect format");
        }
        int ranges = u16(fdSelect + 1);
        int low = 0;
        int high = ranges - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (u16(fdSelect + 3 + middle * 3) <= glyph) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return u8(fdSelect + 5 + low * 3);
    }

    /**
     * Reads the offsets of the objects of an INDEX.
     *
     * @param offset the offset of the INDEX
     * @return the absolute offsets of the objects, with the end of the last object as the last element
     */
    private int[] index(int offset) {
        int count = u16(offset);
        if (count == 0) {
            return NO_INDEX;
        }
        int offSize = u8(offset + 2);
        if (offSize < 1 || offSize > 4) {
            throw new IllegalArgumentException("Invalid offset size");
        }
        int base = offset + 2 + (count + 1) * offSize;
        int[] offsets = new int[count + 1];
        int position = offset + 3;
        for (int k = 0; k <= count; ++k) {
            int value = 0;
            for (int b = 0; b < offSize; ++b) {
                value = (value << 8) | u8(position++);
            }
            offsets[k] = base + value;
            if (value < 1 || offsets[k] > data.length || (k > 0 && offsets[k] < offsets[k - 1])) {
                throw new IllegalArgumentException("Invalid offset in INDEX");
            }
        }
        return offsets;
    }

    /**
     * Returns the offset behind an INDEX.
     */
    private int indexEnd(int[] offsets, int indexOffset) {
        return offsets.length == 0 ? indexOffset + 2 : offsets[offsets.length - 1];
    }

    private int u8(int offset) {
        return data[offset] & 0xff;
    }

    private int u16(int offset) {
        return u8(offset) << 8 | u8(offset + 1);
    }

    private void run(int start, int end, int depth) {
        int position = start;
        while (position < end && !ended) {
            int b0 = u8(position++);
            if (b0 == 28) {
                push((short) u16(position));
                position += 2;
            } else if (b0 >= 32 && b0 <= 246) {
                push(b0 - 139);
            } else if (b0 >= 247 && b0 <= 250) {
                push((b0 - 247) * 256 + u8(position++) + 108);
            } else if (b0 >= 251 && b0 <= 254) {
                push(-(b0 - 251) * 256 - u8(position++) - 108);
            } else if (b0 == 255) {
                push((u16(position) << 16 | u16(position + 2)) / 65536.0);
                position += 4;
            } else {
                if (++operators > MAX_OPERATORS) {
                    throw new IllegalArgumentException("Charstring too long");
                }
                position = operator(b0, position, depth);
            }
        }
    }

    /**
     * Executes an operator.
     *
     * @return the position behind the operator and its data
     */
    private int operator(int operator, int position, int depth) {
        switch (operator) {
            case 1, 3, 18, 23 -> {
                stems += stackSize / 2;
                stackSize = 0;
            }
            case 19, 20 -> {
                stems += stackSize / 2;
                stackSize = 0;
                return position + (stems + 7) / 8;
            }
            case 21 -> {
                require(2);
                x += stack[stackSize - 2];
                y += stack[stackSize - 1];
                stackSize = 0;
            }
            case 22 -> {
                require(1);
                x += stack[stackSize - 1];
                stackSize = 0;
            }
            case 4 -> {
                require(1);
                y += stack[stackSize - 1];
                stackSize = 0;
            }
            case 5 -> {
                for (int k = 0; k + 2 <= stackSize; k += 2) {
                    line(stack[k], stack[k + 1]);
                }
                stackSize = 0;
            }
            case 6, 7 -> {
                boolean horizontal = operator == 6;
                for (int k = 0; k < stackSize; ++k) {
                    line(horizontal ? stack[k] : 0, horizontal ? 0 : stack[k]);
                    horizontal = !horizontal;
                }
                stackSize = 0;
            }
            case 8 -> {
                for (int k = 0; k + 6 <= stackSize; k += 6) {
                    curve(stack[k], stack[k + 1], stack[k + 2], stack[k + 3], stack[k + 4], stack[k + 5]);
                }
                stackSize = 0;
            }
            case 24 -> {
                int k = 0;
                for (; k + 8 <= stackSize; k += 6) {
                    curve(stack[k], stack[k + 1], stack[k + 2], stack[k + 3], stack[k + 4], stack[k + 5]);
                }
                if (k + 2 <= stackSize) {
                    line(stack[k], stack[k + 1]);
                }
                stackSize = 0;
            }
            case 25 -> {
                int k = 0;
                for (; k + 8 <= stackSize; k += 2) {
                    line(stack[k], stack[k + 1]);
                }
                if (k + 6 <= stackSize) {
                    curve(stack[k], stack[k + 1], stack[k + 2], stack[k + 3], stack[k + 4], stack[k + 5]);
                }
                stackSize = 0;
            }
            case 26 -> {
                int k = stackSize % 4 == 1 ? 1 : 0;
                double dx1 = k == 1 ? stack[0] : 0;
                for (; k + 4 <= stackSize; k += 4) {
                    curve(dx1, stack[k], stack[k + 1], stack[k + 2], 0, stack[k + 3]);
                    dx1 = 0;
                }
                stackSize = 0;
            }
            case 27 -> {
                int k = stackSize % 4 == 1 ? 1 : 0;
                double dy1 = k == 1 ? stack[0] : 0;
                for (; k + 4 <= stackSize; k += 4) {
                    curve(stack[k], dy1, stack[k + 1], stack[k + 2], stack[k + 3], 0);
                    dy1 = 0;
                }
                stackSize = 0;
            }
            case 30, 31 -> {
                boolean horizontal = operator == 31;
                for (int k = 0; k + 4 <= stackSize; k += 4) {
                    double last = stackSize - k == 5 ? stack[k + 4] : 0;
                    if (horizontal) {
                        curve(stack[k], 0, stack[k + 1], stack[k + 2], last, stack[k + 3]);
                    } else {
                        curve(0, stack[k], stack[k + 1], stack[k + 2], stack[k + 3], last);
                    }
                    horizontal = !horizontal;
                }
                stackSize = 0;
            }
            case 10, 29 -> {
                require(1);
                int[] offsets = operator == 10 ? subrs : globalSubrs;
                int count = offsets.length - 1;
                int bias = count < 1240 ? 107 : count < 33900 ? 1131 : 32768;
                int subr = (int) stack[--stackSize] + bias;
                if (subr < 0 || subr >= count || depth >= MAX_SUBR_DEPTH) {
                    throw new IllegalArgumentException("Invalid subroutine call");
                }
                run(offsets[subr], offsets[subr + 1], depth + 1);
            }
            case 11 -> {
                return Integer.MAX_VALUE;
            }
            case 14 -> ended = true;
            case 12 -> {
                flex(u8(position));
                return position + 1;
            }
            default -> throw new IllegalArgumentException("Unknown operator");
        }
        return position;
    }

    private void flex(int operator) {
        double startX = x;
        double startY = y;
        switch (operator) {
            case 34 -> {
                require(7);
                curve(stack[0], 0, stack[1], stack[2], stack[3], 0);
                curve(stack[4], 0, stack[5], startY - y, stack[6], 0);
            }
            case 35 -> {
                require(12);
                curve(stack[0], stack[1], stack[2], stack[3], stack[4], stack[5]);
                curve(stack[6], stack[7], stack[8], stack[9], stack[10], stack[11]);
            }
            case 36 -> {
                require(9);
                curve(stack[0], stack[1], stack[2], stack[3], stack[4], 0);
                curve(stack[5], 0, stack[6], stack[7], stack[8], startY - y - stack[7]);
            }
            case 37 -> {
                require(11);
                double dx = stack[0] + stack[2] + stack[4] + stack[6] + stack[8];
                double dy = stack[1] + stack[3] + stack[5] + stack[7] + stack[9];
                boolean horizontal = Math.abs(dx) > Math.abs(dy);
                curve(stack[0], stack[1], stack[2], stack[3], stack[4], stack[5]);
                curve(stack[6], stack[7], stack[8], stack[9], horizontal ? stack[10] : -dx,
                        horizontal ? -dy : stack[10]);
            }
            default -> throw new IllegalArgumentException("Unsupported operator");
        }
        stackSize = 0;
    }

    private void push(double value) {
        if (stackSize >= MAX_STACK) {
            throw new IllegalArgumentException("Stack overflow");
        }
        stack[stackSize++] = value;
    }

    private void require(int operands) {
        if (stackSize < operands) {
            throw new IllegalArgumentException("Stack underflow");
        }
    }

    private void line(double dx, double dy) {
        include(x, y);
        x += dx;
        y += dy;
        include(x, y);
    }

    private void curve(double dx1, double dy1, double dx2, double dy2, double dx3, double dy3) {
        double x1 = x + dx1;
        double y1 = y + dy1;
        double x2 = x1 + dx2;
        double y2 = y1 + dy2;
        double x3 = x2 + dx3;
        double y3 = y2 + dy3;
        include(x, y);
        include(x3, y3);
        for (double t : extrema(x, x1, x2, x3)) {
            include(bezier(x, x1, x2, x3, t), minY);
        }
        for (double t : extrema(y, y1, y2, y3)) {
            include(minX, bezier(y, y1, y2, y3, t));
        }
        x = x3;
        y = y3;
    }

    /**
     * Returns the parameters between 0 and 1 where one coordinate of a cubic Bézier curve has an extremum.
     */
    private static double[] extrema(double p0, double p1, double p2, double p3) {
        double a = -p0 + 3 * p1 - 3 * p2 + p3;
        double b = 2 * (p0 - 2 * p1 + p2);
        double c = p1 - p0;
        if (Math.abs(a) < 1e-9) {
            return Math.abs(b) < 1e-9 ? new double[0] : inside(-c / b, Double.NaN);
        }
        double discriminant = b * b - 4 * a * c;
        if (discriminant < 0) {
            return new double[0];
        }
        double root = Math.sqrt(discriminant);
        return inside((-b + root) / (2 * a), (-b - root) / (2 * a));
    }

    private static double[] inside(double t1, double t2) {
        boolean first = t1 > 0 && t1 < 1;
        boolean second = t2 > 0 && t2 < 1;
        if (first && second) {
            return new double[]{t1, t2};
        }
        if (first || second) {
            return new double[]{first ? t1 : t2};
        }
        return new double[0];
    }

    private static double bezier(double p0, double p1, double p2, double p3, double t) {
        double u = 1 - t;
        return u * u * u * p0 + 3 * u * u * t * p1 + 3 * u * t * t * p2 + t * t * t * p3;
    }

    private void include(double px, double py) {
        if (!hasContour) {
            hasContour = true;
            minX = px;
            maxX = px;
            minY = py;
            maxY = py;
            return;
        }
        minX = Math.min(minX, px);
        maxX = Math.max(maxX, px);
        minY = Math.min(minY, py);
        maxY = Math.max(maxY, py);
    }

    /**
     * Reads the operators of a DICT with their integer operands.
     */
    private final class DictReader {

        private final int end;
        private final int[] operands = new int[48];
        private int position;
        private int count;
        private int operator;

        DictReader(int start, int end) {
            this.position = start;
            this.end = end;
        }

        /**
         * Reads the next operator.
         *
         * @return {@code false} at the end of the DICT
         */
        boolean next() {
            count = 0;
            while (position < end) {
                int b0 = u8(position++);
                if (b0 == 28) {
                    add((short) u16(position));
                    position += 2;
                } else if (b0 == 29) {
                    add(u16(position) << 16 | u16(position + 2));
                    position += 4;
                } else if (b0 == 30) {
                    int b;
                    do {
                        b = u8(position++);
                    } while ((b & 0x0f) != 0x0f && (b & 0xf0) != 0xf0);
                    add(0);
                } else if (b0 >= 32 && b0 <= 246) {
                    add(b0 - 139);
                } else if (b0 >= 247 && b0 <= 250) {
                    add((b0 - 247) * 256 + u8(position++) + 108);
                } else if (b0 >= 251 && b0 <= 254) {
                    add(-(b0 - 251) * 256 - u8(position++) - 108);
                } else if (b0 == 12) {
                    operator = 0x0c00 | u8(position++);
                    return true;
                } else {
                    operator = b0;
                    return true;
                }
            }
            return false;
        }

        int operand(int k) {
            if (k >= count) {
                throw new IllegalArgumentException("Missing operand");
            }
            return operands[k];
        }

        private void add(int value) {
            if (count < operands.length) {
                operands[count++] = value;
            }
        }
    }
}
