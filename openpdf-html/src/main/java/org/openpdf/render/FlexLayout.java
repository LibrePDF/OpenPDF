/*
 * {{{ header & license
 * Copyright (c) 2004, 2005 Joshua Marinacci
 * Copyright (c) 2006, 2007 Wisconsin Court System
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
package org.openpdf.render;

import org.openpdf.css.constants.CSSName;
import org.openpdf.css.constants.IdentValue;
import org.openpdf.css.style.CalculatedStyle;
import org.openpdf.css.style.FSDerivedValue;
import org.openpdf.css.style.derived.BorderPropertySet;
import org.openpdf.css.style.derived.RectPropertySet;
import org.openpdf.layout.LayoutContext;
import org.openpdf.layout.Styleable;
import org.openpdf.newtable.TableBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Lays out the children of a flex container, as in CSS Flexible Box Layout Module Level 1.
 *
 * <p>Supported are {@code flex-direction}, {@code flex-wrap} for rows, {@code justify-content},
 * {@code align-items}, {@code align-self}, {@code flex-grow}, {@code flex-shrink}, {@code flex-basis},
 * {@code order}, {@code row-gap}, {@code column-gap} and {@code auto} margins. Not supported are
 * {@code align-content}, wrapping of columns and alignment on the baseline, which aligns at the start.</p>
 */
final class FlexLayout {
    private static final int NO_LIMIT = Integer.MAX_VALUE / 4;

    /**
     * An item may be laid out twice, so the work doubles with every flex container inside another one. Deeper
     * than this an item is laid out once and moved to its place.
     */
    private static final int MAX_NESTING_WITH_SECOND_LAYOUT = 8;

    private enum Alignment { START, CENTER, END, STRETCH }

    /**
     * A flex item and its sizes on the main axis.
     */
    private static final class Item {
        private final BlockBox box;
        private float grow;
        private float shrink = 1;
        /** The size of the content box before flexing. */
        private int base;
        private int min;
        private int max = NO_LIMIT;
        /** Margins, borders and padding on the main axis. */
        private int extra;
        private float target;
        private boolean frozen;
        /** The size of the content box after flexing. */
        private int main;
        /** The position of the margin box on the main axis. */
        private int position;
        private boolean autoMarginStart;
        private boolean autoMarginEnd;
        /** Column only: the horizontal position, the content width and the height that the flex basis sets. */
        private int crossPosition;
        private int crossSize;
        private int basisHeight = -1;
        private boolean laidOut;

        private Item(BlockBox box) {
            this.box = box;
        }

        private int hypothetical() {
            return Math.clamp(base, min, Math.max(min, max));
        }

        private int outer() {
            return main + extra;
        }
    }

    private FlexLayout() {
    }

    static void layoutContent(LayoutContext c, BlockBox container) {
        List<Item> items = new ArrayList<>();
        for (Box child : container.getChildren()) {
            BlockBox box = (BlockBox) child;
            box.setFlexHeight(-1);
            if (isOutOfFlow(box)) {
                // only positioned boxes: they do not take part in the flex layout
                place(c, container, new Item(box), 0, 0, container.getContentWidth(), false);
            } else {
                items.add(new Item(box));
            }
        }
        items.sort(Comparator.comparingInt(item -> order(item.box)));

        if (container.getStyle().isFlexDirectionColumn()) {
            layoutColumn(c, container, items);
        } else {
            layoutRows(c, container, items);
        }
    }

    /**
     * Whether a child of a flex container holds nothing but absolutely positioned or running boxes.
     */
    static boolean isOutOfFlow(BlockBox box) {
        if (!box.isAnonymous() || box.getChildrenContentType() != BlockBox.ContentType.INLINE
                || box.getInlineContent() == null) {
            return false;
        }
        for (Styleable content : box.getInlineContent()) {
            CalculatedStyle style = content.getStyle();
            if (!(content instanceof BlockBox) || !(style.isAbsolute() || style.isFixed() || style.isRunning())) {
                return false;
            }
        }
        return true;
    }

    private static int order(BlockBox box) {
        return box.isAnonymous() ? 0 : (int) box.getStyle().asFloat(CSSName.ORDER);
    }

    private static boolean isReverse(BlockBox container) {
        IdentValue direction = container.getStyle().getIdent(CSSName.FLEX_DIRECTION);
        return direction == IdentValue.ROW_REVERSE || direction == IdentValue.COLUMN_REVERSE;
    }

    private static int gap(LayoutContext c, BlockBox container, CSSName name) {
        return Math.max(0, (int) container.getStyle().getFloatPropertyProportionalWidth(
                name, container.getContentWidth(), c));
    }

    // ---- rows ----

    private static void layoutRows(LayoutContext c, BlockBox container, List<Item> items) {
        int available = container.getContentWidth();
        int columnGap = gap(c, container, CSSName.COLUMN_GAP);
        int rowGap = gap(c, container, CSSName.ROW_GAP);
        boolean wrap = !container.getStyle().isIdent(CSSName.FLEX_WRAP, IdentValue.NOWRAP);

        for (Item item : items) {
            measureForRow(c, item, available);
        }

        int y = 0;
        int height = 0;
        int start = 0;
        while (start < items.size()) {
            int end = wrap ? endOfLine(items, start, available, columnGap) : items.size();
            List<Item> line = items.subList(start, end);
            boolean onlyLine = start == 0 && end == items.size();

            resolveFlexibleLengths(line, available, columnGap);
            positionOnMainAxis(container, line, available, columnGap, false);
            for (Item item : line) {
                place(c, container, item, item.position, y, item.main, false);
            }
            int cross = lineCrossSize(c, container, line, onlyLine && !wrap);
            for (Item item : line) {
                alignInRow(c, container, item, y, cross);
            }

            height = y + cross;
            y = height + rowGap;
            start = end;
        }
        container.setHeight(height);
    }

    private static void measureForRow(LayoutContext c, Item item, int available) {
        BlockBox box = item.box;
        CalculatedStyle style = box.getStyle();
        box.calcDimensions(c);
        item.extra = box.getLeftMBP() + box.getRightMBP();
        if (!box.isAnonymous()) {
            item.autoMarginStart = style.isAutoLeftMargin();
            item.autoMarginEnd = style.isAutoRightMargin();
        }

        if (box.isReplaced()) {
            // an image keeps its size
            item.base = box.getContentWidth();
            item.min = item.base;
            item.max = item.base;
            return;
        }

        int specified = specifiedWidth(c, box, available);
        if (box instanceof TableBox) {
            // a table sets its own width
            box.calcMinMaxWidth(c);
            int width = specified != -1 ? specified : box.getMaxWidth() - item.extra;
            item.base = Math.max(0, Math.min(width, Math.max(available, box.getMinWidth()) - item.extra));
            item.min = item.base;
            item.max = item.base;
            return;
        }

        box.calcMinMaxWidth(c);
        item.base = specified != -1 ? specified : Math.max(0, box.getMaxWidth() - item.extra);
        if (!box.isAnonymous()) {
            item.grow = style.asFloat(CSSName.FLEX_GROW);
            item.shrink = style.asFloat(CSSName.FLEX_SHRINK);
            item.min = Math.max(0, style.getMinWidth(c, available));
            if (!style.isMaxWidthNone()) {
                item.max = Math.max(0, style.getMaxWidth(c, available));
            }
        }
        if (style.isIdent(CSSName.OVERFLOW, IdentValue.VISIBLE)) {
            // the automatic minimum size: an item does not get narrower than its longest word
            int content = Math.max(0, box.getMinWidth() - item.extra);
            item.min = Math.max(item.min, specified != -1 ? Math.min(content, specified) : content);
        }
        item.min = Math.min(item.min, item.max);
    }

    /**
     * The width of the content box that {@code flex-basis} or {@code width} sets, or -1.
     */
    private static int specifiedWidth(LayoutContext c, BlockBox box, int available) {
        if (box.isAnonymous()) {
            return -1;
        }
        CalculatedStyle style = box.getStyle();
        int width;
        if (hasLength(style, CSSName.FLEX_BASIS)) {
            width = (int) style.getFloatPropertyProportionalWidth(CSSName.FLEX_BASIS, available, c);
        } else {
            width = box.getCSSWidth(c);
            if (width == -1) {
                return -1;
            }
        }
        if (style.isBorderBox()) {
            width -= (int) box.getPadding(c).width() + (int) box.getBorder(c).width();
        }
        return Math.max(width, 0);
    }

    private static boolean hasLength(CalculatedStyle style, CSSName name) {
        FSDerivedValue value = style.valueByName(name);
        return !(value instanceof IdentValue);
    }

    /**
     * The index after the last item that fits on the line that starts at {@code start}.
     */
    private static int endOfLine(List<Item> items, int start, int available, int gap) {
        long used = 0;
        int end = start;
        while (end < items.size()) {
            Item item = items.get(end);
            long size = item.hypothetical() + item.extra + (end > start ? gap : 0);
            if (end > start && used + size > available) {
                break;
            }
            used += size;
            end++;
        }
        return end;
    }

    private static int lineCrossSize(LayoutContext c, BlockBox container, List<Item> line, boolean onlyLine) {
        int cross = 0;
        for (Item item : line) {
            cross = Math.max(cross, item.box.getHeight());
        }
        if (onlyLine) {
            int definite = container.getDefiniteContentHeight(c);
            if (definite != -1) {
                return definite;
            }
            cross = Math.max(cross, container.getCSSMinHeight(c));
            if (!container.getStyle().isMaxHeightNone()) {
                cross = Math.min(cross, Math.max(0, container.getCSSMaxHeight(c)));
            }
        }
        return cross;
    }

    private static void alignInRow(LayoutContext c, BlockBox container, Item item, int lineTop, int cross) {
        BlockBox box = item.box;
        CalculatedStyle style = box.getStyle();
        Alignment alignment = alignment(container, box);
        if (!box.isAnonymous()) {
            boolean autoTop = style.isIdent(CSSName.MARGIN_TOP, IdentValue.AUTO);
            boolean autoBottom = style.isIdent(CSSName.MARGIN_BOTTOM, IdentValue.AUTO);
            if (autoTop || autoBottom) {
                alignment = autoTop && autoBottom ? Alignment.CENTER : autoTop ? Alignment.END : Alignment.START;
            }
        }

        int height = box.getHeight();
        if (alignment == Alignment.STRETCH) {
            boolean autoHeight = box.isAnonymous() || style.isAutoHeight();
            if (!autoHeight || box.isReplaced() || height >= cross) {
                return;
            }
            int content = cross - verticalExtra(c, box);
            if (!box.isAnonymous() && !style.isMaxHeightNone()) {
                content = Math.min(content, Math.max(0, box.getCSSMaxHeight(c)));
            }
            if (content <= height - verticalExtra(c, box)) {
                return;
            }
            if (box.isStyled() && style.isFlexContainer() && isSecondLayoutAllowed(container)) {
                // the items of a nested flex container depend on its height
                box.setFlexHeight(content);
                place(c, container, item, item.position, lineTop, item.main, false);
            } else {
                box.setHeight(content + verticalExtra(c, box));
            }
        } else {
            int offset = alignment == Alignment.CENTER ? (cross - height) / 2
                    : alignment == Alignment.END ? cross - height : 0;
            if (offset != 0 && isSecondLayoutAllowed(container)) {
                place(c, container, item, item.position, lineTop + offset, item.main, false);
            } else if (offset != 0) {
                moveTo(box, lineTop + offset);
            }
        }
    }

    private static Alignment alignment(BlockBox container, BlockBox box) {
        IdentValue value = box.isAnonymous() ? IdentValue.AUTO : box.getStyle().getIdent(CSSName.ALIGN_SELF);
        if (value == IdentValue.AUTO) {
            value = container.getStyle().getIdent(CSSName.ALIGN_ITEMS);
        }
        if (value == IdentValue.CENTER) {
            return Alignment.CENTER;
        } else if (value == IdentValue.FLEX_END || value == IdentValue.END) {
            return Alignment.END;
        } else if (value == IdentValue.FLEX_START || value == IdentValue.START || value == IdentValue.BASELINE) {
            return Alignment.START;
        }
        return Alignment.STRETCH;
    }

    private static int verticalExtra(LayoutContext c, BlockBox box) {
        RectPropertySet margin = box.getMargin(c);
        BorderPropertySet border = box.getBorder(c);
        RectPropertySet padding = box.getPadding(c);
        return (int) margin.top() + (int) border.top() + (int) padding.top()
                + (int) padding.bottom() + (int) border.bottom() + (int) margin.bottom();
    }

    // ---- columns ----

    private static void layoutColumn(LayoutContext c, BlockBox container, List<Item> items) {
        int available = container.getContentWidth();
        int gap = gap(c, container, CSSName.ROW_GAP);
        int definite = container.getDefiniteContentHeight(c);

        // first every item at its own height, one below the other
        int y = 0;
        int count = 0;
        for (Item item : items) {
            if (count++ > 0) {
                y += gap;
            }
            measureForColumn(c, container, item, available, definite);
            item.box.setFlexHeight(item.basisHeight);
            place(c, container, item, item.crossPosition, y, item.crossSize, true);
            y = item.box.getY() + item.box.getHeight();
            container.setHeight(y);
            if (c.isPrint() && !item.box.isAnonymous() && item.box.getStyle().isForcePageBreakAfter()) {
                container.forcePageBreakAfter(c, item.box.getStyle().getIdent(CSSName.PAGE_BREAK_AFTER));
                y = container.getHeight();
            }
        }
        int total = y;

        int mainSize = definite;
        if (mainSize == -1) {
            mainSize = Math.max(total, container.getCSSMinHeight(c));
            if (!container.getStyle().isMaxHeightNone()) {
                mainSize = Math.min(mainSize, Math.max(0, container.getCSSMaxHeight(c)));
            }
        }
        if (mainSize == total && !isReverse(container)) {
            // nothing to distribute: the items are where they belong
            return;
        }

        for (Item item : items) {
            BlockBox box = item.box;
            item.extra = verticalExtra(c, box);
            item.base = Math.max(0, box.getHeight() - item.extra);
            boolean fixedHeight = !box.isAnonymous() && (item.basisHeight != -1 || !box.getStyle().isAutoHeight());
            item.min = fixedHeight ? Math.max(0, box.getCSSMinHeight(c)) : item.base;
            if (box.isAnonymous() || box.isReplaced()) {
                item.min = item.base;
                item.max = item.base;
            } else {
                CalculatedStyle style = box.getStyle();
                item.grow = style.asFloat(CSSName.FLEX_GROW);
                item.shrink = style.asFloat(CSSName.FLEX_SHRINK);
                item.max = style.isMaxHeightNone() ? NO_LIMIT : Math.max(item.min, box.getCSSMaxHeight(c));
                item.autoMarginStart = style.isIdent(CSSName.MARGIN_TOP, IdentValue.AUTO);
                item.autoMarginEnd = style.isIdent(CSSName.MARGIN_BOTTOM, IdentValue.AUTO);
            }
        }
        resolveFlexibleLengths(items, mainSize, gap);
        positionOnMainAxis(container, items, mainSize, gap, true);

        int height = 0;
        for (Item item : items) {
            BlockBox box = item.box;
            boolean resized = item.main != item.base;
            if (!isSecondLayoutAllowed(container)) {
                moveTo(box, item.position);
            } else if (resized || item.position != box.getY()) {
                if (resized) {
                    box.setFlexHeight(item.main);
                }
                place(c, container, item, item.crossPosition, item.position, item.crossSize, false);
            }
            height = Math.max(height, box.getY() + box.getHeight());
        }
        container.setHeight(Math.max(height, 0));
    }

    private static void measureForColumn(
            LayoutContext c, BlockBox container, Item item, int available, int definiteHeight) {
        BlockBox box = item.box;
        CalculatedStyle style = box.getStyle();
        box.calcDimensions(c);
        int extra = box.getLeftMBP() + box.getRightMBP();

        Alignment alignment = alignment(container, box);
        if (!box.isAnonymous() && (style.isAutoLeftMargin() || style.isAutoRightMargin())) {
            alignment = style.isAutoLeftMargin() && style.isAutoRightMargin() ? Alignment.CENTER
                    : style.isAutoLeftMargin() ? Alignment.END : Alignment.START;
        }

        int width = box.getContentWidth();
        boolean autoWidth = box.isAnonymous() || box.getCSSWidth(c) == -1;
        if (autoWidth && !box.isReplaced() && alignment != Alignment.STRETCH) {
            // an item that is not stretched is as wide as its content
            box.calcMinMaxWidth(c);
            width = Math.max(0, Math.min(Math.max(box.getMinWidth(), available), box.getMaxWidth()) - extra);
        }
        item.crossSize = width;
        int free = available - width - extra;
        item.crossPosition = alignment == Alignment.CENTER ? free / 2 : alignment == Alignment.END ? free : 0;

        item.basisHeight = -1;
        if (!box.isAnonymous() && !box.isReplaced() && hasLength(style, CSSName.FLEX_BASIS)
                && (definiteHeight != -1 || style.hasAbsoluteUnit(CSSName.FLEX_BASIS))) {
            int basis = (int) style.getFloatPropertyProportionalHeight(
                    CSSName.FLEX_BASIS, Math.max(definiteHeight, 0), c);
            if (style.isBorderBox()) {
                basis -= (int) box.getPadding(c).height() + (int) box.getBorder(c).height();
            }
            item.basisHeight = Math.max(basis, 0);
        }
    }

    // ---- both directions ----

    /**
     * Sets the size of every item on the main axis: section 9.7 of the specification.
     */
    private static void resolveFlexibleLengths(List<Item> line, int available, int gap) {
        long gaps = (long) gap * Math.max(line.size() - 1, 0);
        long hypothetical = gaps;
        long fixed = gaps;
        for (Item item : line) {
            hypothetical += item.hypothetical() + item.extra;
            fixed += item.extra;
        }
        boolean growing = hypothetical < available;

        for (Item item : line) {
            float factor = growing ? item.grow : item.shrink;
            int size = item.hypothetical();
            item.frozen = factor == 0 || (growing ? item.base > size : item.base < size);
            item.target = item.frozen ? size : item.base;
        }
        float initialFree = freeSpace(line, available - fixed);

        // every round freezes an item, so this ends
        for (int round = 0; round <= line.size(); round++) {
            float factors = 0;
            float scaledShrink = 0;
            for (Item item : line) {
                if (!item.frozen) {
                    factors += growing ? item.grow : item.shrink;
                    scaledShrink += item.shrink * item.base;
                }
            }
            if (factors == 0) {
                break;
            }
            float free = freeSpace(line, available - fixed);
            if (factors < 1 && Math.abs(initialFree * factors) < Math.abs(free)) {
                free = initialFree * factors;
            }

            float violation = 0;
            for (Item item : line) {
                if (item.frozen) {
                    continue;
                }
                float size = item.base;
                if (growing) {
                    size += free * item.grow / factors;
                } else if (scaledShrink > 0) {
                    size += free * item.shrink * item.base / scaledShrink;
                }
                item.target = Math.clamp(size, item.min, Math.max(item.min, item.max));
                violation += item.target - size;
            }
            for (Item item : line) {
                if (!item.frozen) {
                    boolean atMinimum = item.target <= item.min;
                    boolean atMaximum = item.target >= item.max;
                    item.frozen = violation == 0 || (violation > 0 ? atMinimum : atMaximum);
                }
            }
        }

        float carry = 0;
        for (Item item : line) {
            float exact = item.target + carry;
            item.main = Math.max(0, Math.round(exact));
            carry = exact - item.main;
        }
    }

    private static float freeSpace(List<Item> line, long space) {
        float free = space;
        for (Item item : line) {
            free -= item.frozen ? item.target : item.base;
        }
        return free;
    }

    /**
     * Sets the position of every item on the main axis: {@code auto} margins take the free space, and what is
     * left is distributed as {@code justify-content} says.
     */
    private static void positionOnMainAxis(
            BlockBox container, List<Item> line, int available, int gap, boolean column) {
        long used = (long) gap * Math.max(line.size() - 1, 0);
        int autoMargins = 0;
        for (Item item : line) {
            used += item.outer();
            autoMargins += (item.autoMarginStart ? 1 : 0) + (item.autoMarginEnd ? 1 : 0);
        }
        float free = available - used;
        boolean reverse = isReverse(container);

        float offset = 0;
        float between = 0;
        float autoMargin = 0;
        int count = line.size();
        if (autoMargins > 0 && free > 0) {
            autoMargin = free / autoMargins;
        } else {
            IdentValue justify = container.getStyle().getIdent(CSSName.JUSTIFY_CONTENT);
            if (justify == IdentValue.LEFT) {
                justify = reverse && !column ? IdentValue.FLEX_END : IdentValue.FLEX_START;
            } else if (justify == IdentValue.RIGHT) {
                justify = reverse || column ? IdentValue.FLEX_START : IdentValue.FLEX_END;
            }
            if (justify == IdentValue.FLEX_END || justify == IdentValue.END) {
                offset = free;
            } else if (justify == IdentValue.CENTER) {
                offset = free / 2;
            } else if (justify == IdentValue.SPACE_BETWEEN) {
                between = free > 0 && count > 1 ? free / (count - 1) : 0;
            } else if (justify == IdentValue.SPACE_AROUND) {
                between = free > 0 ? free / count : 0;
                offset = free > 0 ? between / 2 : free / 2;
            } else if (justify == IdentValue.SPACE_EVENLY) {
                between = free > 0 ? free / (count + 1) : 0;
                offset = free > 0 ? between : free / 2;
            }
        }

        float position = offset;
        for (Item item : line) {
            if (item.autoMarginStart) {
                position += autoMargin;
            }
            item.position = Math.round(position);
            position += item.outer() + gap + between;
            if (item.autoMarginEnd) {
                position += autoMargin;
            }
        }
        if (reverse) {
            for (Item item : line) {
                item.position = available - item.position - item.outer();
            }
        }
    }

    /**
     * Lays out an item at a position in the content box of the flex container, with the given width of its
     * content box. An item that was laid out before is laid out again.
     *
     * @param pageBreaks whether the page break properties of the item apply
     */
    private static void place(
            LayoutContext c, BlockBox container, Item item, int x, int y, int contentWidth, boolean pageBreaks) {
        BlockBox box = item.box;
        if (item.laidOut) {
            box.reset(c);
        }
        item.laidOut = true;
        layoutAt(c, container, box, x, y, contentWidth, pageBreaks && isForcePageBreakBefore(c, box));

        if (pageBreaks && c.isPrint() && !box.isAnonymous()
                && box.getStyle().isAvoidPageBreakInside() && box.crossesPageBreak(c)) {
            // try it on the next page, and keep it there only if it fits
            box.reset(c);
            layoutAt(c, container, box, x, y, contentWidth, true);
            if (box.crossesPageBreak(c)) {
                box.reset(c);
                layoutAt(c, container, box, x, y, contentWidth, false);
            }
        }
        if (c.isPrint()) {
            c.getRootLayer().ensureHasPage(c, box);
        }
    }

    private static boolean isSecondLayoutAllowed(BlockBox container) {
        int nesting = 0;
        for (Box box = container.getParent(); box != null; box = box.getParent()) {
            if (box.isStyled() && box.getStyle().isFlexContainer() && ++nesting > MAX_NESTING_WITH_SECOND_LAYOUT) {
                return false;
            }
        }
        return true;
    }

    private static void moveTo(BlockBox box, int y) {
        box.setY(y);
        box.calcCanvasLocation();
        box.calcChildLocations();
    }

    private static boolean isForcePageBreakBefore(LayoutContext c, BlockBox box) {
        return c.isPrint() && !box.isAnonymous() && box.getStyle().isForcePageBreakBefore();
    }

    private static void layoutAt(
            LayoutContext c, BlockBox container, BlockBox box, int x, int y, int contentWidth, boolean pageBreak) {
        box.initStaticPos(c, container, y);
        box.setX(x);
        box.initContainingLayer(c);
        box.calcCanvasLocation();
        if (box.getStyle().isRelative()) {
            box.positionRelative(c);
            box.calcCanvasLocation();
        }
        c.translate(box.getX(), box.getY());
        if (pageBreak) {
            int delta = box.forcePageBreakBefore(c, box.getStyle().getIdent(CSSName.PAGE_BREAK_BEFORE), false);
            c.translate(0, delta);
            box.calcCanvasLocation();
        }

        box.calcDimensions(c);
        if (!box.isReplaced() && !(box instanceof TableBox)) {
            box.setContentWidth(Math.max(contentWidth, 0));
        }
        box.layout(c);
        c.translate(-box.getX(), -box.getY());
    }
}
