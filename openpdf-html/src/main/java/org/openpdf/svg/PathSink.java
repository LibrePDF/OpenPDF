package org.openpdf.svg;

/**
 * Receives the segments of a path, in the user units of the SVG.
 */
interface PathSink {

    void moveTo(double x, double y);

    void lineTo(double x, double y);

    void curveTo(double x1, double y1, double x2, double y2, double x3, double y3);

    void closePath();
}
