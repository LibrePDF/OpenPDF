package org.openpdf.svg;

import java.util.ArrayList;
import java.util.List;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfBoolean;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfShading;
import org.openpdf.text.pdf.PdfWriter;

/**
 * The PDF shading of a gradient: an axial shading for a linear gradient and a radial shading for a radial gradient,
 * in the RGB color space, with a function that blends the colors of the stops. The shading is extended beyond its
 * ends, like {@code spreadMethod="pad"}.
 */
final class SvgShading extends PdfShading {

    private static final int AXIAL = 2;
    private static final int RADIAL = 3;

    SvgShading(PdfWriter writer, Gradient gradient) {
        super(writer);
        shadingType = gradient.radial() ? RADIAL : AXIAL;
        shading = new PdfDictionary();
        shading.put(PdfName.SHADINGTYPE, new PdfNumber(shadingType));
        shading.put(PdfName.COLORSPACE, PdfName.DEVICERGB);
        shading.put(PdfName.COORDS, new PdfArray(floats(gradient.coords())));
        shading.put(PdfName.FUNCTION, function(gradient.offsets(), gradient.colors()));
        PdfArray extend = new PdfArray(PdfBoolean.PDFTRUE);
        extend.add(PdfBoolean.PDFTRUE);
        shading.put(PdfName.EXTEND, extend);
    }

    /**
     * Returns the function from 0 to 1 that gives the color of the gradient: one exponential interpolation between
     * two colors, or a stitching function of one for each pair of stops.
     */
    static PdfDictionary function(double[] offsets, int[][] colors) {
        int last = offsets.length - 1;
        if (last == 0) {
            return interpolation(colors[0], colors[0]);
        }
        if (last == 1 && offsets[0] == 0 && offsets[1] == 1) {
            return interpolation(colors[0], colors[1]);
        }
        // Before the first and after the last stop, the gradient has the color of that stop.
        List<Double> positions = new ArrayList<>();
        List<int[]> stopColors = new ArrayList<>();
        if (offsets[0] > 0) {
            positions.add(0.0);
            stopColors.add(colors[0]);
        }
        for (int i = 0; i <= last; i++) {
            positions.add(offsets[i]);
            stopColors.add(colors[i]);
        }
        if (offsets[last] < 1) {
            positions.add(1.0);
            stopColors.add(colors[last]);
        }
        return stitching(positions, stopColors);
    }

    /**
     * Returns a stitching function with an interpolation between each pair of stops.
     */
    private static PdfDictionary stitching(List<Double> positions, List<int[]> colors) {
        PdfArray functions = new PdfArray();
        PdfArray encode = new PdfArray();
        float[] bounds = new float[positions.size() - 2];
        for (int i = 0; i < positions.size() - 1; i++) {
            functions.add(interpolation(colors.get(i), colors.get(i + 1)));
            encode.add(new PdfNumber(0));
            encode.add(new PdfNumber(1));
            if (i > 0) {
                bounds[i - 1] = positions.get(i).floatValue();
            }
        }
        PdfDictionary function = new PdfDictionary();
        function.put(PdfName.FUNCTIONTYPE, new PdfNumber(3));
        function.put(PdfName.DOMAIN, new PdfArray(new float[] {0, 1}));
        function.put(PdfName.FUNCTIONS, functions);
        function.put(PdfName.BOUNDS, new PdfArray(bounds));
        function.put(PdfName.ENCODE, encode);
        return function;
    }

    private static PdfDictionary interpolation(int[] from, int[] to) {
        PdfDictionary function = new PdfDictionary();
        function.put(PdfName.FUNCTIONTYPE, new PdfNumber(2));
        function.put(PdfName.DOMAIN, new PdfArray(new float[] {0, 1}));
        function.put(PdfName.C0, new PdfArray(rgb(from)));
        function.put(PdfName.C1, new PdfArray(rgb(to)));
        function.put(PdfName.N, new PdfNumber(1));
        return function;
    }

    private static float[] rgb(int[] color) {
        return new float[] {color[0] / 255f, color[1] / 255f, color[2] / 255f};
    }

    private static float[] floats(double[] values) {
        float[] result = new float[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (float) values[i];
        }
        return result;
    }
}
