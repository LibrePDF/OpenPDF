package org.openpdf.svg;

/**
 * Transforms the points of path segments with a matrix before passing them on. PDF can't change the transformation
 * in the middle of a path, so the shapes of a clipping path that have their own transforms are transformed here.
 */
final class TransformingSink implements PathSink {

    private final PathSink target;
    private final double[] m;

    /**
     * Creates the sink.
     *
     * @param target receives the transformed segments
     * @param matrix the transform, as {@code {a, b, c, d, e, f}}
     */
    TransformingSink(PathSink target, double[] matrix) {
        this.target = target;
        this.m = matrix.clone();
    }

    @Override
    public void moveTo(double x, double y) {
        target.moveTo(x(x, y), y(x, y));
    }

    @Override
    public void lineTo(double x, double y) {
        target.lineTo(x(x, y), y(x, y));
    }

    @Override
    public void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
        target.curveTo(x(x1, y1), y(x1, y1), x(x2, y2), y(x2, y2), x(x3, y3), y(x3, y3));
    }

    @Override
    public void closePath() {
        target.closePath();
    }

    private double x(double x, double y) {
        return m[0] * x + m[2] * y + m[4];
    }

    private double y(double x, double y) {
        return m[1] * x + m[3] * y + m[5];
    }
}
