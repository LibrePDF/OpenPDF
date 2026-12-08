package org.openpdf.svg;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfGState;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfTransparencyGroup;
import org.openpdf.text.pdf.PdfWriter;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Paints an SVG image as vector graphics into PDF content, written with PDF path, color and text operators. It needs
 * no AWT and no other library.
 *
 * <p>Supported: the shapes ({@code rect}, {@code circle}, {@code ellipse}, {@code line}, {@code polyline},
 * {@code polygon}, {@code path}), {@code g}, nested {@code svg}, {@code use} and {@code symbol}, {@code text},
 * {@code transform}, {@code viewBox} and {@code preserveAspectRatio}, fill, stroke, opacity and dashes, from
 * presentation attributes and {@code style} attributes, linear and radial gradients as fills, clipping paths, masks
 * and markers. Gradients as strokes and on text are painted in the average color of their stops.
 * Not supported: CSS style sheets, patterns, filters and {@code image}. Filters such as blurs work on pixels, which
 * PDF has no operators for, so elements with filters are painted without them.
 *
 * <p>SVG files are untrusted input: the number of elements painted and the nesting are limited, and nothing is loaded
 * from outside the image.
 */
public final class SvgPainter {

    private static final int MAX_ELEMENTS = 100_000;
    private static final int MAX_DEPTH = 64;
    private static final double KAPPA = 0.5522847498307936;
    /** The standard fonts of PDF for sans-serif, serif and monospace text: regular, bold, italic, bold italic. */
    private static final String[][] STANDARD_FONTS = {
        {BaseFont.HELVETICA, BaseFont.HELVETICA_BOLD, BaseFont.HELVETICA_OBLIQUE, BaseFont.HELVETICA_BOLDOBLIQUE},
        {BaseFont.TIMES_ROMAN, BaseFont.TIMES_BOLD, BaseFont.TIMES_ITALIC, BaseFont.TIMES_BOLDITALIC},
        {BaseFont.COURIER, BaseFont.COURIER_BOLD, BaseFont.COURIER_OBLIQUE, BaseFont.COURIER_BOLDOBLIQUE}};
    private static final Set<String> SHAPES = Set.of(
            "rect", "circle", "ellipse", "line", "polyline", "polygon", "path");
    private static final Set<String> CONTAINERS = Set.of("g", "a", "switch", "svg", "use", "text");

    private static final Set<String> MARKED = Set.of("line", "polyline", "polygon", "path");
    private static final int MAX_BOUNDS_DEPTH = 16;
    private static final PdfName LUMINOSITY = new PdfName("Luminosity");
    /** The key of the group of a soft mask. */
    private static final PdfName GROUP = new PdfName("G");

    /** The content that is painted into: the image, or the group of a mask while the mask is painted. */
    private PdfContentByte content;
    private final FontSource fonts;
    private final Map<String, Element> ids = new HashMap<>();
    /**
     * The style of the {@code svg} element, which the content of markers and masks inherits from.
     */
    private SvgStyle rootStyle;
    private int painted;

    private SvgPainter(PdfContentByte content, FontSource fonts, SvgStyle rootStyle) {
        this.content = content;
        this.fonts = fonts;
        this.rootStyle = rootStyle;
    }

    /**
     * Paints an SVG image. The image fills the area from {@code (0, 0)} to {@code (width, height)}, in the PDF
     * coordinates of the content, with the y axis upwards.
     *
     * @param svg          the {@code svg} element
     * @param content      the content to paint into, such as a template
     * @param width        the width of the image, in points
     * @param height       the height of the image, in points
     * @param pointsPerPx  the size of a CSS pixel, which is a user unit of SVG, in points
     * @param currentColor the CSS color of the image, for {@code currentColor}
     * @param fonts        finds the fonts of text
     */
    public static void paint(Element svg, PdfContentByte content, float width, float height, float pointsPerPx,
            int[] currentColor, FontSource fonts) {
        double viewportWidth = width / pointsPerPx;
        double viewportHeight = height / pointsPerPx;
        SvgPainter painter = new SvgPainter(content, fonts,
                SvgStyle.initial(currentColor, viewportWidth, viewportHeight));
        painter.collectIds(svg);
        content.saveState();
        try {
            content.concatCTM(pointsPerPx, 0, 0, -pointsPerPx, 0, height);
            SvgStyle style = painter.rootStyle.derive(svg, painter.ids::get);
            painter.rootStyle = style;
            if (style.displayed) {
                painter.paintViewport(svg, style, 0, 0, viewportWidth, viewportHeight, 0);
            }
        } finally {
            content.restoreState();
        }
    }

    /**
     * Returns the size of an SVG image in CSS pixels, from its {@code width}, {@code height} and {@code viewBox}
     * attributes. Without them it is 300 by 150 pixels, like in browsers.
     *
     * @param svg the {@code svg} element
     * @return {@code {width, height}}
     */
    public static double[] intrinsicSize(Element svg) {
        double[] size = {absoluteLength(svg, "width"), absoluteLength(svg, "height")};
        double[] viewBox = viewBox(svg);
        if (viewBox != null) {
            fillFromViewBox(size, viewBox);
        }
        return new double[] {
                Double.isNaN(size[0]) || size[0] < 0 ? 300 : size[0],
                Double.isNaN(size[1]) || size[1] < 0 ? 150 : size[1]};
    }

    /** Returns a length attribute in pixels, or NaN if it is missing, invalid or a percentage. */
    private static double absoluteLength(Element svg, String name) {
        String value = SvgStyle.attribute(svg, name);
        return SvgValues.isPercentage(value) ? Double.NaN : SvgValues.length(value, 0, 16);
    }

    /** Sets a missing width or height from the aspect ratio of the view box, or both from its size. */
    private static void fillFromViewBox(double[] size, double[] viewBox) {
        double ratio = viewBox[3] / viewBox[2];
        if (Double.isNaN(size[0]) && Double.isNaN(size[1])) {
            size[0] = viewBox[2];
            size[1] = viewBox[3];
        } else if (Double.isNaN(size[0])) {
            size[0] = size[1] / ratio;
        } else if (Double.isNaN(size[1])) {
            size[1] = size[0] * ratio;
        }
    }

    private void collectIds(Element root) {
        Node node = root;
        int count = 0;
        while (node != null && count++ < MAX_ELEMENTS) {
            if (node instanceof Element element) {
                String id = element.getAttribute("id");
                if (!id.isEmpty()) {
                    ids.putIfAbsent(id, element);
                }
            }
            node = nextInDocumentOrder(node, root);
        }
    }

    private static @Nullable Node nextInDocumentOrder(Node node, Node root) {
        if (node.getFirstChild() != null) {
            return node.getFirstChild();
        }
        Node current = node;
        while (!current.isSameNode(root)) {
            if (current.getNextSibling() != null) {
                return current.getNextSibling();
            }
            current = current.getParentNode();
            if (current == null) {
                return null;
            }
        }
        return null;
    }

    private void paintChildren(Element parent, SvgStyle style, int depth) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element child) {
                paintElement(child, style, depth + 1);
            }
        }
    }

    private void paintElement(Element element, SvgStyle parentStyle, int depth) {
        if (depth > MAX_DEPTH || painted >= MAX_ELEMENTS) {
            return;
        }
        painted++;
        String name = SvgStyle.localName(element);
        if (!SHAPES.contains(name) && !CONTAINERS.contains(name)) {
            return;
        }
        SvgStyle style = parentStyle.derive(element, ids::get);
        if (!style.displayed) {
            return;
        }
        content.saveState();
        try {
            String transform = SvgStyle.attribute(element, "transform");
            if (transform != null) {
                concat(SvgValues.transform(transform));
            }
            if (clip(element, name, style) && mask(element, name, style, depth)) {
                paintContent(element, name, style, depth);
            }
        } finally {
            content.restoreState();
        }
    }

    private void paintContent(Element element, String name, SvgStyle style, int depth) {
        switch (name) {
            case "svg" -> paintNestedSvg(element, style, depth);
            case "use" -> paintUse(element, style, depth);
            case "text" -> paintText(element, style);
            case "g", "a", "switch" -> paintChildren(element, style, depth);
            default -> {
                paintShape(element, name, style);
                paintMarkers(element, name, style, depth);
            }
        }
    }

    private void paintNestedSvg(Element svg, SvgStyle style, int depth) {
        double x = style.length(SvgStyle.attribute(svg, "x"), style.viewportWidth, 0);
        double y = style.length(SvgStyle.attribute(svg, "y"), style.viewportHeight, 0);
        double width = style.length(SvgStyle.attribute(svg, "width"), style.viewportWidth, style.viewportWidth);
        double height = style.length(SvgStyle.attribute(svg, "height"), style.viewportHeight, style.viewportHeight);
        paintViewport(svg, style, x, y, width, height, depth);
    }

    private void paintUse(Element use, SvgStyle style, int depth) {
        String href = SvgStyle.href(use);
        Element target = href != null && href.startsWith("#") ? ids.get(href.substring(1)) : null;
        if (target == null || isAncestor(target, use)) {
            return;
        }
        double x = style.length(SvgStyle.attribute(use, "x"), style.viewportWidth, 0);
        double y = style.length(SvgStyle.attribute(use, "y"), style.viewportHeight, 0);
        if (SvgStyle.localName(target).equals("symbol")) {
            if (painted >= MAX_ELEMENTS || depth + 1 > MAX_DEPTH) {
                return;
            }
            painted++;
            SvgStyle symbolStyle = style.derive(target, ids::get);
            double width = style.length(SvgStyle.attribute(use, "width"), style.viewportWidth, style.viewportWidth);
            double height = style.length(SvgStyle.attribute(use, "height"), style.viewportHeight,
                    style.viewportHeight);
            if (symbolStyle.displayed) {
                paintViewport(target, symbolStyle, x, y, width, height, depth + 1);
            }
            return;
        }
        concat(SvgValues.Matrix.translate(x, y));
        paintElement(target, style, depth + 1);
    }

    /**
     * Paints the children of an {@code svg} or {@code symbol} element in its viewport, clipped to it.
     */
    private void paintViewport(Element element, SvgStyle style, double x, double y, double width, double height,
            int depth) {
        if (!isPositive(width) || !isPositive(height)) {
            return;
        }
        content.saveState();
        try {
            content.rectangle((float) x, (float) y, (float) width, (float) height);
            content.clip();
            content.newPath();
            double[] viewBox = viewBox(element);
            SvgStyle inner = style.withViewport(width, height);
            if (viewBox != null) {
                concat(viewBoxTransform(viewBox, SvgStyle.attribute(element, "preserveAspectRatio"),
                        x, y, width, height));
                inner = style.withViewport(viewBox[2], viewBox[3]);
            } else {
                concat(SvgValues.Matrix.translate(x, y));
            }
            paintChildren(element, inner, depth);
        } finally {
            content.restoreState();
        }
    }

    private static double @Nullable [] viewBox(Element element) {
        String value = SvgStyle.attribute(element, "viewBox");
        if (value == null) {
            return null;
        }
        try {
            double[] box = SvgValues.numbers(value);
            return box.length == 4 && box[2] > 0 && box[3] > 0 ? box : null;
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    static double[] viewBoxTransform(double[] viewBox, @Nullable String preserveAspectRatio, double x, double y,
            double width, double height) {
        double scaleX = width / viewBox[2];
        double scaleY = height / viewBox[3];
        String[] parts = preserveAspectRatio == null ? new String[0] : preserveAspectRatio.strip().split("\\s+");
        String align = parts.length > 0 && !parts[0].isEmpty() ? parts[0] : "xMidYMid";
        double offsetX = 0;
        double offsetY = 0;
        if (!align.equals("none")) {
            boolean slice = parts.length > 1 && parts[1].equals("slice");
            double scale = slice ? Math.max(scaleX, scaleY) : Math.min(scaleX, scaleY);
            scaleX = scale;
            scaleY = scale;
            double extraX = width - viewBox[2] * scale;
            double extraY = height - viewBox[3] * scale;
            offsetX = alignOffset(align, "xMid", "xMax", extraX);
            offsetY = alignOffset(align, "YMid", "YMax", extraY);
        }
        return new double[] {scaleX, 0, 0, scaleY,
                x + offsetX - viewBox[0] * scaleX, y + offsetY - viewBox[1] * scaleY};
    }

    /**
     * Returns the offset of a view box in its viewport for one axis of {@code preserveAspectRatio}.
     */
    private static double alignOffset(String align, String middle, String end, double extra) {
        if (align.contains(middle)) {
            return extra / 2;
        }
        return align.contains(end) ? extra : 0;
    }

    private void paintShape(Element element, String name, SvgStyle style) {
        if (!style.visible) {
            return;
        }
        boolean fill = style.fill != null && !name.equals("line");
        boolean stroke = style.stroke != null && style.strokeWidth > 0;
        if (fill && style.fillGradient != null && paintGradient(element, name, style, style.fillGradient)) {
            fill = false;
        }
        if (!fill && !stroke) {
            return;
        }
        setPaint(style, fill, stroke);
        PdfSink sink = new PdfSink(content);
        drawShape(element, name, style, sink);
        if (sink.segments > 0) {
            paintPath(fill, stroke, style.evenOdd);
        }
    }

    /** Draws the outline of a shape as the current path. */
    private static void drawShape(Element element, String name, SvgStyle style, PathSink sink) {
        switch (name) {
            case "rect" -> rect(element, style, sink);
            case "circle" -> {
                double r = style.length(SvgStyle.attribute(element, "r"), style.viewportDiagonal(), 0);
                ellipse(element, style, r, r, sink);
            }
            case "ellipse" -> ellipse(element, style,
                    style.length(SvgStyle.attribute(element, "rx"), style.viewportWidth, 0),
                    style.length(SvgStyle.attribute(element, "ry"), style.viewportHeight, 0), sink);
            case "line" -> line(element, style, sink);
            case "polyline", "polygon" -> points(SvgStyle.attribute(element, "points"), name.equals("polygon"), sink);
            default -> {
                String data = SvgStyle.attribute(element, "d");
                if (data != null) {
                    PathData.draw(data, sink);
                }
            }
        }
    }

    private void paintPath(boolean fill, boolean stroke, boolean evenOdd) {
        if (fill && stroke) {
            if (evenOdd) {
                content.eoFillStroke();
            } else {
                content.fillStroke();
            }
        } else if (fill) {
            if (evenOdd) {
                content.eoFill();
            } else {
                content.fill();
            }
        } else {
            content.stroke();
        }
    }

    private static void line(Element element, SvgStyle style, PathSink sink) {
        sink.moveTo(style.length(SvgStyle.attribute(element, "x1"), style.viewportWidth, 0),
                style.length(SvgStyle.attribute(element, "y1"), style.viewportHeight, 0));
        sink.lineTo(style.length(SvgStyle.attribute(element, "x2"), style.viewportWidth, 0),
                style.length(SvgStyle.attribute(element, "y2"), style.viewportHeight, 0));
    }

    /**
     * Fills a shape with a gradient: the shape becomes the clip, which the PDF shading of the gradient is painted in.
     *
     * @return {@code true} if the fill is painted, or is empty; {@code false} to fill in one color instead
     */
    private boolean paintGradient(Element element, String name, SvgStyle style, Element gradientElement) {
        PdfWriter writer = content.getPdfWriter();
        Gradient gradient = writer == null ? null : Gradient.of(gradientElement, ids::get, style);
        if (writer == null || gradient == null) {
            return false;
        }
        double[] box = gradient.objectBoundingBox() ? objectBounds(element, name, style) : null;
        if (gradient.objectBoundingBox() && !hasArea(box)) {
            // SVG paints nothing with a gradient relative to a bounding box without area.
            return true;
        }
        content.saveState();
        try {
            setOpacity(style.fillOpacity * style.opacity * gradient.opacity(), 1);
            PdfSink sink = new PdfSink(content);
            drawShape(element, name, style, sink);
            if (sink.segments == 0) {
                return true;
            }
            clipPath(style.evenOdd);
            if (box != null) {
                concat(boxTransform(box));
            }
            concat(gradient.transform());
            content.paintShading(new SvgShading(writer, gradient));
        } finally {
            content.restoreState();
        }
        return true;
    }

    /**
     * Clips to the clipping path of an element, if it has one.
     *
     * @return {@code false} if the clipping path is empty, so that nothing of the element is painted
     */
    private boolean clip(Element element, String name, SvgStyle style) {
        Element clipPath = reference(element, "clip-path", "clippath");
        if (clipPath == null) {
            return true;
        }
        double[] matrix = transformOf(clipPath);
        if ("objectBoundingBox".equals(SvgStyle.attribute(clipPath, "clipPathUnits"))) {
            double[] box = objectBounds(element, name, style);
            if (box == null) {
                return false;
            }
            matrix = SvgValues.Matrix.multiply(matrix, boxTransform(box));
        }
        SvgStyle clipStyle = style.derive(clipPath, ids::get);
        PdfSink sink = new PdfSink(content);
        boolean evenOdd = false;
        for (Node node = clipPath.getFirstChild(); node != null && painted < MAX_ELEMENTS;
                node = node.getNextSibling()) {
            if (node instanceof Element child) {
                painted++;
                Boolean childEvenOdd = drawClipShape(child, matrix, clipStyle, sink);
                evenOdd = childEvenOdd != null ? childEvenOdd : evenOdd;
            }
        }
        if (sink.segments == 0) {
            return false;
        }
        clipPath(evenOdd);
        return true;
    }

    /**
     * Adds a shape of a clipping path, or a {@code use} of a shape, to the current path.
     *
     * @return the {@code clip-rule} of the shape, or {@code null} if nothing was added
     */
    private @Nullable Boolean drawClipShape(Element child, double[] clipMatrix, SvgStyle clipStyle, PdfSink sink) {
        Element shape = child;
        double[] matrix = SvgValues.Matrix.multiply(clipMatrix, transformOf(child));
        if (SvgStyle.localName(child).equals("use")) {
            String href = SvgStyle.href(child);
            shape = href != null && href.startsWith("#") ? ids.get(href.substring(1)) : null;
            if (shape == null) {
                return null;
            }
            double x = clipStyle.length(SvgStyle.attribute(child, "x"), clipStyle.viewportWidth, 0);
            double y = clipStyle.length(SvgStyle.attribute(child, "y"), clipStyle.viewportHeight, 0);
            matrix = SvgValues.Matrix.multiply(SvgValues.Matrix.multiply(matrix, SvgValues.Matrix.translate(x, y)),
                    transformOf(shape));
        }
        String name = SvgStyle.localName(shape);
        SvgStyle style = clipStyle.derive(shape, ids::get);
        if (!SHAPES.contains(name) || !style.displayed || !style.visible) {
            return null;
        }
        drawShape(shape, name, style, new TransformingSink(sink, matrix));
        return style.clipEvenOdd;
    }

    /**
     * Applies the mask of an element, if it has one, as a PDF soft mask: a transparency group with the content of
     * the mask, whose luminance becomes the opacity of the element.
     *
     * @return {@code false} if the mask hides the whole element
     */
    private boolean mask(Element element, String name, SvgStyle style, int depth) {
        Element mask = reference(element, "mask", "mask");
        if (mask == null || content.getPdfWriter() == null) {
            return true;
        }
        boolean boxUnits = !"userSpaceOnUse".equals(SvgStyle.attribute(mask, "maskUnits"));
        boolean boxContent = "objectBoundingBox".equals(SvgStyle.attribute(mask, "maskContentUnits"));
        boolean needsBox = boxUnits || boxContent;
        double[] box = needsBox ? objectBounds(element, name, style) : null;
        if (needsBox && !hasArea(box)) {
            return false;
        }
        double[] region = maskRegion(mask, style, boxUnits ? box : null);
        if (!hasArea(region)) {
            return false;
        }
        setSoftMask(paintMaskGroup(mask, region, boxContent ? box : null, style, depth));
        return true;
    }

    /** Sets a group as the luminosity soft mask of what is painted next. */
    private void setSoftMask(PdfTemplate group) {
        PdfDictionary softMask = new PdfDictionary(PdfName.MASK);
        softMask.put(PdfName.S, LUMINOSITY);
        softMask.put(GROUP, group.getIndirectReference());
        PdfGState state = new PdfGState();
        state.put(PdfName.SMASK, softMask);
        content.setGState(state);
    }

    /**
     * Paints the content of a mask into a transparency group, clipped to the area of the mask.
     *
     * @param contentBox the bounding box that the content is relative to, or {@code null} for the user space
     */
    private PdfTemplate paintMaskGroup(Element mask, double[] region, double @Nullable [] contentBox, SvgStyle style,
            int depth) {
        PdfTemplate group = content.createTemplate(1, 1);
        group.setBoundingBox(new Rectangle((float) region[0], (float) region[1], (float) (region[0] + region[2]),
                (float) (region[1] + region[3])));
        PdfTransparencyGroup transparency = new PdfTransparencyGroup();
        transparency.put(PdfName.CS, PdfName.DEVICERGB);
        group.setGroup(transparency);
        PdfContentByte image = content;
        content = group;
        try {
            content.rectangle((float) region[0], (float) region[1], (float) region[2], (float) region[3]);
            clipPath(false);
            if (contentBox != null) {
                concat(boxTransform(contentBox));
            }
            SvgStyle maskStyle = rootStyle.withViewport(style.viewportWidth, style.viewportHeight)
                    .derive(mask, ids::get);
            paintChildren(mask, maskStyle, depth + 1);
        } finally {
            content = image;
        }
        return group;
    }

    /**
     * Returns the area of a mask, by default 10% larger than the bounding box on each side, as
     * {@code {x, y, width, height}}.
     */
    private static double[] maskRegion(Element mask, SvgStyle style, double @Nullable [] box) {
        String x = SvgStyle.attribute(mask, "x");
        String y = SvgStyle.attribute(mask, "y");
        String width = SvgStyle.attribute(mask, "width");
        String height = SvgStyle.attribute(mask, "height");
        if (box != null) {
            return new double[] {
                    box[0] + fraction(x, -0.1) * box[2], box[1] + fraction(y, -0.1) * box[3],
                    fraction(width, 1.2) * box[2], fraction(height, 1.2) * box[3]};
        }
        return new double[] {
                style.length(x, style.viewportWidth, -0.1 * style.viewportWidth),
                style.length(y, style.viewportHeight, -0.1 * style.viewportHeight),
                style.length(width, style.viewportWidth, 1.2 * style.viewportWidth),
                style.length(height, style.viewportHeight, 1.2 * style.viewportHeight)};
    }

    /** Returns a fraction of the bounding box, written as a number or a percentage. */
    private static double fraction(@Nullable String value, double defaultValue) {
        double result = SvgValues.length(value, 1, 16);
        return Double.isNaN(result) ? defaultValue : result;
    }

    /** Paints the markers on the vertices of a path, line, polyline or polygon. */
    private void paintMarkers(Element element, String name, SvgStyle style, int depth) {
        if (!MARKED.contains(name) || style.markerStart == null && style.markerMid == null
                && style.markerEnd == null) {
            return;
        }
        VertexSink sink = new VertexSink();
        drawShape(element, name, style, sink);
        List<VertexSink.Vertex> vertices = sink.vertices();
        int last = vertices.size() - 1;
        for (int i = 0; i <= last && painted < MAX_ELEMENTS; i++) {
            String id = markerAt(style, i, last);
            Element marker = id == null ? null : ids.get(id);
            if (marker != null && SvgStyle.localName(marker).equals("marker")) {
                paintMarker(marker, vertices.get(i), i == 0, style, depth);
            }
        }
    }

    /**
     * Returns the {@code id} of the marker of a vertex: the start, end or middle marker.
     */
    private static @Nullable String markerAt(SvgStyle style, int index, int last) {
        if (index == 0) {
            return style.markerStart;
        }
        return index == last ? style.markerEnd : style.markerMid;
    }

    private void paintMarker(Element marker, VertexSink.Vertex vertex, boolean start, SvgStyle style, int depth) {
        if (depth + 1 > MAX_DEPTH) {
            return;
        }
        painted++;
        SvgStyle markerStyle = rootStyle.withViewport(style.viewportWidth, style.viewportHeight)
                .derive(marker, ids::get);
        double width = markerStyle.length(SvgStyle.attribute(marker, "markerWidth"), style.viewportWidth, 3);
        double height = markerStyle.length(SvgStyle.attribute(marker, "markerHeight"), style.viewportHeight, 3);
        if (!isPositive(width) || !isPositive(height)) {
            return;
        }
        double[] viewBox = viewBox(marker);
        double[] inner = viewBox == null ? new double[] {width, height} : new double[] {viewBox[2], viewBox[3]};
        double[] contentTransform = viewBox == null ? SvgValues.Matrix.IDENTITY
                : viewBoxTransform(viewBox, SvgStyle.attribute(marker, "preserveAspectRatio"), 0, 0, width, height);
        content.saveState();
        try {
            concat(placement(marker, markerStyle, vertex, start, style.strokeWidth, contentTransform, inner));
            String overflow = SvgStyle.declarations(marker).getOrDefault("overflow", "hidden").strip();
            if (!overflow.equals("visible") && !overflow.equals("auto")) {
                content.rectangle(0, 0, (float) width, (float) height);
                clipPath(false);
            }
            concat(contentTransform);
            paintChildren(marker, markerStyle.withViewport(inner[0], inner[1]), depth + 1);
        } finally {
            content.restoreState();
        }
    }

    /**
     * Returns the transform that puts the reference point of a marker on a vertex, rotated by {@code orient} and
     * scaled by the stroke width.
     *
     * @param contentTransform the transform of the {@code viewBox} of the marker
     * @param inner            the size of the {@code viewBox}, which percentages of {@code refX} and {@code refY}
     *                         refer to
     */
    private static double[] placement(Element marker, SvgStyle markerStyle, VertexSink.Vertex vertex, boolean start,
            double strokeWidth, double[] contentTransform, double[] inner) {
        double refX = markerStyle.length(SvgStyle.attribute(marker, "refX"), inner[0], 0);
        double refY = markerStyle.length(SvgStyle.attribute(marker, "refY"), inner[1], 0);
        double scale = "userSpaceOnUse".equals(SvgStyle.attribute(marker, "markerUnits")) ? 1 : strokeWidth;
        double angle = orientation(SvgStyle.attribute(marker, "orient"), vertex, start);
        double cos = Math.cos(angle) * scale;
        double sin = Math.sin(angle) * scale;
        double[] reference = SvgValues.Matrix.multiply(contentTransform, SvgValues.Matrix.translate(refX, refY));
        return SvgValues.Matrix.multiply(new double[] {cos, sin, -sin, cos, vertex.x(), vertex.y()},
                SvgValues.Matrix.translate(-reference[4], -reference[5]));
    }

    /**
     * Returns the angle of a marker in radians, from its {@code orient} attribute: {@code auto},
     * {@code auto-start-reverse} or an angle in degrees.
     */
    static double orientation(@Nullable String orient, VertexSink.Vertex vertex, boolean start) {
        String value = orient == null ? "0" : orient.strip().toLowerCase(Locale.ROOT);
        if (value.equals("auto")) {
            return vertex.bisector();
        }
        if (value.equals("auto-start-reverse")) {
            return vertex.bisector() + (start ? Math.PI : 0);
        }
        try {
            double degrees = Double.parseDouble(value.endsWith("deg") ? value.substring(0, value.length() - 3) : value);
            return Double.isFinite(degrees) ? Math.toRadians(degrees) : 0;
        } catch (NumberFormatException _) {
            return 0;
        }
    }

    /**
     * Returns the bounding box of an element in its own user space, as {@code {x, y, width, height}}, or
     * {@code null} if it has no shapes. Text is not included.
     */
    private double @Nullable [] objectBounds(Element element, String name, SvgStyle style) {
        BoundsSink bounds = new BoundsSink();
        if (SHAPES.contains(name)) {
            drawShape(element, name, style, bounds);
        } else {
            addChildBounds(element, style, SvgValues.Matrix.IDENTITY, bounds, 0);
        }
        return bounds.box();
    }

    private void addChildBounds(Element parent, SvgStyle style, double[] matrix, BoundsSink bounds, int depth) {
        if (depth > MAX_BOUNDS_DEPTH) {
            return;
        }
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element child) {
                String name = SvgStyle.localName(child);
                SvgStyle childStyle = style.derive(child, ids::get);
                double[] childMatrix = SvgValues.Matrix.multiply(matrix, transformOf(child));
                if (!childStyle.displayed) {
                    continue;
                }
                if (SHAPES.contains(name)) {
                    drawShape(child, name, childStyle, new TransformingSink(bounds, childMatrix));
                } else if (name.equals("g") || name.equals("a") || name.equals("switch")) {
                    addChildBounds(child, childStyle, childMatrix, bounds, depth + 1);
                }
            }
        }
    }

    /**
     * Returns the element that a property such as {@code clip-path="url(#c)"} refers to, if it has that name.
     */
    private @Nullable Element reference(Element element, String property, String elementName) {
        String id = SvgStyle.urlId(SvgStyle.declarations(element).get(property));
        Element target = id == null ? null : ids.get(id);
        return target != null && SvgStyle.localName(target).equals(elementName) ? target : null;
    }

    private static double[] transformOf(Element element) {
        String transform = SvgStyle.attribute(element, "transform");
        return transform == null ? SvgValues.Matrix.IDENTITY : SvgValues.transform(transform);
    }

    /** Returns the transform from the unit square to a bounding box. */
    private static double[] boxTransform(double[] box) {
        return new double[] {box[2], 0, 0, box[3], box[0], box[1]};
    }

    private static boolean hasArea(double @Nullable [] box) {
        return box != null && isPositive(box[2]) && isPositive(box[3]);
    }

    /** Makes the current path the clip, and ends the path without painting it. */
    private void clipPath(boolean evenOdd) {
        if (evenOdd) {
            content.eoClip();
        } else {
            content.clip();
        }
        content.newPath();
    }

    private void setOpacity(double fillAlpha, double strokeAlpha) {
        if (fillAlpha < 1 || strokeAlpha < 1) {
            PdfGState state = new PdfGState();
            state.setFillOpacity((float) fillAlpha);
            state.setStrokeOpacity((float) strokeAlpha);
            content.setGState(state);
        }
    }

    private void setPaint(SvgStyle style, boolean fill, boolean stroke) {
        setOpacity(fill ? style.fillOpacity * style.opacity : 1, stroke ? style.strokeOpacity * style.opacity : 1);
        if (fill && style.fill != null) {
            content.setRGBColorFill(style.fill[0], style.fill[1], style.fill[2]);
        }
        if (stroke && style.stroke != null) {
            content.setRGBColorStroke(style.stroke[0], style.stroke[1], style.stroke[2]);
            content.setLineWidth((float) style.strokeWidth);
            content.setLineCap(style.lineCap);
            content.setLineJoin(style.lineJoin);
            content.setMiterLimit((float) style.miterLimit);
            if (style.dashArray != null) {
                float[] dashes = new float[style.dashArray.length];
                for (int i = 0; i < dashes.length; i++) {
                    dashes[i] = (float) style.dashArray[i];
                }
                content.setLineDash(dashes, (float) style.dashOffset);
            }
        }
    }

    private static void rect(Element element, SvgStyle style, PathSink sink) {
        double x = style.length(SvgStyle.attribute(element, "x"), style.viewportWidth, 0);
        double y = style.length(SvgStyle.attribute(element, "y"), style.viewportHeight, 0);
        double width = style.length(SvgStyle.attribute(element, "width"), style.viewportWidth, 0);
        double height = style.length(SvgStyle.attribute(element, "height"), style.viewportHeight, 0);
        if (!isPositive(width) || !isPositive(height)) {
            return;
        }
        double rx = style.length(SvgStyle.attribute(element, "rx"), style.viewportWidth, Double.NaN);
        double ry = style.length(SvgStyle.attribute(element, "ry"), style.viewportHeight, Double.NaN);
        if (Double.isNaN(rx)) {
            rx = Double.isNaN(ry) ? 0 : ry;
        }
        ry = Double.isNaN(ry) ? rx : ry;
        rx = Math.clamp(rx, 0, width / 2);
        ry = Math.clamp(ry, 0, height / 2);
        if (rx == 0 || ry == 0) {
            sink.moveTo(x, y);
            sink.lineTo(x + width, y);
            sink.lineTo(x + width, y + height);
            sink.lineTo(x, y + height);
            sink.closePath();
            return;
        }
        double kx = rx * KAPPA;
        double ky = ry * KAPPA;
        double right = x + width;
        double bottom = y + height;
        sink.moveTo(x + rx, y);
        sink.lineTo(right - rx, y);
        sink.curveTo(right - rx + kx, y, right, y + ry - ky, right, y + ry);
        sink.lineTo(right, bottom - ry);
        sink.curveTo(right, bottom - ry + ky, right - rx + kx, bottom, right - rx, bottom);
        sink.lineTo(x + rx, bottom);
        sink.curveTo(x + rx - kx, bottom, x, bottom - ry + ky, x, bottom - ry);
        sink.lineTo(x, y + ry);
        sink.curveTo(x, y + ry - ky, x + rx - kx, y, x + rx, y);
        sink.closePath();
    }

    private static void ellipse(Element element, SvgStyle style, double rx, double ry, PathSink sink) {
        if (!isPositive(rx) || !isPositive(ry)) {
            return;
        }
        double cx = style.length(SvgStyle.attribute(element, "cx"), style.viewportWidth, 0);
        double cy = style.length(SvgStyle.attribute(element, "cy"), style.viewportHeight, 0);
        double kx = rx * KAPPA;
        double ky = ry * KAPPA;
        sink.moveTo(cx + rx, cy);
        sink.curveTo(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry);
        sink.curveTo(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy);
        sink.curveTo(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry);
        sink.curveTo(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy);
        sink.closePath();
    }

    private static void points(@Nullable String value, boolean close, PathSink sink) {
        if (value == null) {
            return;
        }
        double[] numbers;
        try {
            numbers = SvgValues.numbers(value);
        } catch (IllegalArgumentException _) {
            return;
        }
        if (numbers.length < 4) {
            return;
        }
        sink.moveTo(numbers[0], numbers[1]);
        for (int i = 2; i + 1 < numbers.length; i += 2) {
            sink.lineTo(numbers[i], numbers[i + 1]);
        }
        if (close) {
            sink.closePath();
        }
    }

    private void paintText(Element text, SvgStyle style) {
        if (!style.visible || style.fill == null || !isPositive(style.fontSize)) {
            return;
        }
        String value = text.getTextContent().replaceAll("\\s+", " ").strip();
        if (value.isEmpty()) {
            return;
        }
        double x = firstNumber(SvgStyle.attribute(text, "x"), style, style.viewportWidth);
        double y = firstNumber(SvgStyle.attribute(text, "y"), style, style.viewportHeight);
        BaseFont font = fonts.font(style.fontFamily, style.bold, style.italic);
        if (font == null) {
            font = defaultFont(style.fontFamily, style.bold, style.italic);
        }
        float size = (float) style.fontSize;
        double width = font.getWidthPoint(value, size);
        if (style.textAnchor.equals("middle")) {
            x -= width / 2;
        } else if (style.textAnchor.equals("end")) {
            x -= width;
        }
        setPaint(style, true, false);
        content.beginText();
        content.setFontAndSize(font, size);
        content.setTextMatrix(1, 0, 0, -1, (float) x, (float) y);
        content.showText(value);
        content.endText();
    }

    private static double firstNumber(@Nullable String value, SvgStyle style, double reference) {
        if (value == null) {
            return 0;
        }
        String first = value.strip().split("[\\s,]+")[0];
        return style.length(first, reference, 0);
    }

    /** Returns one of the standard fonts of PDF, which every reader has, for the generic font families. */
    static BaseFont defaultFont(String family, boolean bold, boolean italic) {
        String name = STANDARD_FONTS[genericFamily(family)][(bold ? 1 : 0) + (italic ? 2 : 0)];
        try {
            return BaseFont.createFont(name, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("Can't create the standard font " + name, e);
        }
    }

    /**
     * Returns the row of {@link #STANDARD_FONTS} for a font family: sans-serif, serif or monospace.
     */
    private static int genericFamily(String family) {
        String lower = family.toLowerCase(Locale.ROOT);
        if (lower.contains("mono") || lower.contains("courier")) {
            return 2;
        }
        boolean serif = (lower.contains("serif") && !lower.contains("sans")) || lower.contains("times");
        return serif ? 1 : 0;
    }

    /** Tells whether a number is above zero, which NaN is not. */
    private static boolean isPositive(double value) {
        return value > 0;
    }

    private void concat(double[] m) {
        content.concatCTM((float) m[0], (float) m[1], (float) m[2], (float) m[3], (float) m[4], (float) m[5]);
    }

    private static boolean isAncestor(Node candidate, Node node) {
        for (Node n = node; n != null; n = n.getParentNode()) {
            if (n.isSameNode(candidate)) {
                return true;
            }
        }
        return false;
    }

    /** Finds a font for SVG text. */
    @FunctionalInterface
    public interface FontSource {

        /**
         * Returns a font.
         *
         * @param family the {@code font-family} of the text
         * @param bold   whether the text is bold
         * @param italic whether the text is italic
         * @return the font, or {@code null} for the default font
         */
        @Nullable BaseFont font(String family, boolean bold, boolean italic);
    }

    /** Writes path segments as PDF path operators. */
    private static final class PdfSink implements PathSink {

        private final PdfContentByte content;
        private int segments;

        PdfSink(PdfContentByte content) {
            this.content = content;
        }

        @Override
        public void moveTo(double x, double y) {
            content.moveTo((float) x, (float) y);
            segments++;
        }

        @Override
        public void lineTo(double x, double y) {
            content.lineTo((float) x, (float) y);
            segments++;
        }

        @Override
        public void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
            content.curveTo((float) x1, (float) y1, (float) x2, (float) y2, (float) x3, (float) y3);
            segments++;
        }

        @Override
        public void closePath() {
            content.closePath();
            segments++;
        }
    }
}
