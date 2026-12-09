package org.openpdf.pdf;

import java.awt.Point;
import java.util.Arrays;
import java.util.logging.Level;
import org.jspecify.annotations.Nullable;
import org.openpdf.css.constants.IdentValue;
import org.openpdf.css.parser.FSColor;
import org.openpdf.css.parser.FSRGBColor;
import org.openpdf.css.value.FontSpecification;
import org.openpdf.layout.LayoutContext;
import org.openpdf.render.BlockBox;
import org.openpdf.render.FSFont;
import org.openpdf.render.RenderingContext;
import org.openpdf.svg.SvgPainter;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.util.XRLog;
import org.w3c.dom.Element;

/**
 * An SVG image, an inline {@code <svg>} element or an {@code <img>} with an SVG file, painted as vector graphics by
 * {@link SvgPainter}.
 */
final class SvgReplacedElement implements ITextReplacedElement {

    private final Element svg;
    private final int width;
    private final int height;
    private Point location = new Point(0, 0);

    private SvgReplacedElement(Element svg, int width, int height) {
        this.svg = svg;
        this.width = width;
        this.height = height;
    }

    /**
     * Creates the element with the size of the image, or the size that CSS gives it.
     *
     * @param svg          the {@code svg} element
     * @param cssWidth     the CSS width in dots, or -1
     * @param cssHeight    the CSS height in dots, or -1
     * @param dotsPerPixel the dots of a CSS pixel
     */
    static SvgReplacedElement create(Element svg, int cssWidth, int cssHeight, int dotsPerPixel) {
        double[] size = SvgPainter.intrinsicSize(svg);
        double w = size[0] * dotsPerPixel;
        double h = size[1] * dotsPerPixel;
        if (cssWidth >= 0 && cssHeight >= 0) {
            w = cssWidth;
            h = cssHeight;
        } else if (cssWidth >= 0) {
            h = w > 0 ? cssWidth * h / w : h;
            w = cssWidth;
        } else if (cssHeight >= 0) {
            w = h > 0 ? cssHeight * w / h : w;
            h = cssHeight;
        }
        return new SvgReplacedElement(svg, (int) Math.round(w), (int) Math.round(h));
    }

    @Override
    public void paint(RenderingContext c, ITextOutputDevice outputDevice, BlockBox box) {
        Rectangle area = outputDevice.createLocalTargetArea(c, box);
        float w = area.getWidth();
        float h = area.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        PdfContentByte page = outputDevice.getCurrentPage();
        PdfTemplate template = page.createTemplate(w, h);
        float pointsPerPx = c.getDotsPerPixel() / outputDevice.getDotsPerPoint();
        try {
            SvgPainter.paint(svg, template, w, h, pointsPerPx, color(box.getStyle().getColor()),
                    (family, bold, italic) -> font(c, family, bold, italic));
        } catch (RuntimeException e) {
            XRLog.render(Level.WARNING, "Can't paint an SVG image: " + e.getMessage(), e);
            return;
        }
        page.addTemplate(template, area.getLeft(), area.getBottom());
    }

    private static int[] color(FSColor color) {
        return color instanceof FSRGBColor rgb
                ? new int[] {rgb.getRed(), rgb.getGreen(), rgb.getBlue()}
                : new int[] {0, 0, 0};
    }

    /**
     * Resolves the font of SVG text like the font of HTML text, so that {@code @font-face} fonts work too.
     */
    private static @Nullable BaseFont font(RenderingContext c, String family, boolean bold, boolean italic) {
        FontSpecification spec = new FontSpecification();
        spec.families = Arrays.stream(family.split(","))
                .map(name -> name.strip().replace("\"", "").replace("'", ""))
                .filter(name -> !name.isEmpty())
                .toArray(String[]::new);
        spec.size = 16;
        spec.fontWeight = bold ? IdentValue.BOLD : IdentValue.NORMAL;
        spec.fontStyle = italic ? IdentValue.ITALIC : IdentValue.NORMAL;
        spec.variant = IdentValue.NORMAL;
        FSFont font = c.getFont(spec);
        return font instanceof ITextFSFont textFont ? textFont.getFontDescription().getFont() : null;
    }

    @Override
    public int getIntrinsicWidth() {
        return width;
    }

    @Override
    public int getIntrinsicHeight() {
        return height;
    }

    @Override
    public Point getLocation() {
        return location;
    }

    @Override
    public void setLocation(int x, int y) {
        location = new Point(x, y);
    }

    @Override
    public void detach(LayoutContext c) {
        // Nothing to release: the image holds no resources of the layout.
    }

    @Override
    public boolean isRequiresInteractivePaint() {
        return false;
    }

    @Override
    public boolean hasBaseline() {
        return false;
    }

    @Override
    public int getBaseline() {
        return 0;
    }
}
