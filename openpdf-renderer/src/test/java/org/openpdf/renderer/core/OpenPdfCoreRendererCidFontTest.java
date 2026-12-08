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
import static org.assertj.core.api.Assertions.within;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;

import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Text in a Type 0 font with the Identity-H CMap, as OpenPDF writes it for an embedded TrueType font. The page is
 * rendered at 72 dpi, so that a point of the page is a pixel of the image. Java2D draws an antialiased glyph at a whole
 * pixel, so a glyph may be up to half a pixel from its exact position; the reference image is compared with that in
 * mind.
 */
class OpenPdfCoreRendererCidFontTest {

    private static final String FONT = "font-fallback/LiberationSans-Regular.ttf";
    private static final float SIZE = 40f;
    private static final float X = 20f;
    private static final float BASELINE = 80f;
    private static final int WIDTH = 400;
    private static final int HEIGHT = 200;
    private static final String BLACK_TEXT = "Hamburg";
    private static final String RED_TEXT = "efonts";
    private static final int TOLERANCE = 16;

    @Test
    void drawsIdentityHTextWithTheGlyphsOfTheEmbeddedFont() throws Exception {
        BaseFont baseFont = identityH();
        BufferedImage rendered = render(baseFont);

        BufferedImage expected = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = expected.createGraphics();
        try {
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, WIDTH, HEIGHT);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            Font font = sourceFont().deriveFont(SIZE);
            float x = X;
            g2.setColor(Color.BLACK);
            x = drawPlaced(g2, font, baseFont, BLACK_TEXT, x);
            g2.setColor(Color.RED);
            drawPlaced(g2, font, baseFont, RED_TEXT, x);
        } finally {
            g2.dispose();
        }

        int ink = 0;
        int misplaced = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                if (luminance(expected.getRGB(x, y)) < 160) {
                    ink++;
                }
                if (!isShadeAround(expected, x, y, luminance(rendered.getRGB(x, y)))) {
                    misplaced++;
                }
            }
        }
        assertThat(ink).as("the reference text must have ink").isGreaterThan(1000);
        assertThat(misplaced)
                .as("pixels that are no shade of the glyphs of the font program within a pixel of their PDF position")
                .isLessThan(ink / 100);
    }

    @Test
    void startsEachStringWhereThePreviousOneEnds() throws Exception {
        BaseFont baseFont = identityH();
        BufferedImage rendered = render(baseFont);

        Font font = sourceFont().deriveFont(SIZE);
        FontRenderContext context = new FontRenderContext(null, true, true);
        double leftSideBearing = font.createGlyphVector(context, RED_TEXT.substring(0, 1))
                .getGlyphVisualBounds(0).getBounds2D().getMinX();
        double expected = X + baseFont.getWidthPoint(BLACK_TEXT, SIZE) + leftSideBearing;

        assertThat((double) leftmostRedColumn(rendered)).isCloseTo(expected, within(2d));
    }

    private static float drawPlaced(Graphics2D g2, Font font, BaseFont baseFont, String text, float start) {
        GlyphVector glyphs = font.createGlyphVector(g2.getFontRenderContext(), text);
        float x = start;
        for (int i = 0; i < text.length(); i++) {
            glyphs.setGlyphPosition(i, new Point2D.Float(x, HEIGHT - BASELINE));
            x += baseFont.getWidthPoint(text.charAt(i), SIZE);
        }
        g2.drawGlyphVector(glyphs, 0f, 0f);
        return x;
    }

    /**
     * Tells whether a luminance lies between the darkest and the lightest pixel of an image around a point, so that
     * it is a shade the image would have there if it were moved by up to a pixel.
     */
    private static boolean isShadeAround(BufferedImage image, int x, int y, int luminance) {
        int darkest = 255;
        int lightest = 0;
        for (int j = Math.max(0, y - 1); j <= Math.min(HEIGHT - 1, y + 1); j++) {
            for (int i = Math.max(0, x - 1); i <= Math.min(WIDTH - 1, x + 1); i++) {
                int around = luminance(image.getRGB(i, j));
                darkest = Math.min(darkest, around);
                lightest = Math.max(lightest, around);
            }
        }
        return luminance >= darkest - TOLERANCE && luminance <= lightest + TOLERANCE;
    }

    private static int leftmostRedColumn(BufferedImage image) {
        for (int x = 0; x < image.getWidth(); x++) {
            for (int y = 0; y < image.getHeight(); y++) {
                int rgb = image.getRGB(x, y);
                int red = (rgb >> 16) & 0xff;
                int green = (rgb >> 8) & 0xff;
                if (red > 200 && green < 100) {
                    return x;
                }
            }
        }
        return -1;
    }

    private static int luminance(int rgb) {
        return (((rgb >> 16) & 0xff) * 299 + ((rgb >> 8) & 0xff) * 587 + (rgb & 0xff) * 114) / 1000;
    }

    private static BufferedImage render(BaseFont baseFont) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(new Rectangle(WIDTH, HEIGHT));
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        PdfContentByte content = writer.getDirectContent();
        content.beginText();
        content.setFontAndSize(baseFont, SIZE);
        content.setTextMatrix(X, BASELINE);
        content.showText(BLACK_TEXT);
        content.setColorFill(Color.RED);
        content.showText(RED_TEXT);
        content.endText();
        document.close();
        try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(out.toByteArray())) {
            return renderer.renderPage(1, 72f);
        }
    }

    private static BaseFont identityH() throws Exception {
        URL font = OpenPdfCoreRendererCidFontTest.class.getClassLoader().getResource(FONT);
        assertThat(font).isNotNull();
        return BaseFont.createFont(font.toString(), BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
    }

    private static Font sourceFont() throws Exception {
        try (InputStream in = OpenPdfCoreRendererCidFontTest.class.getClassLoader().getResourceAsStream(FONT)) {
            assertThat(in).isNotNull();
            return Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(in.readAllBytes()));
        }
    }
}
