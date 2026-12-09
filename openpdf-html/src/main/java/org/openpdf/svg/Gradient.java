package org.openpdf.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * A linear or radial gradient, read from a {@code linearGradient} or {@code radialGradient} element and the
 * gradients that it refers to with {@code href}, from which it inherits attributes and stops.
 *
 * <p>The gradient is painted with {@code spreadMethod="pad"}; {@code reflect} and {@code repeat} are painted as
 * {@code pad}. The opacity of the stops is averaged into one opacity for the whole gradient.
 */
final class Gradient {

    /**
     * The most gradients that are followed through {@code href}.
     */
    private static final int MAX_REFERENCES = 8;
    private static final int MAX_STOPS = 1_000;

    private final boolean radial;
    private final boolean objectBoundingBox;
    private final double[] transform;
    private final double[] coords;
    private final double[] offsets;
    private final int[][] colors;
    private final double opacity;

    private Gradient(boolean radial, boolean objectBoundingBox, double[] transform, double[] coords,
            double[] offsets, int[][] colors, double opacity) {
        this.radial = radial;
        this.objectBoundingBox = objectBoundingBox;
        this.transform = transform;
        this.coords = coords;
        this.offsets = offsets;
        this.colors = colors;
        this.opacity = opacity;
    }

    /** Tells whether the gradient is radial. */
    boolean radial() {
        return radial;
    }

    /** Tells whether the coordinates are fractions of the bounding box of the painted shape. */
    boolean objectBoundingBox() {
        return objectBoundingBox;
    }

    /**
     * Returns the {@code gradientTransform}.
     */
    double[] transform() {
        return transform.clone();
    }

    /**
     * Returns {@code x1 y1 x2 y2} of a linear gradient, or {@code fx fy fr cx cy r} of a radial gradient.
     */
    double[] coords() {
        return coords.clone();
    }

    /** Returns the offsets of the stops, from 0 to 1, in increasing order. */
    double[] offsets() {
        return offsets.clone();
    }

    /** Returns the RGB colors of the stops, from 0 to 255. */
    int[][] colors() {
        return colors.clone();
    }

    /** Returns the average opacity of the stops. */
    double opacity() {
        return opacity;
    }

    /**
     * Reads a gradient.
     *
     * @param element the {@code linearGradient} or {@code radialGradient} element
     * @param ids     finds the elements that {@code href} refers to
     * @param style   the style of the painted element, for {@code currentColor} and the viewport
     * @return the gradient, or {@code null} if it has no stops
     */
    static @Nullable Gradient of(Element element, Function<String, @Nullable Element> ids, SvgStyle style) {
        List<Element> chain = chain(element, ids);
        boolean radial = SvgStyle.localName(element).equals("radialgradient");
        boolean boundingBox = !"userSpaceOnUse".equals(attribute(chain, "gradientUnits"));
        String transformValue = attribute(chain, "gradientTransform");
        double[] transform = transformValue == null ? SvgValues.Matrix.IDENTITY : SvgValues.transform(transformValue);
        List<double[]> stops = stops(chain, style);
        if (stops.isEmpty()) {
            return null;
        }
        double[] coords = radial ? radialCoords(chain, style, boundingBox) : linearCoords(chain, style, boundingBox);
        if (isDegenerate(radial, coords)) {
            // SVG paints the area in the color of the last stop.
            stops = List.of(stops.getLast());
            coords = radial ? new double[] {0, 0, 0, 0, 0, 1} : new double[] {0, 0, 1, 0};
        }
        double[] offsets = new double[stops.size()];
        int[][] colors = new int[stops.size()][];
        double opacity = 0;
        for (int i = 0; i < offsets.length; i++) {
            double[] stop = stops.get(i);
            offsets[i] = stop[0];
            colors[i] = new int[] {(int) stop[1], (int) stop[2], (int) stop[3]};
            opacity += stop[4];
        }
        return new Gradient(radial, boundingBox, transform, coords, offsets, colors, opacity / offsets.length);
    }

    /** Returns the gradient and the gradients it refers to, without loops. */
    private static List<Element> chain(Element element, Function<String, @Nullable Element> ids) {
        List<Element> chain = new ArrayList<>();
        Element current = element;
        while (current != null && chain.size() < MAX_REFERENCES && !chain.contains(current)) {
            chain.add(current);
            String href = SvgStyle.href(current);
            current = href != null && href.startsWith("#") ? ids.apply(href.substring(1)) : null;
            if (current != null && !SvgStyle.localName(current).endsWith("gradient")) {
                current = null;
            }
        }
        return chain;
    }

    private static @Nullable String attribute(List<Element> chain, String name) {
        for (Element element : chain) {
            String value = SvgStyle.attribute(element, name);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /** Returns the stops of the first gradient of the chain that has any, as {offset, r, g, b, opacity}. */
    private static List<double[]> stops(List<Element> chain, SvgStyle style) {
        List<double[]> stops = new ArrayList<>();
        for (Element gradient : chain) {
            double previous = 0;
            for (Node n = gradient.getFirstChild(); n != null && stops.size() < MAX_STOPS; n = n.getNextSibling()) {
                if (n instanceof Element stop && SvgStyle.localName(stop).equals("stop")) {
                    double[] values = stop(stop, style, previous);
                    previous = values[0];
                    stops.add(values);
                }
            }
            if (!stops.isEmpty()) {
                return stops;
            }
        }
        return stops;
    }

    private static double[] stop(Element stop, SvgStyle style, double previous) {
        var declarations = SvgStyle.declarations(stop);
        double offset = SvgValues.length(SvgStyle.attribute(stop, "offset"), 1, 0);
        offset = Math.clamp(Double.isNaN(offset) ? 0 : offset, previous, 1);
        int[] color = SvgValues.color(declarations.getOrDefault("stop-color", "black").strip(), style.color);
        if (color == null) {
            color = new int[] {0, 0, 0};
        }
        double opacity = SvgValues.length(declarations.get("stop-opacity"), 1, 0);
        opacity = Double.isNaN(opacity) ? 1 : Math.clamp(opacity, 0, 1);
        return new double[] {offset, color[0], color[1], color[2], opacity};
    }

    private static double[] linearCoords(List<Element> chain, SvgStyle style, boolean boundingBox) {
        return new double[] {
                length(chain, "x1", style, boundingBox, style.viewportWidth, 0),
                length(chain, "y1", style, boundingBox, style.viewportHeight, 0),
                length(chain, "x2", style, boundingBox, style.viewportWidth, 1),
                length(chain, "y2", style, boundingBox, style.viewportHeight, 0)};
    }

    private static double[] radialCoords(List<Element> chain, SvgStyle style, boolean boundingBox) {
        double cx = length(chain, "cx", style, boundingBox, style.viewportWidth, 0.5);
        double cy = length(chain, "cy", style, boundingBox, style.viewportHeight, 0.5);
        double r = length(chain, "r", style, boundingBox, style.viewportDiagonal(), 0.5);
        double fx = attribute(chain, "fx") == null ? cx
                : length(chain, "fx", style, boundingBox, style.viewportWidth, 0.5);
        double fy = attribute(chain, "fy") == null ? cy
                : length(chain, "fy", style, boundingBox, style.viewportHeight, 0.5);
        double fr = length(chain, "fr", style, boundingBox, style.viewportDiagonal(), 0);
        // As in SVG 1.1, a focal point outside the circle is moved onto it.
        double distance = Math.hypot(fx - cx, fy - cy);
        if (r > 0 && distance > r * 0.999) {
            fx = cx + (fx - cx) * r * 0.999 / distance;
            fy = cy + (fy - cy) * r * 0.999 / distance;
        }
        return new double[] {fx, fy, Math.clamp(fr, 0, Math.max(0, r)), cx, cy, r};
    }

    /**
     * Returns a coordinate. With bounding box units it is a fraction, also when written as a percentage; otherwise
     * it is a length in the user space, and percentages refer to the viewport.
     *
     * @param defaultFraction the default value, as a fraction of the bounding box or the viewport
     */
    private static double length(List<Element> chain, String name, SvgStyle style, boolean boundingBox,
            double reference, double defaultFraction) {
        String value = attribute(chain, name);
        double result = boundingBox ? SvgValues.length(value, 1, style.fontSize)
                : SvgValues.length(value, reference, style.fontSize);
        if (Double.isNaN(result)) {
            return boundingBox ? defaultFraction : defaultFraction * reference;
        }
        return result;
    }

    private static boolean isDegenerate(boolean radial, double[] coords) {
        if (radial) {
            return coords[5] <= 0 || Double.isNaN(coords[5]);
        }
        return coords[0] == coords[2] && coords[1] == coords[3];
    }
}
