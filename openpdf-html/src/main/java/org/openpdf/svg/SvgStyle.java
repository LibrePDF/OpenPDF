package org.openpdf.svg;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The SVG properties of an element: its presentation attributes and its {@code style} attribute, with the inherited
 * properties taken from its parent.
 */
final class SvgStyle {

    private static final String[] PROPERTIES = {
        "color", "fill", "fill-opacity", "fill-rule", "stroke", "stroke-width", "stroke-opacity", "stroke-linecap",
        "stroke-linejoin", "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", "font-size", "font-family",
        "font-weight", "font-style", "text-anchor", "visibility", "opacity", "display"};

    int[] color;
    int @Nullable [] fill = {0, 0, 0};
    int @Nullable [] stroke;
    double fillOpacity = 1;
    double strokeOpacity = 1;
    /**
     * The product of the {@code opacity} of the element and its ancestors.
     */
    double opacity = 1;
    boolean evenOdd;
    double strokeWidth = 1;
    int lineCap;
    int lineJoin;
    double miterLimit = 4;
    double @Nullable [] dashArray;
    double dashOffset;
    double fontSize = 16;
    String fontFamily = "sans-serif";
    boolean bold;
    boolean italic;
    String textAnchor = "start";
    boolean visible = true;
    boolean displayed = true;
    /** The size of the nearest viewport, for percentages. */
    double viewportWidth;
    double viewportHeight;

    private SvgStyle(int[] color, double viewportWidth, double viewportHeight) {
        this.color = color;
        this.viewportWidth = viewportWidth;
        this.viewportHeight = viewportHeight;
    }

    private SvgStyle(SvgStyle parent) {
        color = parent.color;
        fill = parent.fill;
        stroke = parent.stroke;
        fillOpacity = parent.fillOpacity;
        strokeOpacity = parent.strokeOpacity;
        opacity = parent.opacity;
        evenOdd = parent.evenOdd;
        strokeWidth = parent.strokeWidth;
        lineCap = parent.lineCap;
        lineJoin = parent.lineJoin;
        miterLimit = parent.miterLimit;
        dashArray = parent.dashArray;
        dashOffset = parent.dashOffset;
        fontSize = parent.fontSize;
        fontFamily = parent.fontFamily;
        bold = parent.bold;
        italic = parent.italic;
        textAnchor = parent.textAnchor;
        visible = parent.visible;
        viewportWidth = parent.viewportWidth;
        viewportHeight = parent.viewportHeight;
    }

    static SvgStyle initial(int[] color, double viewportWidth, double viewportHeight) {
        return new SvgStyle(color, viewportWidth, viewportHeight);
    }

    /** Returns this style with another viewport. */
    SvgStyle withViewport(double width, double height) {
        SvgStyle result = new SvgStyle(this);
        result.displayed = displayed;
        result.viewportWidth = width;
        result.viewportHeight = height;
        return result;
    }

    /** The diagonal of the viewport divided by the square root of 2, which percentages of radii refer to. */
    double viewportDiagonal() {
        return Math.hypot(viewportWidth, viewportHeight) / Math.sqrt(2);
    }

    double length(@Nullable String value, double reference, double defaultValue) {
        double result = SvgValues.length(value, reference, fontSize);
        return Double.isNaN(result) ? defaultValue : result;
    }

    /**
     * Returns the style of a child element.
     *
     * @param element the element
     * @param ids     finds the elements that {@code url(#id)} values refer to
     */
    SvgStyle derive(Element element, Function<String, @Nullable Element> ids) {
        SvgStyle result = new SvgStyle(this);
        Map<String, String> values = declarations(element);
        for (String property : PROPERTIES) {
            String value = values.get(property);
            if (value != null && !value.equalsIgnoreCase("inherit")) {
                result.apply(property, value.strip(), ids);
            }
        }
        return result;
    }

    private void apply(String property, String value, Function<String, @Nullable Element> ids) {
        String lower = value.toLowerCase(Locale.ROOT);
        switch (property) {
            case "color" -> {
                int[] c = SvgValues.color(value, color);
                color = c == null ? color : c;
            }
            case "fill" -> fill = paint(value, fill, ids);
            case "stroke" -> stroke = paint(value, stroke, ids);
            case "fill-opacity" -> fillOpacity = opacity(value, fillOpacity);
            case "stroke-opacity" -> strokeOpacity = opacity(value, strokeOpacity);
            case "opacity" -> opacity *= opacity(value, 1);
            case "fill-rule" -> evenOdd = lower.equals("evenodd");
            case "stroke-width" -> strokeWidth = Math.max(0, length(value, viewportDiagonal(), strokeWidth));
            case "stroke-linecap" -> lineCap = switch (lower) {
                case "round" -> 1;
                case "square" -> 2;
                default -> 0;
            };
            case "stroke-linejoin" -> lineJoin = switch (lower) {
                case "round" -> 1;
                case "bevel" -> 2;
                default -> 0;
            };
            case "stroke-miterlimit" -> miterLimit = Math.max(1, length(value, 0, miterLimit));
            case "stroke-dasharray" -> dashArray = dashArray(value);
            case "stroke-dashoffset" -> dashOffset = length(value, viewportDiagonal(), dashOffset);
            case "font-size" -> fontSize = Math.max(0, length(value, fontSize, fontSize));
            case "font-family" -> fontFamily = value;
            case "font-weight" -> bold = lower.equals("bold") || lower.equals("bolder")
                    || lower.matches("[6-9]00");
            case "font-style" -> italic = lower.equals("italic") || lower.equals("oblique");
            case "text-anchor" -> textAnchor = lower;
            case "visibility" -> visible = lower.equals("visible");
            case "display" -> displayed = !lower.equals("none");
            default -> {
            }
        }
    }

    private int @Nullable [] paint(String value, int @Nullable [] current, Function<String, @Nullable Element> ids) {
        if (value.equalsIgnoreCase("none")) {
            return null;
        }
        if (value.startsWith("url(")) {
            int end = value.indexOf(')');
            if (end < 0) {
                return current;
            }
            String reference = value.substring(4, end).strip().replace("\"", "").replace("'", "");
            Element target = reference.startsWith("#") ? ids.apply(reference.substring(1)) : null;
            if (target != null) {
                int[] gradient = gradientColor(target, ids);
                if (gradient != null) {
                    return gradient;
                }
            }
            String fallback = value.substring(end + 1).strip();
            return fallback.isEmpty() ? null : paint(fallback, current, ids);
        }
        int[] c = SvgValues.color(value, color);
        return c == null ? current : c;
    }

    /**
     * Returns the average color of the stops of a gradient: gradients are drawn in one color. The stops may come
     * from the gradient that the gradient refers to.
     */
    private int @Nullable [] gradientColor(Element gradient, Function<String, @Nullable Element> ids) {
        Element current = gradient;
        for (int hops = 0; hops < 4 && current != null; hops++) {
            String name = localName(current);
            if (!name.equals("lineargradient") && !name.equals("radialgradient")) {
                return null;
            }
            int[] sum = new int[3];
            int count = 0;
            for (Node n = current.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n instanceof Element stop && localName(stop).equals("stop")) {
                    String value = declarations(stop).getOrDefault("stop-color", "black");
                    int[] c = SvgValues.color(value, color);
                    if (c != null) {
                        sum[0] += c[0];
                        sum[1] += c[1];
                        sum[2] += c[2];
                        count++;
                    }
                }
            }
            if (count > 0) {
                return new int[] {sum[0] / count, sum[1] / count, sum[2] / count};
            }
            String href = href(current);
            current = href != null && href.startsWith("#") ? ids.apply(href.substring(1)) : null;
        }
        return null;
    }

    private static double opacity(String value, double defaultValue) {
        double result = SvgValues.length(value, 1, 0);
        return Double.isNaN(result) ? defaultValue : Math.clamp(result, 0, 1);
    }

    private double @Nullable [] dashArray(String value) {
        if (value.equalsIgnoreCase("none")) {
            return null;
        }
        String[] parts = value.split("[\\s,]+");
        double[] result = new double[parts.length % 2 == 0 ? parts.length : parts.length * 2];
        double total = 0;
        for (int i = 0; i < result.length; i++) {
            double dash = SvgValues.length(parts[i % parts.length], viewportDiagonal(), fontSize);
            if (Double.isNaN(dash) || dash < 0) {
                return null;
            }
            result[i] = dash;
            total += dash;
        }
        return total > 0 ? result : null;
    }

    /** Returns the presentation attributes of an element, overridden by the declarations of its style attribute. */
    static Map<String, String> declarations(Element element) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String property : PROPERTIES) {
            String value = attribute(element, property);
            if (value != null) {
                result.put(property, value);
            }
        }
        String stopColor = attribute(element, "stop-color");
        if (stopColor != null) {
            result.put("stop-color", stopColor);
        }
        String style = attribute(element, "style");
        if (style != null) {
            for (String declaration : style.split(";")) {
                int colon = declaration.indexOf(':');
                if (colon > 0) {
                    String value = declaration.substring(colon + 1).replace("!important", "").strip();
                    result.put(declaration.substring(0, colon).strip().toLowerCase(Locale.ROOT), value);
                }
            }
        }
        return result;
    }

    /**
     * Returns an attribute. The HTML parser stores attribute names in lower case, so {@code viewBox} is also looked
     * up as {@code viewbox}.
     */
    static @Nullable String attribute(Element element, String name) {
        if (element.hasAttribute(name)) {
            return element.getAttribute(name);
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return !lower.equals(name) && element.hasAttribute(lower) ? element.getAttribute(lower) : null;
    }

    /**
     * Returns the {@code href} or {@code xlink:href} attribute.
     */
    static @Nullable String href(Element element) {
        String href = attribute(element, "href");
        return href != null ? href.strip() : attribute(element, "xlink:href");
    }

    /** Returns the name of an element in lower case, without a prefix. */
    static String localName(Element element) {
        String name = element.getLocalName() != null ? element.getLocalName() : element.getNodeName();
        int colon = name.indexOf(':');
        return (colon >= 0 ? name.substring(colon + 1) : name).toLowerCase(Locale.ROOT);
    }
}
