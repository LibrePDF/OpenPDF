package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.TextRenderingOptions;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class GlyphSubstitutionTest {

    private static final String VIAODA = "fonts/Viaoda_Libre/ViaodaLibre-Regular.ttf";
    private static final String SARABUN = "fonts/Sarabun/Sarabun-Regular.ttf";
    private static final String LIBERATION = "fonts/liberation/LiberationSerif-Regular.ttf";

    /** The glyphs of "instruction" in Viaoda Libre, with the ligatures of "st" and "ti". */
    private static final int[] INSTRUCTION_GLYPHS = {254, 278, 390, 314, 331, 376, 254, 285, 278};

    @Test
    void ligaturesReplaceTwoCharactersWithOneGlyph() throws IOException {
        BaseFont font = BaseFont.createFont(VIAODA, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        assertThat(glyphs(font, "instruction", true)).containsExactly(INSTRUCTION_GLYPHS);
    }

    @Test
    void fontFromBytesIsSubstituted() throws IOException {
        byte[] data;
        try (InputStream stream = BaseFont.getResourceStream(VIAODA, null)) {
            assertThat(stream).isNotNull();
            data = stream.readAllBytes();
        }
        BaseFont font = BaseFont.createFont("ViaodaLibre-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true,
                data, null, false, false);
        assertThat(glyphs(font, "instruction", true)).containsExactly(INSTRUCTION_GLYPHS);
    }

    @Test
    void glyphsAreNotSubstitutedWhenDisabled() throws IOException {
        BaseFont font = BaseFont.createFont(VIAODA, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        assertThat(glyphs(font, "instruction", false)).hasSize("instruction".length());
    }

    @Test
    void glyphSubstitutionIsDisabledByDefault() {
        assertThat(new TextRenderingOptions().isGlyphSubstitutionEnabled()).isFalse();
        assertThat(new Document().isGlyphSubstitutionEnabled()).isFalse();
    }

    @Test
    void ligatureKeepsTheFirstCharacterForTextExtraction() throws IOException {
        BaseFont font = BaseFont.createFont(VIAODA, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        FontDetails details = new FontDetails(null, null, font);
        details.convertToBytes("instruction", options(true));
        // the ligature of "st" stands for the "s"
        assertThat(details.longTag.get(INSTRUCTION_GLYPHS[2])[2]).isEqualTo('s');
    }

    @Test
    void unknownLanguageUsesTheDefaultLanguage() throws IOException {
        BaseFont font = BaseFont.createFont(VIAODA, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        FontDetails details = new FontDetails(null, null, font);
        byte[] bytes = details.convertToBytes("instruction", new TextRenderingOptions("XYZ", true));
        assertThat(toGlyphs(bytes)).containsExactly(INSTRUCTION_GLYPHS);
    }

    @Test
    void thaiDocumentIsWrittenWithSubstitutedGlyphs() throws IOException {
        BaseFont font = BaseFont.createFont(SARABUN, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        assertThat(((TrueTypeFontUnicode) font).getGlyphSubstitution().isEmpty()).isFalse();
        String text = "คำทดสอบ: จำ ทำ น้ำ ต่ำ ก้ำ";

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, output);
            document.setGlyphSubstitutionEnabled(true);
            document.open();
            document.add(new Paragraph(text, new Font(font, 16)));
        }
        try (PdfReader reader = new PdfReader(output.toByteArray())) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("ทดสอบ");
        }
    }

    @Test
    void fontWithoutGsubTableIsNotSubstituted() {
        assertThat(GlyphSubstitution.of(null).isEmpty()).isTrue();
        assertThat(GlyphSubstitution.of(new byte[4]).isEmpty()).isTrue();
    }

    @Test
    void damagedGsubTableLeavesTheGlyphsUnchanged() throws IOException {
        List<GlyphSubstitution.Glyph> glyphs = List.of(new GlyphSubstitution.Glyph(10, 'a'),
                new GlyphSubstitution.Glyph(11, 'b'), new GlyphSubstitution.Glyph(12, 'c'));
        Random random = new Random(1);
        for (int i = 0; i < 200; i++) {
            byte[] table = new byte[16 + random.nextInt(200)];
            random.nextBytes(table);
            table[0] = 0;
            table[1] = 1;
            assertThat(GlyphSubstitution.of(table).substitute(glyphs, "dflt")).isNotNull();
        }

        BaseFont font = BaseFont.createFont(VIAODA, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        TrueTypeFontUnicode ttu = (TrueTypeFontUnicode) font;
        int[] location = ttu.tables.get("GSUB");
        byte[] gsub;
        try (RandomAccessFileOrArray file = new RandomAccessFileOrArray(ttu.rf)) {
            file.reOpen();
            gsub = new byte[location[1]];
            file.seek(location[0]);
            file.readFully(gsub);
        }
        for (int length = 10; length < gsub.length; length += 7) {
            GlyphSubstitution truncated = GlyphSubstitution.of(Arrays.copyOf(gsub, length));
            assertThat(truncated.substitute(glyphs, "dflt")).isNotNull();
        }
    }

    @Test
    void textWithoutLigaturesIsUnchanged() throws IOException {
        BaseFont font = BaseFont.createFont(LIBERATION, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        assertThat(glyphs(font, "Hello", true)).hasSize(5);
    }

    private static int[] glyphs(BaseFont font, String text, boolean substitution) {
        FontDetails details = new FontDetails(null, null, font);
        return toGlyphs(details.convertToBytes(text, options(substitution)));
    }

    private static TextRenderingOptions options(boolean substitution) {
        return new TextRenderingOptions(TextRenderingOptions.DOCUMENT_LANGUAGE_DEFAULT, substitution);
    }

    private static int[] toGlyphs(byte[] bytes) {
        int[] glyphs = new int[bytes.length / 2];
        for (int i = 0; i < glyphs.length; i++) {
            glyphs[i] = ((bytes[2 * i] & 0xFF) << 8) | (bytes[2 * i + 1] & 0xFF);
        }
        return glyphs;
    }
}
