package org.openpdf.svg;

import org.jspecify.annotations.Nullable;

/**
 * Collects the bounding box of path segments. The control points of curves are included, which makes the box of
 * some curves slightly larger than the curves, but never smaller.
 */
final class BoundsSink implements PathSink {

    private double minX = Double.POSITIVE_INFINITY;
    private double minY = Double.POSITIVE_INFINITY;
    private double maxX = Double.NEGATIVE_INFINITY;
    private double maxY = Double.NEGATIVE_INFINITY;

    @Override
    public void moveTo(double x, double y) {
        add(x, y);
    }

    @Override
    public void lineTo(double x, double y) {
        add(x, y);
    }

    @Override
    public void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
        add(x1, y1);
        add(x2, y2);
        add(x3, y3);
    }

    @Override
    public void closePath() {
        // Closing a path adds no point.
    }

    private void add(double x, double y) {
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
    }

    /**
     * Returns the box as {@code {x, y, width, height}}, or {@code null} if no point was added.
     */
    double @Nullable [] box() {
        return minX <= maxX ? new double[] {minX, minY, maxX - minX, maxY - minY} : null;
    }
}
