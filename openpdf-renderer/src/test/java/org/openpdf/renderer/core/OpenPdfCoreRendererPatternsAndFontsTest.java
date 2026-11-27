/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Shadings, patterns and Type 3 fonts. Every page is 200 x 200 points and is rendered at 72 dpi, so that a
 * point of the page is a pixel of the image, counted from the bottom.
 */
class OpenPdfCoreRendererPatternsAndFontsTest {

    private static final String RED_TO_BLUE = "/ColorSpace /DeviceRGB /Function << /FunctionType 2 /Domain [0 1]"
            + " /C0 [1 0 0] /C1 [0 0 1] /N 1 >>";

    @Test
    void paintsAxialShading() throws Exception {
        BufferedImage image = render("/Sh0 sh", "/Shading << /Sh0 << /ShadingType 2 /Coords [0 0 200 0] "
                + RED_TO_BLUE + " /Extend [true true] >> >>");

        assertThat(isRed(at(image, 5, 100))).isTrue();
        assertThat(isBlue(at(image, 195, 100))).isTrue();
        assertThat(isRed(at(image, 100, 100))).isFalse();
        assertThat(isBlue(at(image, 100, 100))).isFalse();
    }

    @Test
    void paintsAxialShadingOnlyBetweenItsEndsWhenItIsNotExtended() throws Exception {
        BufferedImage image = render("/Sh0 sh", "/Shading << /Sh0 << /ShadingType 2 /Coords [50 0 150 0] "
                + RED_TO_BLUE + " >> >>");

        assertThat(isWhite(at(image, 20, 100))).isTrue();
        assertThat(isRed(at(image, 55, 100))).isTrue();
        assertThat(isBlue(at(image, 145, 100))).isTrue();
        assertThat(isWhite(at(image, 180, 100))).isTrue();
    }

    @Test
    void paintsRadialShading() throws Exception {
        BufferedImage image = render("/Sh0 sh", "/Shading << /Sh0 << /ShadingType 3 /Coords [100 100 0 100 100 90] "
                + RED_TO_BLUE + " >> >>");

        assertThat(isRed(at(image, 100, 100))).isTrue();
        assertThat(isBlue(at(image, 100, 185))).isTrue();
        assertThat(isBlue(at(image, 15, 100))).isTrue();
        assertThat(isWhite(at(image, 5, 5))).isTrue();
    }

    @Test
    void paintsShadingWithStitchedAndSampledFunctions() throws Exception {
        // red to blue in the left half with an exponential function, blue to green in the right half with samples
        List<String> objects = new ArrayList<>();
        objects.add(stream("/FunctionType 0 /Domain [0 1] /Size [2] /BitsPerSample 8 /Range [0 1 0 1 0 1]",
                "\u0000\u0000ÿ\u0000ÿ\u0000"));
        BufferedImage image = render("/Sh0 sh", "/Shading << /Sh0 << /ShadingType 2 /Coords [0 0 200 0]"
                + " /ColorSpace /DeviceRGB /Extend [true true] /Function << /FunctionType 3 /Domain [0 1]"
                + " /Functions [<< /FunctionType 2 /Domain [0 1] /C0 [1 0 0] /C1 [0 0 1] /N 1 >> 5 0 R]"
                + " /Bounds [0.5] /Encode [0 1 0 1] >> >> >>", objects);

        assertThat(isRed(at(image, 3, 100))).isTrue();
        assertThat(isBlue(at(image, 100, 100))).isTrue();
        assertThat(isGreen(at(image, 197, 100))).isTrue();
    }

    @Test
    void fillsWithShadingPatternThatStaysInPlaceWhenTheMatrixChanges() throws Exception {
        // the pattern runs from red at the left of the page to blue at the right, also after cm
        BufferedImage image = render("/Pattern cs /P0 scn 2 0 0 2 0 0 cm 0 25 100 50 re f",
                "/Pattern << /P0 << /PatternType 2 /Shading << /ShadingType 2 /Coords [0 0 200 0] "
                        + RED_TO_BLUE + " /Extend [true true] >> >> >>");

        assertThat(isRed(at(image, 5, 100))).isTrue();
        assertThat(isBlue(at(image, 195, 100))).isTrue();
        assertThat(isWhite(at(image, 100, 20))).isTrue();
        assertThat(isWhite(at(image, 100, 180))).isTrue();
    }

    @Test
    void fillsWithColouredTilingPattern() throws Exception {
        List<String> objects = new ArrayList<>();
        objects.add(stream("/PatternType 1 /PaintType 1 /TilingType 1 /BBox [0 0 20 20] /XStep 20 /YStep 20"
                + " /Resources << >>", "1 0 0 rg 0 0 10 10 re f"));

        BufferedImage image = render("/Pattern cs /P0 scn 0 0 200 200 re f", "/Pattern << /P0 5 0 R >>", objects);

        assertThat(isRed(at(image, 5, 5))).isTrue();
        assertThat(isWhite(at(image, 15, 5))).isTrue();
        assertThat(isWhite(at(image, 5, 15))).isTrue();
        assertThat(isRed(at(image, 25, 5))).isTrue();
        assertThat(isRed(at(image, 185, 185))).isTrue();
    }

    @Test
    void fillsWithUncolouredTilingPatternInTheColourOfTheOperands() throws Exception {
        // the cell tries to be red, which an uncoloured pattern cannot be
        List<String> objects = new ArrayList<>();
        objects.add(stream("/PatternType 1 /PaintType 2 /TilingType 1 /BBox [0 0 20 20] /XStep 20 /YStep 20"
                + " /Resources << >>", "1 0 0 rg 0 0 10 10 re f"));

        BufferedImage image = render("/Cs0 cs 0 0 1 /P0 scn 0 0 200 200 re f",
                "/ColorSpace << /Cs0 [/Pattern /DeviceRGB] >> /Pattern << /P0 5 0 R >>", objects);

        assertThat(isBlue(at(image, 5, 5))).isTrue();
        assertThat(isWhite(at(image, 15, 15))).isTrue();
    }

    @Test
    void goesBackToPlainColourAfterPattern() throws Exception {
        List<String> objects = new ArrayList<>();
        objects.add(stream("/PatternType 1 /PaintType 1 /TilingType 1 /BBox [0 0 20 20] /XStep 20 /YStep 20"
                + " /Resources << >>", "1 0 0 rg 0 0 20 20 re f"));

        BufferedImage image = render("/Pattern cs /P0 scn 0 0 100 200 re f 0 0 1 rg 100 0 100 200 re f",
                "/Pattern << /P0 5 0 R >>", objects);

        assertThat(isRed(at(image, 50, 100))).isTrue();
        assertThat(isBlue(at(image, 150, 100))).isTrue();
    }

    @Test
    void stopsAtTilingPatternThatFillsWithItself() {
        List<String> objects = new ArrayList<>();
        objects.add(stream("/PatternType 1 /PaintType 1 /TilingType 1 /BBox [0 0 20 20] /XStep 20 /YStep 20"
                + " /Resources << /Pattern << /P0 5 0 R >> >>", "/Pattern cs /P0 scn 0 0 20 20 re f"));

        BufferedImage image = assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> render("/Pattern cs /P0 scn 0 0 200 200 re f", "/Pattern << /P0 5 0 R >>", objects));

        assertThat(image.getWidth()).isEqualTo(200);
    }

    @Test
    void doesNotDrawTilingPatternWithoutSteps() throws Exception {
        List<String> objects = new ArrayList<>();
        objects.add(stream("/PatternType 1 /PaintType 1 /TilingType 1 /BBox [0 0 20 20] /XStep 0 /YStep 0"
                + " /Resources << >>", "1 0 0 rg 0 0 20 20 re f"));

        BufferedImage image = render("/Pattern cs /P0 scn 0 0 200 200 re f", "/Pattern << /P0 5 0 R >>", objects);

        assertThat(isRed(at(image, 5, 5))).isFalse();
    }

    @Test
    void showsTextWithType3Font() throws Exception {
        // the glyph for "a" is a square of three quarters of the font size; the font has no glyph for "b"
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Font /Subtype /Type3 /FontBBox [0 0 1000 1000] /FontMatrix [0.001 0 0 0.001 0 0]"
                + " /CharProcs << /square 6 0 R >> /Encoding << /Type /Encoding /Differences [97 /square] >>"
                + " /FirstChar 97 /LastChar 97 /Widths [1000] /Resources << >> >>");
        objects.add(stream("", "1000 0 d0 0 0 750 750 re f"));

        BufferedImage image = render("BT /F0 20 Tf 10 100 Td 0 0 1 rg (aba) Tj ET", "/Font << /F0 5 0 R >>", objects);

        // the first square is at 10..25, nothing is drawn for "b", and the second square is at 30..45
        assertThat(isBlue(at(image, 17, 107))).isTrue();
        assertThat(isWhite(at(image, 27, 107))).isTrue();
        assertThat(isBlue(at(image, 37, 107))).isTrue();
        assertThat(isWhite(at(image, 17, 120))).isTrue();
        assertThat(isWhite(at(image, 50, 107))).isTrue();
    }

    @Test
    void drawsUncolouredType3GlyphInTheColourOfTheText() throws Exception {
        // the glyph declares itself uncoloured with d1 and then tries to be red
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Font /Subtype /Type3 /FontBBox [0 0 1000 1000] /FontMatrix [0.001 0 0 0.001 0 0]"
                + " /CharProcs << /square 6 0 R >> /Encoding << /Type /Encoding /Differences [97 /square] >>"
                + " /FirstChar 97 /LastChar 97 /Widths [1000] >>");
        objects.add(stream("", "1000 0 0 0 750 750 d1 1 0 0 rg 0 0 750 750 re f"));

        BufferedImage image = render("BT /F0 20 Tf 10 100 Td 0 0 1 rg (a) Tj ET", "/Font << /F0 5 0 R >>", objects);

        assertThat(isBlue(at(image, 17, 107))).isTrue();
    }

    @Test
    void stopsAtType3GlyphThatShowsItself() {
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Font /Subtype /Type3 /FontBBox [0 0 1000 1000] /FontMatrix [0.001 0 0 0.001 0 0]"
                + " /CharProcs << /square 6 0 R >> /Encoding << /Type /Encoding /Differences [97 /square] >>"
                + " /FirstChar 97 /LastChar 97 /Widths [1000] /Resources << /Font << /F0 5 0 R >> >> >>");
        objects.add(stream("", "1000 0 d0 BT /F0 500 Tf (aaaaaaaaaa) Tj ET"));

        BufferedImage image = assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> render("BT /F0 20 Tf 10 100 Td (aaaaaaaaaa) Tj ET", "/Font << /F0 5 0 R >>", objects));

        assertThat(image.getWidth()).isEqualTo(200);
    }

    @Test
    void wrapsType1FontProgramInPfbSegments() {
        byte[] clear = "%!PS-AdobeFont-1.0\ncurrentfile eexec\n".getBytes(StandardCharsets.ISO_8859_1);
        byte[] encrypted = {1, 2, 3, 4, 5};
        byte[] trailer = "0000\ncleartomark\n".getBytes(StandardCharsets.ISO_8859_1);
        byte[] program = concat(clear, encrypted, trailer);
        byte[] expected = concat(
                new byte[]{(byte) 0x80, 1, (byte) clear.length, 0, 0, 0}, clear,
                new byte[]{(byte) 0x80, 2, (byte) encrypted.length, 0, 0, 0}, encrypted,
                new byte[]{(byte) 0x80, 1, (byte) trailer.length, 0, 0, 0}, trailer,
                new byte[]{(byte) 0x80, 3});

        assertThat(OpenPdfCorePageRenderer.toPfb(program, clear.length, encrypted.length)).isEqualTo(expected);
        // a program that is in PFB format already is left alone
        assertThat(OpenPdfCorePageRenderer.toPfb(expected, 0, 0)).isSameAs(expected);
    }

    @Test
    void findsThePartsOfType1FontProgramWithoutUsableLengths() {
        byte[] clear = "%!PS-AdobeFont-1.0\ncurrentfile eexec\n".getBytes(StandardCharsets.ISO_8859_1);
        byte[] encrypted = {1, 2, 3, 4, 5};
        byte[] program = concat(clear, encrypted);
        byte[] expected = concat(
                new byte[]{(byte) 0x80, 1, (byte) clear.length, 0, 0, 0}, clear,
                new byte[]{(byte) 0x80, 2, (byte) encrypted.length, 0, 0, 0}, encrypted,
                new byte[]{(byte) 0x80, 3});

        assertThat(OpenPdfCorePageRenderer.toPfb(program, 0, 0)).isEqualTo(expected);
        assertThat(OpenPdfCorePageRenderer.toPfb(program, 1_000_000, 5)).isEqualTo(expected);
        assertThat(OpenPdfCorePageRenderer.toPfb(program, clear.length, Integer.MAX_VALUE)).isEqualTo(expected);
        assertThat(OpenPdfCorePageRenderer.toPfb(program, -1, -1)).isEqualTo(expected);
        // nothing to go by: the data is passed on as it is
        byte[] other = {7, 8, 9};
        assertThat(OpenPdfCorePageRenderer.toPfb(other, 0, 0)).isSameAs(other);
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    private static BufferedImage render(String content, String resources) throws Exception {
        return render(content, resources, new ArrayList<>());
    }

    /**
     * Renders a page of 200 x 200 points. The objects that are passed in get the numbers from 5.
     */
    private static BufferedImage render(String content, String resources, List<String> more) throws Exception {
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>");
        objects.add("<< /Type /Pages /Kids [3 0 R] /Count 1 >>");
        objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Resources << " + resources
                + " >> /Contents 4 0 R >>");
        objects.add(stream("", content));
        objects.addAll(more);
        try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(pdf(objects))) {
            return renderer.renderPage(1, 72f);
        }
    }

    private static String stream(String entries, String content) {
        return "<< " + entries + " /Length " + content.length() + " >>\nstream\n" + content + "\nendstream";
    }

    /**
     * Builds a PDF file from the bodies of its objects, which are numbered from 1.
     */
    private static byte[] pdf(List<String> objects) {
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        for (int k = 0; k < objects.size(); k++) {
            offsets.add(pdf.length());
            pdf.append(k + 1).append(" 0 obj\n").append(objects.get(k)).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objects.size() + 1).append("\n0000000000 65535 f \n");
        for (int offset : offsets) {
            pdf.append(String.format("%010d 00000 n ", offset)).append('\n');
        }
        pdf.append("trailer\n<< /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    /**
     * The colour of a point of the page, with the origin at the bottom left as in PDF.
     */
    private static int at(BufferedImage image, int x, int y) {
        return image.getRGB(x, image.getHeight() - 1 - y);
    }

    private static boolean isRed(int argb) {
        return red(argb) > 180 && green(argb) < 80 && blue(argb) < 80;
    }

    private static boolean isGreen(int argb) {
        return red(argb) < 80 && green(argb) > 180 && blue(argb) < 80;
    }

    private static boolean isBlue(int argb) {
        return red(argb) < 80 && green(argb) < 80 && blue(argb) > 180;
    }

    private static boolean isWhite(int argb) {
        return red(argb) > 240 && green(argb) > 240 && blue(argb) > 240;
    }

    private static int red(int argb) {
        return (argb >> 16) & 0xFF;
    }

    private static int green(int argb) {
        return (argb >> 8) & 0xFF;
    }

    private static int blue(int argb) {
        return argb & 0xFF;
    }
}
