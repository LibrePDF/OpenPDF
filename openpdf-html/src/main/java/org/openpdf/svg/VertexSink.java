package org.openpdf.svg;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Collects the vertices of a path, where markers are painted, with the direction of the path into and out of each
 * vertex.
 */
final class VertexSink implements PathSink {

    private static final int MAX_VERTICES = 100_000;

    /** The vertices as {x, y, in, out}, with NaN for a direction that is not known yet. */
    private final List<double[]> points = new ArrayList<>();
    private double startX;
    private double startY;
    private int start;

    @Override
    public void moveTo(double x, double y) {
        startX = x;
        startY = y;
        start = points.size();
        add(x, y, Double.NaN);
    }

    @Override
    public void lineTo(double x, double y) {
        double[] last = last();
        if (last == null) {
            return;
        }
        double angle = Math.atan2(y - last[1], x - last[0]);
        last[3] = angle;
        add(x, y, angle);
    }

    @Override
    public void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
        double[] last = last();
        if (last == null) {
            return;
        }
        last[3] = direction(last[0], last[1], x1, y1, x2, y2, x3, y3);
        double back = direction(x3, y3, x2, y2, x1, y1, last[0], last[1]);
        add(x3, y3, Math.atan2(-Math.sin(back), -Math.cos(back)));
    }

    @Override
    public void closePath() {
        double[] last = last();
        if (last == null || start >= points.size()) {
            return;
        }
        if (last[0] != startX || last[1] != startY) {
            lineTo(startX, startY);
        }
        double[] first = points.get(start);
        double[] end = points.getLast();
        first[2] = end[2];
        end[3] = first[3];
    }

    /** Returns the vertices, with the missing directions of the ends of subpaths filled in. */
    List<Vertex> vertices() {
        List<Vertex> result = new ArrayList<>(points.size());
        for (double[] p : points) {
            double in = Double.isNaN(p[2]) ? p[3] : p[2];
            double out = Double.isNaN(p[3]) ? in : p[3];
            in = Double.isNaN(in) ? 0 : in;
            out = Double.isNaN(out) ? 0 : out;
            result.add(new Vertex(p[0], p[1], in, out));
        }
        return result;
    }

    private double @Nullable [] last() {
        return points.isEmpty() ? null : points.getLast();
    }

    private void add(double x, double y, double inAngle) {
        if (points.size() < MAX_VERTICES) {
            points.add(new double[] {x, y, inAngle, Double.NaN});
        }
    }

    /** Returns the direction from a point to the first of the other points that is not at the same place. */
    private static double direction(double x, double y, double... others) {
        for (int i = 0; i + 1 < others.length; i += 2) {
            if (others[i] != x || others[i + 1] != y) {
                return Math.atan2(others[i + 1] - y, others[i] - x);
            }
        }
        return Double.NaN;
    }

    /**
     * A vertex of a path.
     *
     * @param x        the x coordinate
     * @param y        the y coordinate
     * @param inAngle  the direction of the path into the vertex, in radians
     * @param outAngle the direction of the path out of the vertex, in radians
     */
    record Vertex(double x, double y, double inAngle, double outAngle) {

        /**
         * Returns the direction that markers with {@code orient="auto"} point to: between both directions.
         */
        double bisector() {
            return Math.atan2(Math.sin(inAngle) + Math.sin(outAngle), Math.cos(inAngle) + Math.cos(outAngle));
        }
    }
}
