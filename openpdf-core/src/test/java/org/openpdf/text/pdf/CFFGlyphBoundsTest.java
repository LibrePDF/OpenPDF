package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Issue #882: an OpenType font with CFF outlines has no table with the bounding boxes of its glyphs, so they are
 * calculated from the outlines.
 */
class CFFGlyphBoundsTest {

    private static final String OTF_RESOURCE = "fonts/jaldi/Jaldi-Bold.otf";

    @Test
    void ascentAndDescentOfTextInCffFont() throws IOException {
        BaseFont font = createFont(BaseFont.IDENTITY_H);

        assertThat(font.getAscent("A")).isEqualTo(610);
        assertThat(font.getAscentPoint("A", 10)).isCloseTo(6.1f, within(0.0001f));
        assertThat(font.getAscent("x")).isEqualTo(456);
        assertThat(font.getAscent("xA")).isEqualTo(610);
        assertThat(font.getDescent("g")).isEqualTo(-184);
        assertThat(font.getDescentPoint("g", 10)).isCloseTo(-1.84f, within(0.0001f));
        assertThat(font.getDescent("xg")).isEqualTo(-184);
    }

    @Test
    void charBBoxOfCffFont() throws IOException {
        BaseFont font = createFont(BaseFont.IDENTITY_H);

        assertThat(font.getCharBBox('A')).containsExactly(0, -2, 532, 610);
        assertThat(font.getCharBBox('g')).containsExactly(21, -184, 465, 461);
        assertThat(font.getCharBBox(' ')).isNull();
    }

    @Test
    void charBBoxOfCffFontWithSingleByteEncoding() throws IOException {
        BaseFont font = createFont(BaseFont.WINANSI);

        assertThat(font.getCharBBox('A')).containsExactly(0, -2, 532, 610);
        assertThat(font.getAscent("A")).isEqualTo(610);
        assertThat(font.getDescent("g")).isEqualTo(-184);
    }

    @Test
    void charBBoxOfEmbeddedCffFontWithSingleByteEncoding() throws IOException {
        BaseFont font = BaseFont.createFont("Jaldi-Bold.otf", BaseFont.WINANSI, BaseFont.EMBEDDED, false,
                readResource(), null);

        assertThat(font.getCharBBox('g')).containsExactly(21, -184, 465, 461);
    }

    @Test
    void glyphOutsideFontHasNoBounds() throws IOException {
        CFFGlyphBounds bounds = new CFFGlyphBounds(readCff());

        assertThat(bounds.getBounds(-1)).isNull();
        assertThat(bounds.getBounds(100_000)).isNull();
    }

    @Test
    void damagedFontHasNoBounds() throws IOException {
        byte[] cff = readCff();
        byte[] truncated = new byte[cff.length / 2];
        System.arraycopy(cff, 0, truncated, 0, truncated.length);
        byte[] garbage = new byte[200];
        Arrays.fill(garbage, (byte) 0xff);

        assertThat(new CFFGlyphBounds(new byte[0]).getBounds(1)).isNull();
        assertThat(new CFFGlyphBounds(garbage).getBounds(1)).isNull();
        CFFGlyphBounds bounds = new CFFGlyphBounds(truncated);
        for (int glyph = 0; glyph < 1300; ++glyph) {
            double[] box = bounds.getBounds(glyph);
            assertThat(box == null || box.length == 4).isTrue();
        }
    }

    @Test
    void charstringWithOverwrittenBytesDoesNotFail() throws IOException {
        byte[] cff = readCff();
        for (int seed = 1; seed <= 20; ++seed) {
            byte[] damaged = cff.clone();
            Random random = new Random(seed);
            for (int k = 0; k < 2000; ++k) {
                damaged[random.nextInt(damaged.length)] = (byte) random.nextInt(256);
            }
            CFFGlyphBounds bounds = new CFFGlyphBounds(damaged);
            for (int glyph = 0; glyph < 1300; ++glyph) {
                double[] box = bounds.getBounds(glyph);
                assertThat(box == null || box.length == 4).isTrue();
            }
        }
    }

    private static BaseFont createFont(String encoding) throws IOException {
        return BaseFont.createFont("Jaldi-Bold.otf", encoding, BaseFont.NOT_EMBEDDED, false, readResource(), null);
    }

    private static byte[] readCff() throws IOException {
        TrueTypeFont font = (TrueTypeFont) BaseFont.createFont("Jaldi-Bold.otf", BaseFont.IDENTITY_H,
                BaseFont.EMBEDDED, false, readResource(), null);
        return font.readCffFont();
    }

    private static byte[] readResource() throws IOException {
        try (InputStream stream = BaseFont.getResourceStream(OTF_RESOURCE, null)) {
            assertThat(stream).isNotNull();
            return stream.readAllBytes();
        }
    }
}
