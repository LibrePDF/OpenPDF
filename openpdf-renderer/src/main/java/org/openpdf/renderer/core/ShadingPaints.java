/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import java.awt.Color;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.Paint;
import java.awt.RadialGradientPaint;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;

import org.openpdf.text.pdf.PRIndirectReference;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfBoolean;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;

/**
 * Turns shading dictionaries (PDF 32000-1, section 8.7.4) into Java2D paints.
 *
 * <p>Axial shadings (type 2) and radial shadings (type 3) are supported. The function of the shading is
 * sampled at a fixed number of points, and Java2D interpolates between them. Function-based shadings (type 1)
 * and the mesh shadings (types 4 to 7) are not supported.</p>
 *
 * <p>A radial shading is drawn exactly when its circles have the same centre or when the first circle is a
 * point. In the other cases it is an approximation, with the focus of the gradient at the centre of the first
 * circle.</p>
 */
final class ShadingPaints {

    /**
     * The number of parts that a shading is divided into. The function is evaluated at the ends of every part.
     */
    private static final int STEPS = 48;

    /**
     * The distance between two stops of a gradient that Java2D still accepts as different.
     */
    private static final float EPSILON = 1e-4f;

    private static final Color TRANSPARENT = new Color(0, 0, 0, 0);

    private static final PdfName SEPARATION = new PdfName("Separation");
    private static final PdfName ICC_BASED = new PdfName("ICCBased");
    private static final PdfName CAL_GRAY = new PdfName("CalGray");
    private static final PdfName CAL_RGB = new PdfName("CalRGB");
    private static final PdfName LAB = new PdfName("Lab");
    private static final PdfName ALTERNATE = new PdfName("Alternate");
    private static final PdfName WHITE_POINT = new PdfName("WhitePoint");
    private static final PdfName DEVICE_GRAY_SHORT = new PdfName("G");
    private static final PdfName DEVICE_RGB_SHORT = new PdfName("RGB");
    private static final PdfName DEVICE_CMYK_SHORT = new PdfName("CMYK");

    private ShadingPaints() {
    }

    /**
     * Creates the paint for a shading, in the coordinate space of the shading.
     *
     * @param shading the shading dictionary
     * @return the paint, or {@code null} if the shading is of a type that is not supported or is malformed
     */
    static Paint paintFor(PdfDictionary shading) {
        try {
            return create(shading);
        } catch (RuntimeException e) {
            // values that Java2D does not accept, such as coordinates that are not numbers
            return null;
        }
    }

    private static Paint create(PdfDictionary shading) {
        PdfNumber type = shading.getAsNumber(PdfName.SHADINGTYPE);
        PdfArray coords = shading.getAsArray(PdfName.COORDS);
        PdfFunction function = PdfFunction.of(shading.get(PdfName.FUNCTION));
        if (type == null || coords == null || function == null) {
            return null;
        }
        float t0 = 0f;
        float t1 = 1f;
        PdfArray domain = shading.getAsArray(PdfName.DOMAIN);
        if (domain != null && domain.size() >= 2) {
            t0 = OpenPdfCorePageRenderer.floatAt(domain, 0);
            t1 = OpenPdfCorePageRenderer.floatAt(domain, 1);
        }
        boolean extendStart = false;
        boolean extendEnd = false;
        PdfArray extend = shading.getAsArray(PdfName.EXTEND);
        if (extend != null && extend.size() >= 2) {
            extendStart = isTrue(extend.getDirectObject(0));
            extendEnd = isTrue(extend.getDirectObject(1));
        }
        PdfObject colorSpace = direct(shading.get(PdfName.COLORSPACE));
        Color[] samples = new Color[STEPS + 1];
        for (int k = 0; k <= STEPS; k++) {
            float t = t0 + (t1 - t0) * k / STEPS;
            samples[k] = colorOf(colorSpace, function.evaluate(t), 0);
        }
        switch (type.intValue()) {
            case 2 -> {
                return coords.size() < 4 ? null : axial(coords, samples, extendStart, extendEnd);
            }
            case 3 -> {
                return coords.size() < 6 ? null : radial(coords, samples, extendStart, extendEnd);
            }
            default -> {
                return null;
            }
        }
    }

    private static Paint axial(PdfArray coords, Color[] samples, boolean extendStart, boolean extendEnd) {
        Point2D start = new Point2D.Float(OpenPdfCorePageRenderer.floatAt(coords, 0),
                OpenPdfCorePageRenderer.floatAt(coords, 1));
        Point2D end = new Point2D.Float(OpenPdfCorePageRenderer.floatAt(coords, 2),
                OpenPdfCorePageRenderer.floatAt(coords, 3));
        if (start.equals(end)) {
            return null;
        }
        Stops stops = new Stops();
        stops.addSamples(samples, 0f, extendStart, extendEnd);
        return new LinearGradientPaint(start, end, stops.fractions(), stops.colors(), CycleMethod.NO_CYCLE);
    }

    private static Paint radial(PdfArray coords, Color[] samples, boolean extendStart, boolean extendEnd) {
        float[] first = {OpenPdfCorePageRenderer.floatAt(coords, 0), OpenPdfCorePageRenderer.floatAt(coords, 1),
                OpenPdfCorePageRenderer.floatAt(coords, 2)};
        float[] second = {OpenPdfCorePageRenderer.floatAt(coords, 3), OpenPdfCorePageRenderer.floatAt(coords, 4),
                OpenPdfCorePageRenderer.floatAt(coords, 5)};
        if (first[2] < 0 || second[2] < 0) {
            return null;
        }
        if (second[2] < first[2]) {
            // Java2D draws from the inside to the outside: swap the circles and turn the colours around
            return outwardRadial(second, first, reversed(samples), extendEnd, extendStart);
        }
        return outwardRadial(first, second, samples, extendStart, extendEnd);
    }

    /**
     * Makes the paint for a radial shading whose second circle is not smaller than its first.
     *
     * @param innerCircle the centre and the radius of the circle where the colours start
     * @param outerCircle the centre and the radius of the circle where the colours end
     * @param samples     the colours from the inner to the outer circle
     * @param extendInner whether the inside of the inner circle is painted
     * @param extendOuter whether the outside of the outer circle is painted
     */
    private static Paint outwardRadial(float[] innerCircle, float[] outerCircle, Color[] samples,
            boolean extendInner,
            boolean extendOuter) {
        float x0 = innerCircle[0];
        float y0 = innerCircle[1];
        float r0 = innerCircle[2];
        float x1 = outerCircle[0];
        float y1 = outerCircle[1];
        float r1 = outerCircle[2];
        boolean extendStart = extendInner;
        boolean extendEnd = extendOuter;
        if (r1 <= 0) {
            return null;
        }
        Stops stops = new Stops();
        // the part of the outer radius that lies inside the inner circle
        float inner = r0 / r1;
        if (inner > EPSILON) {
            stops.add(0f, extendStart ? samples[0] : TRANSPARENT);
            if (!extendStart) {
                stops.add(inner - EPSILON / 2, TRANSPARENT);
            }
        }
        // the area inside the inner circle has its stops by now, or the inner circle is a point
        stops.addSamples(samples, inner, true, extendEnd);
        return new RadialGradientPaint(new Point2D.Float(x1, y1), r1, new Point2D.Float(x0, y0),
                stops.fractions(), stops.colors(), CycleMethod.NO_CYCLE);
    }

    private static Color[] reversed(Color[] samples) {
        Color[] turned = new Color[samples.length];
        for (int k = 0; k < samples.length; k++) {
            turned[k] = samples[samples.length - 1 - k];
        }
        return turned;
    }

    private static boolean isTrue(PdfObject object) {
        return object instanceof PdfBoolean flag && flag.booleanValue();
    }

    private static PdfObject direct(PdfObject object) {
        return object instanceof PRIndirectReference reference ? PdfReader.getPdfObject(reference) : object;
    }

    /**
     * Converts colour components to a colour.
     *
     * @param colorSpace the colour space, a name or an array, already resolved
     * @param components the components of the colour in that colour space
     * @param depth      how many colour spaces led to this one
     * @return the colour; black if the colour space is not known and the number of components says nothing
     */
    static Color colorOf(PdfObject colorSpace, float[] components, int depth) {
        if (colorSpace instanceof PdfArray array && !array.isEmpty() && depth < 4) {
            PdfObject head = array.getDirectObject(0);
            if (LAB.equals(head) && components.length >= 3) {
                return OpenPdfCorePageRenderer.labToRgb(whitePoint(array), components[0], components[1],
                        components[2]);
            }
            if (SEPARATION.equals(head) && array.size() >= 4 && components.length >= 1) {
                return separation(array, components[0], depth);
            }
            if (ICC_BASED.equals(head) && array.size() >= 2 && direct(array.getPdfObject(1)) instanceof PRStream profile
                    && !isDeviceCount(components.length)) {
                return colorOf(direct(profile.get(ALTERNATE)), components, depth + 1);
            }
            if (array.size() == 1 || CAL_GRAY.equals(head) || CAL_RGB.equals(head) || ICC_BASED.equals(head)) {
                return byCount(components);
            }
        }
        if (colorSpace instanceof PdfName name) {
            return named(name, components);
        }
        return byCount(components);
    }

    private static Color separation(PdfArray array, float tint, int depth) {
        PdfFunction transform = PdfFunction.of(array.getPdfObject(3));
        if (transform == null) {
            // no tint transform that can be evaluated: a full tint is drawn dark
            return OpenPdfCorePageRenderer.gray(1f - tint);
        }
        return colorOf(direct(array.getPdfObject(2)), transform.evaluate(tint), depth + 1);
    }

    private static float[] whitePoint(PdfArray lab) {
        if (lab.size() >= 2 && lab.getDirectObject(1) instanceof PdfDictionary parameters) {
            PdfArray white = parameters.getAsArray(WHITE_POINT);
            if (white != null && white.size() >= 3) {
                return new float[]{OpenPdfCorePageRenderer.floatAt(white, 0),
                        OpenPdfCorePageRenderer.floatAt(white, 1), OpenPdfCorePageRenderer.floatAt(white, 2)};
            }
        }
        return new float[0];
    }

    private static Color named(PdfName name, float[] components) {
        if ((PdfName.DEVICEGRAY.equals(name) || DEVICE_GRAY_SHORT.equals(name)) && components.length >= 1) {
            return OpenPdfCorePageRenderer.gray(components[0]);
        }
        if ((PdfName.DEVICERGB.equals(name) || DEVICE_RGB_SHORT.equals(name)) && components.length >= 3) {
            return OpenPdfCorePageRenderer.rgb(components[0], components[1], components[2]);
        }
        if ((PdfName.DEVICECMYK.equals(name) || DEVICE_CMYK_SHORT.equals(name)) && components.length >= 4) {
            return OpenPdfCorePageRenderer.cmyk(components[0], components[1], components[2], components[3]);
        }
        return byCount(components);
    }

    private static boolean isDeviceCount(int count) {
        return count == 1 || count == 3 || count == 4;
    }

    private static Color byCount(float[] components) {
        switch (components.length) {
            case 1 -> {
                return OpenPdfCorePageRenderer.gray(components[0]);
            }
            case 3 -> {
                return OpenPdfCorePageRenderer.rgb(components[0], components[1], components[2]);
            }
            case 4 -> {
                return OpenPdfCorePageRenderer.cmyk(components[0], components[1], components[2], components[3]);
            }
            default -> {
                return Color.BLACK;
            }
        }
    }

    /**
     * The stops of a gradient. Java2D wants them between 0 and 1 and strictly increasing.
     */
    private static final class Stops {

        private final List<Float> fractions = new ArrayList<>();
        private final List<Color> colors = new ArrayList<>();

        void add(float fraction, Color color) {
            float last = fractions.isEmpty() ? -1f : fractions.get(fractions.size() - 1);
            float next = Math.max(fraction, last < 0f ? 0f : last + EPSILON / 4);
            if (next > 1f) {
                return;
            }
            fractions.add(next);
            colors.add(color);
        }

        /**
         * Adds the colours of a shading between a fraction and 1.
         *
         * @param samples    the colours at equal distances
         * @param from       the fraction of the first colour
         * @param paintStart whether the area before the first colour is painted; if not, a transparent stop
         *                   is put in front of it, unless the caller has dealt with that area
         * @param paintEnd   whether the area after the last colour is painted with that colour
         */
        void addSamples(Color[] samples, float from, boolean paintStart, boolean paintEnd) {
            float first = from;
            if (!paintStart) {
                add(first, TRANSPARENT);
                first += EPSILON;
            }
            float last = paintEnd ? 1f : 1f - EPSILON;
            for (int k = 0; k < samples.length; k++) {
                add(first + (last - first) * k / (samples.length - 1), samples[k]);
            }
            if (!paintEnd) {
                add(1f, TRANSPARENT);
            }
        }

        float[] fractions() {
            float[] values = new float[fractions.size()];
            for (int k = 0; k < values.length; k++) {
                values[k] = fractions.get(k);
            }
            return values;
        }

        Color[] colors() {
            return colors.toArray(new Color[0]);
        }
    }
}
