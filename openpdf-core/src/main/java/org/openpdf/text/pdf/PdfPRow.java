/*
 * $Id: PdfPRow.java 3999 2009-06-30 11:52:55Z blowagie $
 *
 * Copyright 2001, 2002 Paulo Soares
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
 * the Initial Developer are Copyright (C) 1999, 2000, 2001, 2002 by Bruno Lowagie.
 * All Rights Reserved.
 * Co-Developer of the code is Paulo Soares. Portions created by the Co-Developer
 * are Copyright (C) 2000, 2001, 2002 by Paulo Soares. All Rights Reserved.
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

import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.Image;
import org.openpdf.text.Rectangle;
import java.awt.Color;

/**
 * A row in a PdfPTable.
 *
 * @author Paulo Soares (psoares@consiste.pt)
 */
public class PdfPRow {

    /**
     * the bottom limit (bottom right y)
     */
    public static final float BOTTOM_LIMIT = -(1 << 30);
    /**
     * the right limit
     *
     * @since 2.1.5
     */
    public static final float RIGHT_LIMIT = 20000;

    protected PdfPCell[] cells;

    protected float[] widths;

    /**
     * extra heights that needs to be added to a cell because of rowspans.
     *
     * @since 2.1.6
     */
    protected float[] extraHeights;

    protected float maxHeight = 0;

    protected boolean calculated = false;

    private int[] canvasesPos;

    private boolean mayNotBreak;

    /**
     * Constructs a new PdfPRow with the cells in the array that was passed as a parameter.
     *
     * @param cells an array of PdfCell to put into the PdfRow
     */
    public PdfPRow(PdfPCell[] cells) {
        this.cells = cells;
        widths = new float[cells.length];
        initExtraHeights();
    }

    /**
     * Makes a copy of an existing row.
     *
     * @param row the PdfRow to copy
     */
    public PdfPRow(PdfPRow row) {
        maxHeight = row.maxHeight;
        calculated = row.calculated;
        mayNotBreak = row.mayNotBreak;
        cells = new PdfPCell[row.cells.length];
        for (int k = 0; k < cells.length; ++k) {
            if (row.cells[k] != null) {
                cells[k] = new PdfPCell(row.cells[k]);
            }
        }
        widths = new float[cells.length];
        System.arraycopy(row.widths, 0, widths, 0, cells.length);
        // the canvas positions are scratch data of writeCells and are not copied
        canvasesPos = null;
        initExtraHeights();
    }

    /**
     * @param ct     the ColumnText
     * @param left   the left position
     * @param bottom the bottom position
     * @param right  the right position
     * @param top    the top position
     * @return a float of the top position
     * @since 3.0.0 protected is now public static
     */
    public static float setColumn(ColumnText ct, float left, float bottom, float right, float top) {
        if (left > right) {
            right = left;
        }
        if (bottom > top) {
            top = bottom;
        }
        ct.setSimpleColumn(left, bottom, right, top);
        return top;
    }

    /**
     * Sets the widths of the columns in the row.
     *
     * @param widths The width of the columns
     * @return true if everything went right
     */
    public boolean setWidths(float[] widths) {
        if (widths.length != cells.length) {
            return false;
        }
        System.arraycopy(widths, 0, this.widths, 0, cells.length);
        float total = 0;
        calculated = false;
        for (int k = 0; k < widths.length; ++k) {
            PdfPCell cell = cells[k];

            if (cell == null) {
                total += widths[k];
                continue;
            }

            cell.setLeft(total);
            int last = k + cell.getColspan();
            for (; k < last; ++k) {
                total += widths[k];
            }
            --k;
            cell.setRight(total);
            cell.setTop(0);
        }
        return true;
    }

    /**
     * Checks if a page break directly before this row is avoided.
     *
     * @return true if this row is kept on the page of the row before it, if possible
     */
    public boolean isMayNotBreak() {
        return mayNotBreak;
    }

    /**
     * If true, a page break directly before this row is avoided: the row is kept on the page of the row before it. The
     * default is false. Rows that are higher than a page together are still split over multiple pages.
     *
     * @param mayNotBreak whether to avoid a page break directly before this row
     * @see PdfPTable#keepRowsTogether(int, int)
     */
    public void setMayNotBreak(boolean mayNotBreak) {
        this.mayNotBreak = mayNotBreak;
    }

    /**
     * Initializes the extra heights array.
     *
     * @since 2.1.6
     */
    public void initExtraHeights() {
        extraHeights = new float[cells.length];
        for (int i = 0; i < extraHeights.length; i++) {
            extraHeights[i] = 0;
        }
    }

    /**
     * Sets an extra height for a cell.
     *
     * @param cell   the index of the cell that needs an extra height
     * @param height the extra height
     * @since 2.1.6
     */
    public void setExtraHeight(int cell, float height) {
        if (cell < 0 || cell >= cells.length) {
            return;
        }
        extraHeights[cell] = height;
    }

    /**
     * Calculates the heights of each cell in the row.
     *
     * @return the maximum height of the row.
     */
    public float calculateHeights() {
        maxHeight = 0;
        for (PdfPCell cell : cells) {
            float height = 0;
            if (cell == null) {
                continue;
            } else {
                height = cell.getMaxHeight();
                if ((height > maxHeight) && (cell.getRowspan() == 1)) {
                    maxHeight = height;
                }
            }
        }
        calculated = true;
        return maxHeight;
    }

    /**
     * Writes the border and background of one cell in the row.
     *
     * @param xPos             The x-coordinate where the table starts on the canvas
     * @param yPos             The y-coordinate where the table starts on the canvas
     * @param currentMaxHeight The height of the cell to be drawn.
     * @param cell             The cell to change
     * @param canvases         The canvases
     * @since 2.1.6    extra parameter currentMaxHeight
     */
    public void writeBorderAndBackground(float xPos, float yPos, float currentMaxHeight, PdfPCell cell,
            PdfContentByte[] canvases) {
        Color background = cell.getBackgroundColor();
        if (background != null || cell.hasBorders()) {
            // Add xPos resp. yPos to the cell's coordinates for absolute coordinates
            float right = cell.getRight() + xPos;
            float top = cell.getTop() + yPos;
            float left = cell.getLeft() + xPos;
            float bottom = top - currentMaxHeight;

            if (background != null) {
                PdfContentByte backgr = canvases[PdfPTable.BACKGROUNDCANVAS];
                backgr.setColorFill(background);
                backgr.rectangle(left, bottom, right - left, top - bottom);
                backgr.fill();
            }
            if (cell.hasBorders()) {
                Rectangle newRect = new Rectangle(left, bottom, right, top);
                // Clone non-position parameters except for the background color
                newRect.cloneNonPositionParameters(cell);
                newRect.setBackgroundColor(null);
                // Write the borders on the line canvas
                PdfContentByte lineCanvas = canvases[PdfPTable.LINECANVAS];
                lineCanvas.rectangle(newRect);
            }
        }
    }

    /**
     * @param canvases The canvases to save and rotate
     * @param a        an element of the transformation matrix
     * @param b        an element of the transformation matrix
     * @param c        an element of the transformation matrix
     * @param d        an element of the transformation matrix
     * @param e        an element of the transformation matrix
     * @param f        an element of the transformation matrix
     * @since 2.1.6 private is now protected
     */
    protected void saveAndRotateCanvases(PdfContentByte[] canvases, float a, float b, float c, float d, float e,
            float f) {
        int last = PdfPTable.TEXTCANVAS + 1;
        if (canvasesPos == null) {
            canvasesPos = new int[last * 2];
        }
        for (int k = 0; k < last; ++k) {
            ByteBuffer bb = canvases[k].getInternalBuffer();
            canvasesPos[k * 2] = bb.size();
            canvases[k].saveState();
            canvases[k].concatCTM(a, b, c, d, e, f);
            canvasesPos[k * 2 + 1] = bb.size();
        }
    }

    /**
     * @param canvases a array of PdfContentByte
     * @since 2.1.6 private is now protected
     */
    protected void restoreCanvases(PdfContentByte[] canvases) {
        int last = PdfPTable.TEXTCANVAS + 1;
        for (int k = 0; k < last; ++k) {
            ByteBuffer bb = canvases[k].getInternalBuffer();
            int p1 = bb.size();
            canvases[k].restoreState();
            if (p1 == canvasesPos[k * 2 + 1]) {
                bb.setSize(canvasesPos[k * 2]);
            }
        }
    }

    /**
     * Writes a number of cells (not necessarily all cells).
     *
     * @param colStart The first column to be written. Remember that the column index starts with 0.
     * @param colEnd   The last column to be written. Remember that the column index starts with 0. If -1, all the
     *                 columns to the end are written.
     * @param xPos     The x-coordinate where the table starts on the canvas
     * @param yPos     The y-coordinate where the table starts on the canvas
     * @param canvases a PdfContentByte array of the canvases
     */
    public void writeCells(int colStart, int colEnd, float xPos, float yPos, PdfContentByte[] canvases) {
        if (!calculated) {
            calculateHeights();
        }
        if (colEnd < 0) {
            colEnd = cells.length;
        } else {
            colEnd = Math.min(colEnd, cells.length);
        }
        if (colStart < 0) {
            colStart = 0;
        }
        if (colStart >= colEnd) {
            return;
        }

        int newStart;
        for (newStart = colStart; newStart >= 0; --newStart) {
            if (cells[newStart] != null) {
                break;
            }
            if (newStart > 0) {
                xPos -= widths[newStart - 1];
            }
        }

        if (newStart < 0) {
            newStart = 0;
        }
        if (cells[newStart] != null) {
            xPos -= cells[newStart].getLeft();
        }

        for (int k = newStart; k < colEnd; ++k) {
            PdfPCell cell = cells[k];
            if (cell == null) {
                continue;
            }
            float currentMaxHeight = maxHeight + extraHeights[k];

            writeBorderAndBackground(xPos, yPos, currentMaxHeight, cell, canvases);

            Image img = cell.getImage();

            float tly = cell.getTop() + yPos - cell.getEffectivePaddingTop();
            if (cell.getHeight() <= currentMaxHeight) {
                switch (cell.getVerticalAlignment()) {
                    case Element.ALIGN_BOTTOM -> {
                        tly = cell.getTop() + yPos - currentMaxHeight + cell.getHeight()
                                - cell.getEffectivePaddingTop();
                    }
                    case Element.ALIGN_MIDDLE -> {
                        tly = cell.getTop() + yPos + (cell.getHeight() - currentMaxHeight) / 2
                                - cell.getEffectivePaddingTop();
                    }
                    default -> {
                        // nothing to do
                    }
                }
            }
            if (img != null) {
                if (cell.getRotation() != 0) {
                    img = Image.getInstance(img);
                    img.setRotation(img.getImageRotation() + (float) (cell.getRotation() * Math.PI / 180.0));
                }
                boolean vf = false;
                if (cell.getHeight() > currentMaxHeight) {
                    img.scalePercent(100);
                    float scale = (currentMaxHeight - cell.getEffectivePaddingTop() - cell
                            .getEffectivePaddingBottom())
                            / img.getScaledHeight();
                    img.scalePercent(scale * 100);
                    vf = true;
                }
                float left = cell.getLeft() + xPos
                        + cell.getEffectivePaddingLeft();
                if (vf) {
                    switch (cell.getHorizontalAlignment()) {
                        case Element.ALIGN_CENTER -> {
                            left = xPos
                                    + (cell.getLeft() + cell.getEffectivePaddingLeft()
                                    + cell.getRight()
                                    - cell.getEffectivePaddingRight() - img
                                    .getScaledWidth()) / 2;
                        }
                        case Element.ALIGN_RIGHT -> {
                            left = xPos + cell.getRight()
                                    - cell.getEffectivePaddingRight()
                                    - img.getScaledWidth();
                        }
                        default -> {
                            // nothing to do
                        }
                    }
                    tly = cell.getTop() + yPos - cell.getEffectivePaddingTop();
                }
                img.setAbsolutePosition(left, tly - img.getScaledHeight());
                try {
                    canvases[PdfPTable.TEXTCANVAS].addImage(img);
                } catch (DocumentException e) {
                    throw new ExceptionConverter(e);
                }
            } else {
                // rotation sponsored by Connection GmbH
                if (cell.getRotation() == 90 || cell.getRotation() == 270) {
                    float netWidth =
                            currentMaxHeight - cell.getEffectivePaddingTop() - cell.getEffectivePaddingBottom();
                    float netHeight =
                            cell.getWidth() - cell.getEffectivePaddingLeft() - cell.getEffectivePaddingRight();
                    ColumnText ct = ColumnText.duplicate(cell.getColumn());
                    ct.setCanvases(canvases);
                    ct.setSimpleColumn(0, 0, netWidth + 0.001f, -netHeight);
                    try {
                        ct.go(true);
                    } catch (DocumentException e) {
                        throw new ExceptionConverter(e);
                    }
                    float calcHeight = -ct.getYLine();
                    if (netWidth <= 0 || netHeight <= 0) {
                        calcHeight = 0;
                    }
                    if (calcHeight > 0) {
                        if (cell.isUseDescender()) {
                            calcHeight -= ct.getDescender();
                        }
                        ct = ColumnText.duplicate(cell.getColumn());
                        ct.setCanvases(canvases);
                        ct.setSimpleColumn(-0.003f, -0.001f, netWidth + 0.003f, calcHeight);
                        float pivotX;
                        float pivotY;
                        if (cell.getRotation() == 90) {
                            pivotY = cell.getTop() + yPos - currentMaxHeight + cell.getEffectivePaddingBottom();
                            switch (cell.getVerticalAlignment()) {
                                case Element.ALIGN_BOTTOM -> {
                                    pivotX = cell.getLeft() + xPos + cell.getWidth() - cell.getEffectivePaddingRight();
                                }
                                case Element.ALIGN_MIDDLE -> {
                                    pivotX = cell.getLeft() + xPos + (cell.getWidth() + cell.getEffectivePaddingLeft()
                                            - cell.getEffectivePaddingRight() + calcHeight) / 2;
                                }
                                default -> { //top
                                    pivotX = cell.getLeft() + xPos + cell.getEffectivePaddingLeft() + calcHeight;
                                }
                            }
                            saveAndRotateCanvases(canvases, 0, 1, -1, 0, pivotX, pivotY);
                        } else {
                            pivotY = cell.getTop() + yPos - cell.getEffectivePaddingTop();
                            switch (cell.getVerticalAlignment()) {
                                case Element.ALIGN_BOTTOM -> {
                                    pivotX = cell.getLeft() + xPos + cell.getEffectivePaddingLeft();
                                }
                                case Element.ALIGN_MIDDLE -> {
                                    pivotX = cell.getLeft() + xPos + (cell.getWidth() + cell.getEffectivePaddingLeft()
                                            - cell.getEffectivePaddingRight() - calcHeight) / 2;
                                }
                                default -> { //top
                                    pivotX = cell.getLeft() + xPos + cell.getWidth() - cell.getEffectivePaddingRight()
                                            - calcHeight;
                                }
                            }
                            saveAndRotateCanvases(canvases, 0, -1, 1, 0, pivotX, pivotY);
                        }
                        try {
                            ct.go();
                        } catch (DocumentException e) {
                            throw new ExceptionConverter(e);
                        } finally {
                            restoreCanvases(canvases);
                        }
                    }
                } else {
                    float fixedHeight = cell.getFixedHeight();
                    float rightLimit = cell.getRight() + xPos
                            - cell.getEffectivePaddingRight();
                    float leftLimit = cell.getLeft() + xPos
                            + cell.getEffectivePaddingLeft();
                    if (cell.isNoWrap()) {
                        switch (cell.getHorizontalAlignment()) {
                            case Element.ALIGN_CENTER -> {
                                rightLimit += 10000;
                                leftLimit -= 10000;
                            }
                            case Element.ALIGN_RIGHT -> {
                                if (cell.getRotation() == 180) {
                                    rightLimit += RIGHT_LIMIT;
                                } else {
                                    leftLimit -= RIGHT_LIMIT;
                                }
                            }
                            default -> {
                                if (cell.getRotation() == 180) {
                                    leftLimit -= RIGHT_LIMIT;
                                } else {
                                    rightLimit += RIGHT_LIMIT;
                                }
                            }
                        }
                    }
                    ColumnText ct = ColumnText.duplicate(cell.getColumn());
                    ct.setCanvases(canvases);
                    float bry = tly
                            - (currentMaxHeight
                            - cell.getEffectivePaddingTop() - cell.getEffectivePaddingBottom());
                    if (fixedHeight > 0) {
                        if (cell.getHeight() > currentMaxHeight) {
                            tly = cell.getTop() + yPos - cell.getEffectivePaddingTop();
                            bry = cell.getTop() + yPos - currentMaxHeight + cell.getEffectivePaddingBottom();
                        }
                    }
                    if ((tly > bry || ct.zeroHeightElement()) && leftLimit < rightLimit) {
                        ct.setSimpleColumn(leftLimit, bry - 0.001f, rightLimit, tly);
                        if (cell.getRotation() == 180) {
                            float shx = leftLimit + rightLimit;
                            float shy = yPos + yPos - currentMaxHeight + cell.getEffectivePaddingBottom()
                                    - cell.getEffectivePaddingTop();
                            saveAndRotateCanvases(canvases, -1, 0, 0, -1, shx, shy);
                        }
                        try {
                            ct.go();
                        } catch (DocumentException e) {
                            throw new ExceptionConverter(e);
                        } finally {
                            if (cell.getRotation() == 180) {
                                restoreCanvases(canvases);
                            }
                        }
                    }
                }
            }
            PdfPCellEvent evt = cell.getCellEvent();
            if (evt != null) {
                Rectangle rect = new Rectangle(cell.getLeft() + xPos, cell.getTop()
                        + yPos - currentMaxHeight, cell.getRight() + xPos, cell.getTop()
                        + yPos);
                evt.cellLayout(cell, rect, canvases);
            }
        }
    }

    /**
     * Checks if the dimensions of the columns were calculated.
     *
     * @return true if the dimensions of the columns were calculated
     */
    public boolean isCalculated() {
        return calculated;
    }

    /**
     * Gets the maximum height of the row (i.e. of the 'highest' cell).
     *
     * @return the maximum height of the row
     */
    public float getMaxHeights() {
        if (calculated) {
            return maxHeight;
        }
        return calculateHeights();
    }

    /**
     * Changes the maximum height of the row (to make it higher). (added by Jin-Hsia Yang)
     *
     * @param maxHeight the new maximum height
     */
    public void setMaxHeights(float maxHeight) {
        this.maxHeight = maxHeight;
    }

    //end add

    float[] getEventWidth(float xPos) {
        int n = 0;
        for (PdfPCell cell1 : cells) {
            if (cell1 != null) {
                ++n;
            }
        }
        float[] width = new float[n + 1];
        n = 0;
        width[n++] = xPos;
        for (PdfPCell cell : cells) {
            if (cell != null) {
                width[n] = width[n - 1] + cell.getWidth();
                ++n;
            }
        }
        return width;
    }

    /**
     * Splits a row to newHeight. The returned row is the remainder. It will return null if the newHeight was so small
     * that only an empty row would result.
     *
     * @param rowIndex   the row index
     * @param table      the PdfTable to get the row from
     * @param new_height the new height
     * @return the remainder row or null if the newHeight was so small that only an empty row would result
     */
    public PdfPRow splitRow(PdfPTable table, int rowIndex, float new_height) {
        PdfPCell[] newCells = new PdfPCell[cells.length];
        float[] fixHs = new float[cells.length];
        float[] minHs = new float[cells.length];
        boolean[] movedCells = new boolean[cells.length];
        boolean allEmpty = true;
        for (int k = 0; k < cells.length; ++k) {
            float newHeight = new_height;
            PdfPCell cell = cells[k];
            if (cell == null) {
                if (table.rowSpanAbove(rowIndex, k)) {
                    // the cell starts in a row above; on this page it has the height of the rows from that row up to
                    // this one, and new_height of this row
                    int index = rowIndex - 1;
                    newHeight += table.getRowHeight(index);
                    while (table.rowSpanAbove(index, k)) {
                        newHeight += table.getRowHeight(--index);
                    }
                    PdfPRow row = table.getRow(index);
                    if (row != null && row.getCells()[k] != null) {
                        newCells[k] = new PdfPCell(row.getCells()[k]);
                        newCells[k].consumeHeight(newHeight);
                        newCells[k].setRowspan(row.getCells()[k].getRowspan() - rowIndex + index);
                        allEmpty = false;
                    }
                }
                continue;
            }
            fixHs[k] = cell.getFixedHeight();
            minHs[k] = cell.getMinimumHeight();
            Image img = cell.getImage();
            PdfPCell newCell = new PdfPCell(cell);
            if (img != null) {
                if (newHeight > cell.getEffectivePaddingBottom() + cell.getEffectivePaddingTop() + 2) {
                    newCell.setPhrase(null);
                    allEmpty = false;
                } else {
                    movedCells[k] = true;
                }
            } else {
                float y;
                ColumnText ct = ColumnText.duplicate(cell.getColumn());
                float left = cell.getLeft() + cell.getEffectivePaddingLeft();
                float top = cell.getTop() - cell.getEffectivePaddingTop();
                float bottom = cell.getTop() + cell.getEffectivePaddingBottom() - newHeight;
                float right = cell.getRight() - cell.getEffectivePaddingRight();
                y = switch (cell.getRotation()) {
                    case 90, 270 -> setColumn(ct, bottom, left, top, right);
                    // with the same tolerance as writeCells, so that the cell is split after the lines it writes
                    default -> setColumn(ct, left, bottom - 0.001f, cell.isNoWrap() ? RIGHT_LIMIT : right, top);
                };
                int status;
                try {
                    status = ct.go(true);
                } catch (DocumentException e) {
                    throw new ExceptionConverter(e);
                }
                boolean thisEmpty = (ct.getYLine() == y);
                if (thisEmpty) {
                    newCell.setColumn(ColumnText.duplicate(cell.getColumn()));
                    ct.setFilledWidth(0);
                    movedCells[k] = true;
                } else if ((status & ColumnText.NO_MORE_TEXT) == 0) {
                    newCell.setColumn(ct);
                    ct.setFilledWidth(0);
                } else {
                    newCell.setPhrase(null);
                }
                allEmpty = (allEmpty && thisEmpty);
            }
            newCells[k] = newCell;
            cell.setFixedHeight(newHeight);
        }
        if (allEmpty) {
            for (int k = 0; k < cells.length; ++k) {
                PdfPCell cell = cells[k];
                if (cell == null) {
                    continue;
                }
                if (fixHs[k] > 0) {
                    cell.setFixedHeight(fixHs[k]);
                } else {
                    cell.setMinimumHeight(minHs[k]);
                }
            }
            return null;
        }
        // the row is split because of the rest of a cell with a rowspan or of another cell, so a cell of which
        // nothing fits is written in the remainder only, and the row is not higher than the height it has on the page
        for (int k = 0; k < cells.length; ++k) {
            if (movedCells[k]) {
                cells[k].setPhrase(null);
            }
        }
        calculateHeights();
        maxHeight = Math.min(maxHeight, Math.max(new_height, 0));
        PdfPRow split = new PdfPRow(newCells);
        split.widths = widths.clone();
        split.calculateHeights();
        split.fitRowspanRemainders(table, rowIndex);
        return split;
    }

    /**
     * Makes this row, the remainder of a split row, high enough for the rest of the cells with a rowspan that still
     * reach the rows after it. The heights of these rows were calculated for the whole cell, before a part of it was
     * written on the page before, and they can be too small for the rest of it.
     *
     * @param table    the table of the row that was split
     * @param rowIndex the index of the row that was split; the rows after it follow this row
     */
    private void fitRowspanRemainders(PdfPTable table, int rowIndex) {
        float extra = 0;
        for (PdfPCell cell : cells) {
            if (cell == null || cell.getRowspan() <= 1) {
                continue;
            }
            float available = maxHeight;
            int stop = Math.min(rowIndex + cell.getRowspan(), table.size());
            for (int k = rowIndex + 1; k < stop; k++) {
                available += table.getRowHeight(k);
            }
            extra = Math.max(extra, cell.getMaxHeight() - available);
        }
        if (extra > 0) {
            maxHeight += extra;
        }
    }

    /**
     * Returns the array of cells in the row. Please be extremely careful with this method. Use the cells as read only
     * objects.
     *
     * @return an array of cells
     * @since 2.1.1
     */
    public PdfPCell[] getCells() {
        return cells;
    }
}
