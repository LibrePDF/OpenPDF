package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.Phrase;

/**
 * A font created with an explicit standard family has no {@code BaseFont} yet. It must keep that
 * family when rendered, also for text containing characters above U+00FF, instead of being
 * replaced by the embedded Liberation Sans fallback. The fallback is only for the default font
 * without a family. See issue #970.
 */
class PdfChunkStandardFontTest {

    // Bullet and euro sign are above U+00FF, which triggered the fallback before the fix.
    private static final String TEXT_WITH_CHAR_ABOVE_00FF = "Hello \u2022 \u20AC";

    @Test
    void courierFontFromConstructorIsKeptForTextAbove00FF() {
        Font font = new Font(Font.COURIER, 12, Font.NORMAL);

        assertThat(postscriptFontName(new Chunk(TEXT_WITH_CHAR_ABOVE_00FF, font)))
                .isEqualTo(BaseFont.COURIER);
    }

    @Test
    void explicitStandardFamiliesAreKeptForTextAbove00FF() {
        assertThat(postscriptFontName(new Chunk(TEXT_WITH_CHAR_ABOVE_00FF,
                new Font(Font.TIMES_ROMAN, 12, Font.NORMAL))))
                .isEqualTo(BaseFont.TIMES_ROMAN);
        assertThat(postscriptFontName(new Chunk(TEXT_WITH_CHAR_ABOVE_00FF,
                new Font(Font.HELVETICA, 12, Font.BOLD))))
                .isEqualTo(BaseFont.HELVETICA_BOLD);
        assertThat(postscriptFontName(new Chunk(TEXT_WITH_CHAR_ABOVE_00FF,
                new Font(Font.COURIER, 12, Font.BOLDITALIC))))
                .isEqualTo(BaseFont.COURIER_BOLDOBLIQUE);
    }

    @Test
    void constructorFontMatchesFontFactoryFontForTextAbove00FF() {
        Font fromConstructor = new Font(Font.COURIER, 12, Font.NORMAL);
        Font fromFactory = FontFactory.getFont("Courier", 12, Font.NORMAL);

        assertThat(postscriptFontName(new Chunk(TEXT_WITH_CHAR_ABOVE_00FF, fromConstructor)))
                .isEqualTo(postscriptFontName(new Chunk(TEXT_WITH_CHAR_ABOVE_00FF, fromFactory)));
    }

    @Test
    void defaultFontStillFallsBackToEmbeddedFontForTextAbove00FF() {
        assertThat(postscriptFontName(new Chunk(TEXT_WITH_CHAR_ABOVE_00FF, new Font())))
                .isEqualTo("LiberationSans");
    }

    @Test
    void explicitStandardFamilyFallsBackForTextTheFontCannotEncode() {
        // Greek and Cyrillic are not in WinAnsiEncoding, so Helvetica would drop these characters.
        assertThat(postscriptFontName(new Chunk("Greek \u03b1\u03b2\u03b3",
                new Font(Font.HELVETICA, 12, Font.NORMAL))))
                .isEqualTo("LiberationSans");
        assertThat(postscriptFontName(new Chunk("Cyrillic \u0416\u0438",
                new Font(Font.COURIER, 12, Font.NORMAL))))
                .isEqualTo("LiberationSans");
    }

    @Test
    void documentWithTextTheStandardFontCannotEncodeUsesTheFallbackFont() throws Exception {
        Document document = new Document();
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, stream);
        document.open();
        document.add(new Phrase("Greek \u03b1\u03b2\u03b3 end", new Font(Font.HELVETICA, 12, Font.NORMAL)));
        document.close();

        String pdf = stream.toString(StandardCharsets.ISO_8859_1);
        assertThat(pdf).contains("LiberationSans");
        assertThat(pdf).doesNotContain("/BaseFont/" + BaseFont.HELVETICA);
    }

    @Test
    void fallbackFontKeepsBoldAndItalicStyle() {
        // Polish letters are not in WinAnsiEncoding. The fallback font has no bold or italic face,
        // so the style is simulated. See issue #1251.
        String polish = "a\u0105c\u0107e\u0119l\u0142";

        PdfChunk bold = new PdfChunk(new Chunk(polish, new Font(Font.HELVETICA, 20, Font.BOLD)), null);
        assertThat(bold.font().getFont().getPostscriptFontName()).isEqualTo("LiberationSans");
        assertThat(bold.isAttribute(Chunk.TEXTRENDERMODE)).isTrue();
        assertThat(bold.isAttribute(Chunk.SKEW)).isFalse();

        PdfChunk italic = new PdfChunk(new Chunk(polish, new Font(Font.HELVETICA, 20, Font.ITALIC)), null);
        assertThat(italic.isAttribute(Chunk.TEXTRENDERMODE)).isFalse();
        assertThat(italic.isAttribute(Chunk.SKEW)).isTrue();

        PdfChunk boldItalic = new PdfChunk(new Chunk(polish, new Font(Font.TIMES_ROMAN, 20, Font.BOLDITALIC)), null);
        assertThat(boldItalic.isAttribute(Chunk.TEXTRENDERMODE)).isTrue();
        assertThat(boldItalic.isAttribute(Chunk.SKEW)).isTrue();

        PdfChunk normal = new PdfChunk(new Chunk(polish, new Font(Font.HELVETICA, 20, Font.NORMAL)), null);
        assertThat(normal.isAttribute(Chunk.TEXTRENDERMODE)).isFalse();
        assertThat(normal.isAttribute(Chunk.SKEW)).isFalse();
    }

    @Test
    void standardFontDoesNotSimulateBoldAndItalic() {
        // Helvetica-BoldOblique is a face of its own.
        PdfChunk chunk = new PdfChunk(new Chunk("aacceell", new Font(Font.HELVETICA, 20, Font.BOLDITALIC)), null);

        assertThat(chunk.font().getFont().getPostscriptFontName()).isEqualTo(BaseFont.HELVETICA_BOLDOBLIQUE);
        assertThat(chunk.isAttribute(Chunk.TEXTRENDERMODE)).isFalse();
        assertThat(chunk.isAttribute(Chunk.SKEW)).isFalse();
    }

    @Test
    void documentWritesBoldTextInTheFallbackFontWithAStrokedOutline() throws Exception {
        assertThat(pageContentOf(new Phrase("a\u0105c\u0107e\u0119l\u0142", new Font(Font.HELVETICA, 20, Font.BOLD))))
                .contains("2 Tr");
        assertThat(pageContentOf(new Phrase("a\u0105c\u0107e\u0119l\u0142", new Font(Font.HELVETICA, 20, Font.NORMAL))))
                .doesNotContain("2 Tr");
    }

    @Test
    void defaultFontIsHelveticaForAsciiText() {
        assertThat(postscriptFontName(new Chunk("Hello", new Font())))
                .isEqualTo(BaseFont.HELVETICA);
    }

    @Test
    void pdfCellWithCourierConstructorFontUsesCourierForTextAbove00FF() throws Exception {
        Document document = new Document();
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, stream);
        document.open();
        Font font = new Font(Font.COURIER, 12, Font.NORMAL);
        PdfPTable table = new PdfPTable(1);
        table.addCell(new PdfPCell(new Phrase(TEXT_WITH_CHAR_ABOVE_00FF, font)));
        document.add(table);
        document.close();

        String pdf = stream.toString(StandardCharsets.ISO_8859_1);
        assertThat(pdf).contains("/BaseFont/" + BaseFont.COURIER);
        assertThat(pdf).doesNotContain("LiberationSans");
    }

    private static String pageContentOf(Phrase phrase) throws Exception {
        Document document = new Document();
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, stream);
        document.open();
        document.add(phrase);
        document.close();
        try (PdfReader reader = new PdfReader(stream.toByteArray())) {
            return new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
        }
    }

    private static String postscriptFontName(Chunk chunk) {
        return new PdfChunk(chunk, null).font().getFont().getPostscriptFontName();
    }
}
