package org.openpdf.svg;

import org.jspecify.annotations.Nullable;

/**
 * Draws the path data of a {@code <path>} element, the {@code d} attribute, as moves, lines and cubic Bézier curves.
 * Quadratic curves and elliptical arcs are converted to cubic curves. As SVG requires, a path is drawn up to the
 * first error in its data.
 */
final class PathData {

    private final PathSink sink;
    private double x;
    private double y;
    private double startX;
    private double startY;
    /** The second control point of the last cubic curve, or of the last quadratic curve. */
    private double controlX;
    private double controlY;
    private boolean hasCubicControl;
    private boolean hasQuadControl;
    private int segments;

    private PathData(PathSink sink) {
        this.sink = sink;
    }

    /**
     * Draws the path data.
     *
     * @param data the {@code d} attribute
     * @param sink receives the segments
     * @return the number of segments drawn, moves included
     */
    static int draw(String data, PathSink sink) {
        PathData path = new PathData(sink);
        try {
            path.parse(new NumberScanner(data));
        } catch (IllegalArgumentException _) {
            // Invalid path data: SVG renders the path up to the error.
        }
        return path.segments;
    }

    private void parse(NumberScanner in) {
        char command = 0;
        while (in.hasMore()) {
            char c = in.peek();
            if (isCommand(c)) {
                if (command == 0 && c != 'M' && c != 'm') {
                    return;
                }
                command = c;
                in.skip();
            } else if (command == 0 || command == 'Z' || command == 'z' || !in.atNumber()) {
                return;
            }
            command = segment(command, in);
        }
    }

    /** Draws one segment and returns the command that numbers following it without a letter repeat. */
    private char segment(char command, NumberScanner in) {
        boolean relative = Character.isLowerCase(command);
        double dx = relative ? x : 0;
        double dy = relative ? y : 0;
        boolean cubic = false;
        boolean quad = false;
        char next = command;
        switch (Character.toUpperCase(command)) {
            case 'M' -> {
                moveTo(dx + in.next(), dy + in.next());
                next = relative ? 'l' : 'L';
            }
            case 'L' -> lineTo(dx + in.next(), dy + in.next());
            case 'H' -> lineTo(dx + in.next(), y);
            case 'V' -> lineTo(x, dy + in.next());
            case 'C' -> {
                double x1 = dx + in.next();
                double y1 = dy + in.next();
                cubicTo(x1, y1, dx + in.next(), dy + in.next(), dx + in.next(), dy + in.next());
                cubic = true;
            }
            case 'S' -> {
                double x1 = hasCubicControl ? 2 * x - controlX : x;
                double y1 = hasCubicControl ? 2 * y - controlY : y;
                cubicTo(x1, y1, dx + in.next(), dy + in.next(), dx + in.next(), dy + in.next());
                cubic = true;
            }
            case 'Q' -> {
                double qx = dx + in.next();
                double qy = dy + in.next();
                quadTo(qx, qy, dx + in.next(), dy + in.next());
                quad = true;
            }
            case 'T' -> {
                double qx = hasQuadControl ? 2 * x - controlX : x;
                double qy = hasQuadControl ? 2 * y - controlY : y;
                quadTo(qx, qy, dx + in.next(), dy + in.next());
                quad = true;
            }
            case 'A' -> {
                double rx = in.next();
                double ry = in.next();
                double rotation = in.next();
                boolean largeArc = in.nextFlag();
                boolean sweep = in.nextFlag();
                arcTo(rx, ry, rotation, largeArc, sweep, dx + in.next(), dy + in.next());
            }
            case 'Z' -> closePath();
            default -> throw new IllegalArgumentException("Unknown path command " + command);
        }
        hasCubicControl = cubic;
        hasQuadControl = quad;
        return next;
    }

    private void moveTo(double toX, double toY) {
        sink.moveTo(toX, toY);
        segments++;
        x = toX;
        y = toY;
        startX = toX;
        startY = toY;
    }

    private void closePath() {
        sink.closePath();
        segments++;
        x = startX;
        y = startY;
    }

    private void lineTo(double toX, double toY) {
        sink.lineTo(toX, toY);
        segments++;
        x = toX;
        y = toY;
    }

    private void cubicTo(double x1, double y1, double x2, double y2, double toX, double toY) {
        sink.curveTo(x1, y1, x2, y2, toX, toY);
        segments++;
        controlX = x2;
        controlY = y2;
        x = toX;
        y = toY;
    }

    private void quadTo(double qx, double qy, double toX, double toY) {
        sink.curveTo(x + 2.0 / 3 * (qx - x), y + 2.0 / 3 * (qy - y),
                toX + 2.0 / 3 * (qx - toX), toY + 2.0 / 3 * (qy - toY), toX, toY);
        segments++;
        controlX = qx;
        controlY = qy;
        x = toX;
        y = toY;
    }

    /** Draws an elliptical arc as at most four cubic curves, as in the implementation notes of SVG 1.1, F.6. */
    private void arcTo(double radiusX, double radiusY, double rotation, boolean largeArc, boolean sweep,
            double toX, double toY) {
        if (x == toX && y == toY) {
            return;
        }
        Arc arc = radiusX == 0 || radiusY == 0 ? null
                : Arc.of(x, y, toX, toY, Math.abs(radiusX), Math.abs(radiusY), rotation, largeArc, sweep);
        if (arc == null) {
            lineTo(toX, toY);
            return;
        }
        int count = (int) Math.clamp(Math.ceil(Math.abs(arc.sweepAngle) / (Math.PI / 2) - 1e-9), 1, 4);
        double delta = arc.sweepAngle / count;
        double t = 4.0 / 3 * Math.tan(delta / 4);
        for (int i = 0; i < count; i++) {
            double a1 = arc.startAngle + i * delta;
            double a2 = a1 + delta;
            double cos1 = Math.cos(a1);
            double sin1 = Math.sin(a1);
            double cos2 = Math.cos(a2);
            double sin2 = Math.sin(a2);
            double[] c1 = arc.point(cos1 - t * sin1, sin1 + t * cos1);
            double[] c2 = arc.point(cos2 + t * sin2, sin2 - t * cos2);
            double[] end = i == count - 1 ? new double[] {toX, toY} : arc.point(cos2, sin2);
            sink.curveTo(c1[0], c1[1], c2[0], c2[1], end[0], end[1]);
            segments++;
        }
        x = toX;
        y = toY;
    }

    /** An elliptical arc in center parameterization, as in the implementation notes of SVG 1.1, F.6.5. */
    private record Arc(double rx, double ry, double cos, double sin, double centerX, double centerY,
            double startAngle, double sweepAngle) {

        /**
         * Returns the arc from one point to another, or {@code null} if it can't be computed.
         */
        static @Nullable Arc of(double fromX, double fromY, double toX, double toY, double radiusX, double radiusY,
                double rotation, boolean largeArc, boolean sweep) {
            double phi = Math.toRadians(rotation % 360);
            double cos = Math.cos(phi);
            double sin = Math.sin(phi);
            double halfX = (fromX - toX) / 2;
            double halfY = (fromY - toY) / 2;
            double x1 = cos * halfX + sin * halfY;
            double y1 = -sin * halfX + cos * halfY;
            // Radii that are too small are scaled up until the arc reaches the end point.
            double scale = Math.sqrt(Math.max(1, x1 * x1 / (radiusX * radiusX) + y1 * y1 / (radiusY * radiusY)));
            double rx = radiusX * scale;
            double ry = radiusY * scale;
            double numerator = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1;
            double denominator = rx * rx * y1 * y1 + ry * ry * x1 * x1;
            double coefficient = Math.sqrt(Math.max(0, numerator / denominator)) * (largeArc == sweep ? -1 : 1);
            double centerX1 = coefficient * rx * y1 / ry;
            double centerY1 = -coefficient * ry * x1 / rx;
            double startAngle = angle(1, 0, (x1 - centerX1) / rx, (y1 - centerY1) / ry);
            double sweepAngle = sweepAngle(angle((x1 - centerX1) / rx, (y1 - centerY1) / ry,
                    (-x1 - centerX1) / rx, (-y1 - centerY1) / ry), sweep);
            if (!Double.isFinite(startAngle) || !Double.isFinite(sweepAngle)) {
                return null;
            }
            return new Arc(rx, ry, cos, sin, cos * centerX1 - sin * centerY1 + (fromX + toX) / 2,
                    sin * centerX1 + cos * centerY1 + (fromY + toY) / 2, startAngle, sweepAngle);
        }

        /** Returns the point of the ellipse for a point on the unit circle. */
        double[] point(double unitX, double unitY) {
            return new double[] {
                    centerX + cos * rx * unitX - sin * ry * unitY,
                    centerY + sin * rx * unitX + cos * ry * unitY};
        }

        private static double sweepAngle(double angle, boolean sweep) {
            if (!sweep && angle > 0) {
                return angle - 2 * Math.PI;
            }
            return sweep && angle < 0 ? angle + 2 * Math.PI : angle;
        }

        private static double angle(double ux, double uy, double vx, double vy) {
            return Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
        }
    }

    private static boolean isCommand(char c) {
        return "MmLlHhVvCcSsQqTtAaZz".indexOf(c) >= 0;
    }
}
