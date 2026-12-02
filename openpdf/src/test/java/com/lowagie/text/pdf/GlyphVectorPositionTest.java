package com.lowagie.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphMetrics;
import java.awt.font.GlyphVector;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import com.lowagie.text.Document;
import com.lowagie.text.PageSize;

/**
 * Tests that {@link PdfContentByte#showText(GlyphVector, int, int)} honors the X positions of the glyphs in a glyph
 * vector.
 */
class GlyphVectorPositionTest {

    private static final String FONT = "/fonts/liberation-serif/LiberationSerif-Regular.ttf";
    private static final float FONT_SIZE = 10f;

    @Test
    void glyphsAtTheirAdvancesAreShownWithTj() throws Exception {
        GlyphVector glyphVector = mockGlyphVector(new int[]{36, 37, 38}, new double[]{0, 10, 20, 30}, 10f);

        String content = renderContent(glyphVector);

        assertThat(content).contains("Tj").doesNotContain("TJ");
    }

    @Test
    void glyphOffFromItsAdvanceIsMovedWithTjDisplacement() throws Exception {
        // the third glyph is 5 units to the right of where the advance of the second glyph puts it
        GlyphVector glyphVector = mockGlyphVector(new int[]{36, 37, 38}, new double[]{0, 10, 25, 35}, 10f);

        String content = renderContent(glyphVector);

        // 5 user space units at font size 10 are 500 thousandths of a text space unit, to the right
        assertThat(content).contains("]TJ").contains("-500").doesNotContain("Tj");
    }

    @Test
    void nonGlyphsAreSkippedWhenComparingPositions() throws Exception {
        // 0xFFFF is a non-glyph that AWT emits with a zero advance, for example for a ligature component
        GlyphVector glyphVector = mockGlyphVector(new int[]{36, 0xFFFF, 37}, new double[]{0, 10, 10, 20}, 10f);
        when(glyphVector.getGlyphMetrics(1)).thenReturn(glyphMetrics(0f));

        String content = renderContent(glyphVector);

        assertThat(content).contains("Tj").doesNotContain("TJ");
    }

    @Test
    void layoutOfLatinTextNeedsNoAdjustment() throws Exception {
        byte[] fontBytes = readFont();
        Font awtFont = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(fontBytes)).deriveFont(FONT_SIZE);
        String text = "Hello";
        GlyphVector glyphVector = awtFont.layoutGlyphVector(new FontRenderContext(null, true, true),
                text.toCharArray(), 0, text.length(), Font.LAYOUT_LEFT_TO_RIGHT);

        String content = renderContent(glyphVector);

        assertThat(content).contains("Tj").doesNotContain("TJ");
    }

    private static GlyphVector mockGlyphVector(int[] glyphCodes, double[] xPositions, float advance) {
        GlyphVector glyphVector = mock(GlyphVector.class);
        when(glyphVector.getNumGlyphs()).thenReturn(glyphCodes.length);
        for (int i = 0; i < glyphCodes.length; i++) {
            when(glyphVector.getGlyphCode(i)).thenReturn(glyphCodes[i]);
        }
        for (int i = 0; i < xPositions.length; i++) {
            when(glyphVector.getGlyphPosition(i)).thenReturn(new Point2D.Double(xPositions[i], 0));
        }
        when(glyphVector.getGlyphMetrics(anyInt())).thenReturn(glyphMetrics(advance));
        return glyphVector;
    }

    private static GlyphMetrics glyphMetrics(float advance) {
        return new GlyphMetrics(advance, new Rectangle2D.Float(), GlyphMetrics.STANDARD);
    }

    private static String renderContent(GlyphVector glyphVector) throws Exception {
        BaseFont baseFont = BaseFont.createFont("LiberationSerif-Regular.ttf", BaseFont.IDENTITY_H,
                BaseFont.EMBEDDED, true, readFont(), null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            PdfContentByte cb = writer.getDirectContent();
            cb.beginText();
            cb.setFontAndSize(baseFont, FONT_SIZE);
            cb.setTextMatrix(50, 700);
            cb.showText(glyphVector);
            cb.endText();
        }
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            return new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
        }
    }

    private static byte[] readFont() throws IOException {
        try (InputStream in = GlyphVectorPositionTest.class.getResourceAsStream(FONT)) {
            assertThat(in).isNotNull();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
            return bytes.toByteArray();
        }
    }
}
