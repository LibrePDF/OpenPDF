package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.TextRenderingOptions;
import org.openpdf.text.pdf.GlyphSubstitution.Glyph;

/**
 * Tests Khmer text, see <a href="https://github.com/LibrePDF/OpenPDF/issues/1264">issue 1264</a>. The expected glyphs
 * are the glyphs that HarfBuzz returns for the same text and font.
 */
class KhmerShaperTest {

    private static final String NOTO_SANS_KHMER = "fonts/NotoSansKhmer/NotoSansKhmer-Regular.ttf";

    @Test
    void leftVowelIsWrittenBeforeTheBaseConsonant() {
        // LO, sign E, KHA: the word of the issue
        assertThat(codePoints("\u179B\u17C1\u1781")).containsExactly(0x17C1, 0x179B, 0x1781);
    }

    @Test
    void leftVowelIsWrittenBeforeTheSubscriptConsonants() {
        // KHA, Coeng, MO, sign AE, RO
        assertThat(codePoints("\u1781\u17D2\u1798\u17C2\u179A"))
                .containsExactly(0x17C2, 0x1781, 0x17D2, 0x1798, 0x179A);
    }

    @Test
    void splitVowelGetsTheSignEBeforeTheBaseConsonant() {
        // KA, sign OO
        assertThat(codePoints("\u1780\u17C4")).containsExactly(0x17C1, 0x1780, 0x17C4);
    }

    @Test
    void subscriptRoIsWrittenBeforeTheBaseConsonant() {
        // KA, Coeng, RO, sign OO, MO
        List<Glyph> glyphs = KhmerShaper.glyphs("\u1780\u17D2\u179A\u17C4\u1798", codePoint -> codePoint);
        assertThat(glyphs).extracting(Glyph::codePoint)
                .containsExactly(0x17C1, 0x17D2, 0x179A, 0x1780, 0x17C4, 0x1798);
        assertThat(glyphs).extracting(Glyph::features).containsExactly(
                GlyphSubstitution.FEATURE_POST_BASE | GlyphSubstitution.FEATURE_AFTER_RO,
                GlyphSubstitution.FEATURE_POST_BASE | GlyphSubstitution.FEATURE_PRE_BASE,
                GlyphSubstitution.FEATURE_POST_BASE | GlyphSubstitution.FEATURE_PRE_BASE,
                0,
                GlyphSubstitution.FEATURE_POST_BASE | GlyphSubstitution.FEATURE_AFTER_RO,
                0);
    }

    @Test
    void otherTextKeepsItsOrder() {
        assertThat(codePoints("a\u17C1b \u0E40\u0E01")).containsExactly('a', 0x17C1, 'b', ' ', 0x0E40, 0x0E01);
        assertThat(KhmerShaper.containsKhmer("abc \u0E40\u0E01")).isFalse();
        assertThat(KhmerShaper.containsKhmer("abc \u179B")).isTrue();
    }

    @Test
    void charactersWithoutGlyphAreLeftOut() {
        assertThat(KhmerShaper.glyphs("\u179B\u17C1\u1781", codePoint -> codePoint == 0x17C1 ? -1 : codePoint))
                .extracting(Glyph::codePoint).containsExactly(0x179B, 0x1781);
    }

    @Test
    void lineIsNotBrokenInASyllable() {
        // KA, Coeng, RO, sign OO, MO
        String text = "\u1780\u17D2\u179A\u17C4\u1798\u1780\u17D2\u179A\u17C4\u1798";
        assertThat(KhmerShaper.syllableStart(text, 4)).isEqualTo(4);
        assertThat(KhmerShaper.syllableStart(text, 5)).isEqualTo(5);
        assertThat(KhmerShaper.syllableStart(text, 6)).isEqualTo(5);
        assertThat(KhmerShaper.syllableStart(text, 7)).isEqualTo(5);
        assertThat(KhmerShaper.syllableStart(text, 8)).isEqualTo(5);
        assertThat(KhmerShaper.syllableStart(text, 9)).isEqualTo(9);
        // the first syllable cannot be moved to the next line
        assertThat(KhmerShaper.syllableStart(text, 2)).isEqualTo(2);
        assertThat(KhmerShaper.syllableStart("abc", 2)).isEqualTo(2);
    }

    @Test
    void khmerWordsAreWrittenWithTheGlyphsOfTheirSyllables() throws IOException {
        BaseFont font = BaseFont.createFont(NOTO_SANS_KHMER, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        // លេខ: the sign E is written first
        assertThat(glyphs(font, "\u179B\u17C1\u1781")).containsExactly(107, 55, 26);
        // ក្រោម: the sign E and the subscript RO are written first, KA and the right part of the sign OO are joined
        assertThat(glyphs(font, "\u1780\u17D2\u179A\u17C4\u1798")).containsExactly(107, 196, 212, 52);
        // ស្ត្រី: the subscript RO is written first, the subscript TA is one glyph
        assertThat(glyphs(font, "\u179F\u17D2\u178F\u17D2\u179A\u17B8")).containsExactly(196, 59, 180, 85);
        // កម្ពុជា: the subscript PO is one glyph, CO and the sign AA are joined
        assertThat(glyphs(font, "\u1780\u1798\u17D2\u1796\u17BB\u1787\u17B6")).containsExactly(25, 52, 189, 91, 226);
    }

    @Test
    void ligatureSkipsTheMarksThatItsLookupIgnores() throws IOException {
        BaseFont font = BaseFont.createFont(NOTO_SANS_KHMER, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        // ញ៉ាំ: NYO and the sign AA are joined, the sign Musikatoan between them is written after them
        assertThat(glyphs(font, "\u1789\u17C9\u17B6\u17C6")).containsExactly(230, 91, 113);
        // ស្មា: SA and the sign AA are joined, the subscript MO between them is written after them
        assertThat(glyphs(font, "\u179F\u17D2\u1798\u17B6")).containsExactly(278, 192);
    }

    @Test
    void widthOfKhmerTextIsTheWidthOfItsGlyphs() throws IOException {
        BaseFont font = BaseFont.createFont(NOTO_SANS_KHMER, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        TrueTypeFontUnicode unicodeFont = (TrueTypeFontUnicode) font;
        String text = "\u1780\u1798\u17D2\u1796\u17BB\u1787\u17B6";
        int width = 0;
        for (int glyph : glyphs(font, text)) {
            width += unicodeFont.getGlyphWidth(glyph);
        }
        assertThat(font.getWidth(text)).isEqualTo(width);
        // the Coeng and the subscript consonant are one glyph without a width
        assertThat(font.getWidth(text))
                .isLessThan(text.chars().map(font::getWidth).sum());
    }

    @Test
    void khmerDocumentIsWrittenWithSubstitutedGlyphsByDefault() throws IOException {
        BaseFont font = BaseFont.createFont(NOTO_SANS_KHMER, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter writer = PdfWriter.getInstance(document, output);
            writer.setCompressionLevel(0);
            assertThat(document.isGlyphSubstitutionEnabled()).isTrue();
            document.open();
            document.add(new Paragraph("\u179B\u17C1\u1781", new Font(font, 14)));
        }
        try (PdfReader reader = new PdfReader(output.toByteArray())) {
            String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            // the glyphs 107, 55 and 26 as two-byte codes
            assertThat(content).contains("(\u0000k\u00007\u0000\u001A)Tj");
        }
    }

    @Test
    void longKhmerTextIsBrokenBetweenSyllables() throws IOException {
        BaseFont font = BaseFont.createFont(NOTO_SANS_KHMER, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        // ក្រោម, written without spaces as Khmer is
        String text = "\u1780\u17D2\u179A\u17C4\u1798".repeat(40);
        int[] word = glyphs(font, "\u1780\u17D2\u179A\u17C4\u1798");
        StringBuilder expected = new StringBuilder();
        for (int glyph : word) {
            expected.append((char) (glyph >> 8)).append((char) (glyph & 0xFF));
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A5)) {
            PdfWriter.getInstance(document, output).setCompressionLevel(0);
            document.open();
            document.add(new Paragraph(text, new Font(font, 14)));
        }
        try (PdfReader reader = new PdfReader(output.toByteArray())) {
            String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            Matcher lines = Pattern.compile("\\((.*?)\\)Tj", Pattern.DOTALL).matcher(content);
            int words = 0;
            int lineCount = 0;
            while (lines.find()) {
                String line = lines.group(1);
                // every line has whole words only
                assertThat(line).isEqualTo(expected.toString().repeat(line.length() / expected.length()));
                words += line.length() / expected.length();
                lineCount++;
            }
            assertThat(words).isEqualTo(40);
            assertThat(lineCount).isGreaterThan(2);
        }
    }

    private static int[] codePoints(String text) {
        return KhmerShaper.glyphs(text, codePoint -> codePoint).stream().mapToInt(Glyph::codePoint).toArray();
    }

    private static int[] glyphs(BaseFont font, String text) {
        FontDetails details = new FontDetails(null, null, font);
        byte[] bytes = details.convertToBytes(text,
                new TextRenderingOptions(TextRenderingOptions.DOCUMENT_LANGUAGE_DEFAULT, true));
        int[] glyphs = new int[bytes.length / 2];
        for (int i = 0; i < glyphs.length; i++) {
            glyphs[i] = ((bytes[2 * i] & 0xFF) << 8) | (bytes[2 * i + 1] & 0xFF);
        }
        return glyphs;
    }
}
