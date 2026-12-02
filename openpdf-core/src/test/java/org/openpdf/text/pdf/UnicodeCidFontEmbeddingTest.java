package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Regression tests for GitHub issue LibrePDF/OpenPDF#1647.
 *
 * <p>When OpenPDF embeds a non-symbolic TrueType font with Identity-H encoding for a
 * filled form field, viewers that let the user edit the field assume the two-byte CIDs in
 * the content stream are Unicode code points and look the glyph up through the
 * CIDToGIDMap entry of the CIDFontType2 dictionary. The tests therefore enforce, through
 * the generated PDF only: every shown character must render through the glyph the font
 * program maps that character to, must extract back to the original text through the
 * ToUnicode CMap, the widths array W must give the per CID widths, and this must stay
 * consistent when the font is subset. Symbolic fonts and CFF (OpenType/CFF) fonts keep
 * the legacy /Identity behavior.</p>
 *
 * <p>All expected glyph indices, advance widths and glyph outlines are derived with
 * {@link TrueTypeTableReader} from the test fonts' own tables, independently of the
 * OpenPDF implementation.</p>
 */
@Timeout(120)
class UnicodeCidFontEmbeddingTest {

    private static final String LIBERATION_TTF = "src/test/resources/fonts/liberation/LiberationSerif-Regular.ttf";
    private static final String HEI_IVS_TTF = "src/test/resources/fonts/ivs/Hei_MSCS.ttf";
    private static final String WINE_SYMBOL_TTF = "src/test/resources/fonts/wine-symbol/symbol.ttf";
    private static final String JALDI_OTF = "src/test/resources/fonts/jaldi/Jaldi-Bold.otf";

    private static final String DIACRITICS = "Brcēnu café ś";

    /**
     * One shown item: the CID value expected in the content stream (or -1 when the CID
     * numbering of the item is not fixed by the convention), the glyph index the item must
     * render through, the Unicode text its CIDs must extract back to, and the expected
     * advance width in glyph space.
     */
    private record ShownItem(int expectedCid, int glyph, String unicode, double width) {
    }

    // ------------------------------------------------------------------
    // form field scenarios
    // ------------------------------------------------------------------

    /**
     * Issue #1647 scenario 1: a text field filled with diacritics, font embedded with
     * Identity-H, subsetting off. The CIDs in the appearance stream are the Unicode code
     * points, CIDToGIDMap is a stream mapping each used CID to the glyph index the font
     * maps the character to, ToUnicode maps the CIDs back to the Unicode text and W is
     * keyed by CID.
     */
    @Test
    void filledTextFieldWithDiacriticsUsesUnicodeCodepointCids() throws Exception {
        TrueTypeTableReader liberation = TrueTypeTableReader.fromFile(LIBERATION_TTF);
        byte[] pdf = fillForm(createFormPdf("f1"), LIBERATION_TTF, Map.of("f1", DIACRITICS), false, false);

        EmbeddedType0Font font = assertUnicodeCidFieldText(pdf, "f1", DIACRITICS, liberation);
        assertThat(font.hasCidToGidMapEntry()).isTrue();
        assertThat(font.cidToGidMap().length % 2).isZero();
    }

    /**
     * Issue #1647 scenario 1 with subsetting on: the same invariants must hold for the
     * subset font, whose glyph indices select the same outlines as the original font.
     */
    @Test
    void filledTextFieldWithDiacriticsUsesUnicodeCodepointCidsWhenSubset() throws Exception {
        TrueTypeTableReader liberation = TrueTypeTableReader.fromFile(LIBERATION_TTF);
        byte[] pdf = fillForm(createFormPdf("f1"), LIBERATION_TTF, Map.of("f1", DIACRITICS), false, true);

        assertUnicodeCidFieldText(pdf, "f1", DIACRITICS, liberation);
    }

    /**
     * Issue #1647 scenario 2: a character outside the Unicode BMP. Its CID cannot be the
     * code point, but whatever CID is used must select the glyph the font maps the astral
     * code point to and must extract back to the astral character.
     */
    @Test
    void filledTextFieldShowsNonBmpCharacterThroughMappedGlyph() throws Exception {
        TrueTypeTableReader hei = TrueTypeTableReader.fromFile(HEI_IVS_TTF);
        int astral = 0x20546;
        assertThat(hei.glyphOf(astral)).as("the font maps the astral code point").isPositive();
        String value = "㛇" + new String(Character.toChars(astral)) + "㜏";
        byte[] form = createFormPdf("f1");

        for (boolean subset : new boolean[]{false, true}) {
            byte[] pdf = fillForm(form, HEI_IVS_TTF, Map.of("f1", value), false, subset);
            assertUnicodeCidFieldText(pdf, "f1", value, hei);
        }
    }

    @Test
    void astralGlyphAndBmpCodePointWithTheSameNumberRemainDistinct() throws Exception {
        TrueTypeTableReader hei = TrueTypeTableReader.fromFile(HEI_IVS_TTF);
        String astral = Character.toString(0x21124);
        assertThat(hei.glyphOf(0x21124)).isEqualTo((int) 'ñ');
        byte[] form = createFormPdf("f1");

        for (String value : List.of("ñ" + astral + "ñ", astral + "ñ" + astral)) {
            for (boolean subset : new boolean[]{false, true}) {
                byte[] pdf = fillForm(form, HEI_IVS_TTF, Map.of("f1", value), false, subset);
                assertUnicodeCidFieldText(pdf, "f1", value, hei);
            }
        }
    }

    /**
     * Issue #1647 scenario 3: two different Unicode code points that the font maps to the
     * same glyph index (';' U+003B and the Greek question mark U+037E). Both code points
     * must be shown as their own CIDs, each mapping to the shared glyph, and each must
     * extract back to its own character.
     */
    @Test
    void filledTextFieldDistinguishesCodepointsThatShareAGlyph() throws Exception {
        TrueTypeTableReader liberation = TrueTypeTableReader.fromFile(LIBERATION_TTF);
        int semicolon = 0x3B;
        int greekQuestionMark = 0x37E;
        assertThat(liberation.glyphOf(greekQuestionMark)).as("precondition: both code points share a glyph")
                .isEqualTo(liberation.glyphOf(semicolon));
        String value = ";\u037E";

        byte[] pdf = fillForm(createFormPdf("f1"), LIBERATION_TTF, Map.of("f1", value), false, false);
        EmbeddedType0Font font = assertUnicodeCidFieldText(pdf, "f1", value, liberation);
        assertThat(font.glyphIndexForCid(semicolon)).isEqualTo(liberation.glyphOf(semicolon));
        assertThat(font.glyphIndexForCid(greekQuestionMark)).isEqualTo(liberation.glyphOf(greekQuestionMark));
        assertThat(font.widthForCid(semicolon)).isEqualTo(font.widthForCid(greekQuestionMark));
    }

    /**
     * Issue #1647 scenario 4: a Unicode variation sequence. The base character alone must
     * render through the font's default glyph for it, while the base character plus the
     * variation selector must render through the variant glyph of the font's format 14
     * cmap, and must extract back to the full sequence. Both fields share one embedded
     * font, so the single CIDToGIDMap must serve both.
     */
    @Test
    void filledTextFieldShowsVariationSequenceThroughVariantGlyph() throws Exception {
        TrueTypeTableReader hei = TrueTypeTableReader.fromFile(HEI_IVS_TTF);
        int base = 0x36C7;
        int selector = 0xE0101;
        assertThat(hei.ivsGlyphOf(base, selector)).as("precondition: the font has the variation sequence").isPositive();
        assertThat(hei.ivsGlyphOf(base, selector)).as("precondition: the variant glyph differs from the default glyph")
                .isNotEqualTo(hei.glyphOf(base));
        String baseText = new String(Character.toChars(base));
        String sequenceText = baseText + new String(Character.toChars(selector));
        byte[] form = createFormPdf("ivs", "plain");

        for (boolean subset : new boolean[]{false, true}) {
            byte[] pdf = fillForm(form, HEI_IVS_TTF, Map.of("ivs", sequenceText, "plain", baseText), false, subset);
            EmbeddedType0Font font = assertUnicodeCidFieldText(pdf, "ivs", sequenceText, hei);
            assertThat(font.glyphIndexForCid(hei.ivsGlyphOf(base, selector))).isEqualTo(hei.ivsGlyphOf(base, selector));
            assertUnicodeCidFieldText(pdf, "plain", baseText, hei);
        }
    }

    /**
     * Issue #1647 scenario 5: a symbolic font (Wine's Symbol). It keeps the legacy
     * behavior: the CIDs are the glyph indices and CIDToGIDMap is the name /Identity.
     * The shown text must still render through the glyphs of the font and extract back
     * to the field value.
     */
    @Test
    void filledTextFieldWithSymbolicFontKeepsIdentityCidToGidMap() throws Exception {
        TrueTypeTableReader symbol = TrueTypeTableReader.fromFile(WINE_SYMBOL_TTF);
        assertThat(symbol.hasCmapSubtable(3, 0)).as("precondition: the font is symbolic").isTrue();
        String value = "ab";
        byte[] form = createFormPdf("f1");

        for (boolean subset : new boolean[]{false, true}) {
            byte[] pdf = fillForm(form, WINE_SYMBOL_TTF, Map.of("f1", value), false, subset);
            EmbeddedType0Font font = assertLegacyCidFieldText(pdf, "f1", value, symbol, true);
            assertThat(font.isIdentityCidToGidMap()).as("a symbolic font keeps CIDToGIDMap /Identity").isTrue();
        }
    }

    /**
     * Issue #1647 scenario 6: a font whose BMP mappings live only in a (3,10) format 12
     * cmap subtable. The font is derived at test runtime by relabeling the (3,1) cmap
     * record of Hei_MSCS.ttf to (0,6), an encoding the library does not read. The BMP
     * characters must still use Unicode code point CIDs and render through the glyphs of
     * the format 12 subtable.
     */
    @Test
    void filledTextFieldWithOnlyAFormat12CmapUsesUnicodeCodepointCids(@TempDir Path tempDir) throws Exception {
        Path derived = fontWithOnlyFormat12Cmap(tempDir);
        TrueTypeTableReader hei = TrueTypeTableReader.fromFile(derived.toString());
        assertThat(hei.hasCmapSubtable(3, 10)).as("precondition: the derived font has the format 12 subtable").isTrue();
        assertThat(hei.hasCmapSubtable(3, 1)).as("precondition: the (3,1) record was relabeled").isFalse();
        String value = "㛇㜏";
        byte[] form = createFormPdf("f1");

        for (boolean subset : new boolean[]{false, true}) {
            byte[] pdf = fillForm(form, derived.toString(), Map.of("f1", value), false, subset);
            EmbeddedType0Font font = assertUnicodeCidFieldText(pdf, "f1", value, hei);
            assertThat(font.hasCidToGidMapEntry()).isTrue();
        }
    }

    /**
     * Edge case of issue #1647: a CFF (OpenType/CFF) font keeps the legacy behavior. The
     * descendant is a CIDFontType0 without a CIDToGIDMap entry, and the shown text must
     * still render through the glyphs of the font and extract back to the field value.
     */
    @Test
    void filledTextFieldWithCffFontKeepsCidFontType0WithoutCidToGidMap() throws Exception {
        TrueTypeTableReader jaldi = TrueTypeTableReader.fromFile(JALDI_OTF);
        String value = "Jaldi café";
        byte[] form = createFormPdf("f1");

        for (boolean subset : new boolean[]{false, true}) {
            byte[] pdf = fillForm(form, JALDI_OTF, Map.of("f1", value), false, subset);
            EmbeddedType0Font font = assertLegacyCidFieldText(pdf, "f1", value, jaldi, false);
            assertThat(font.descendantSubtype()).isEqualTo("/CIDFontType0");
            assertThat(font.hasCidToGidMapEntry()).as("a CIDFontType0 has no CIDToGIDMap entry").isFalse();
        }
    }

    /**
     * Edge case of issue #1647: with FOP glyph substitution enabled (the default when FOP
     * is on the class path), the glyph code CID path stays in effect and the font keeps
     * CIDToGIDMap /Identity. The diacritics must still render through their glyphs and
     * extract back to the field value.
     */
    @Test
    void filledTextFieldWithGlyphSubstitutionKeepsLegacyIdentityMap() throws Exception {
        TrueTypeTableReader liberation = TrueTypeTableReader.fromFile(LIBERATION_TTF);
        byte[] pdf = fillForm(createFormPdf("f1"), LIBERATION_TTF, Map.of("f1", DIACRITICS), true, false);

        EmbeddedType0Font font = assertLegacyCidFieldText(pdf, "f1", DIACRITICS, liberation, false);
        assertThat(font.isIdentityCidToGidMap()).isTrue();
    }

    // ------------------------------------------------------------------
    // plain content stream scenarios
    // ------------------------------------------------------------------

    /**
     * Plain document text shown through a Paragraph: the page text must extract back to
     * the original text, both through the ToUnicode CMap and through the repository's own
     * text extractor.
     */
    @Test
    void plainDocumentTextExtractsBackToOriginalText() throws Exception {
        TrueTypeTableReader liberation = TrueTypeTableReader.fromFile(LIBERATION_TTF);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        document.setGlyphSubstitutionEnabled(false);
        PdfWriter.getInstance(document, out);
        document.open();
        BaseFont font = BaseFont.createFont(LIBERATION_TTF, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        font.setSubset(false);
        document.add(new Paragraph(DIACRITICS, new Font(font, 12)));
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1))
                    .isEqualTo(DIACRITICS);
            EmbeddedType0Font type0 = EmbeddedType0Font.ofSinglePageFont(reader);
            List<byte[]> shown = EmbeddedType0Font.shownStrings(pageContent(reader));
            assertThat(shown).isNotEmpty();
            assertShownItems(type0, concat(shown), plainItems(DIACRITICS, liberation), liberation);
            assertThat(type0.decode(concat(shown))).isEqualTo(DIACRITICS);
        }
    }

    /**
     * Issue #1647 scenario 7: a document that shows plain text via
     * {@code PdfContentByte.showText(String)} and a java.awt GlyphVector via
     * {@code cb.showText(GlyphVector)}, both with the same BaseFont instance, font subset
     * off, glyph substitution disabled. Both shown texts must render through the glyphs
     * the font maps their characters to and extract back to the original text.
     */
    @Test
    void showTextStringAndGlyphVectorWithSameBaseFontBothRenderThroughMappedGlyphs() throws Exception {
        assertMixedPlainTextAndGlyphVector(false);
    }

    /**
     * Scenario 7 with the default glyph substitution enabled: both show paths use glyph
     * codes, and the same invariants must hold for the legacy font.
     */
    @Test
    void showTextStringAndGlyphVectorWithGlyphSubstitutionBothRenderThroughMappedGlyphs() throws Exception {
        assertMixedPlainTextAndGlyphVector(true);
    }

    private void assertMixedPlainTextAndGlyphVector(boolean glyphSubstitution) throws Exception {
        TrueTypeTableReader liberation = TrueTypeTableReader.fromFile(LIBERATION_TTF);
        String text = "café ś";
        GlyphVector glyphs = glyphVectorOf(text);
        assertThat(glyphs.getNumGlyphs()).as("one glyph per character of %s", text).isEqualTo(text.length());
        for (int i = 0; i < text.length(); i++) {
            assertThat(glyphs.getGlyphCode(i)).as("AWT glyph of '%s'", text.charAt(i))
                    .isEqualTo(liberation.glyphOf(text.charAt(i)));
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        // PdfWriter.getInstance propagates the document's glyph layout manager by disabling
        // glyph substitution on the shared options instance, so the flag is set afterwards,
        // when the writer's PdfDocument shares the document's options instance.
        document.setGlyphSubstitutionEnabled(glyphSubstitution);
        document.open();
        PdfContentByte cb = writer.getDirectContent();
        BaseFont font = BaseFont.createFont(LIBERATION_TTF, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        font.setSubset(false);
        cb.beginText();
        cb.setFontAndSize(font, 14);
        cb.setTextMatrix(50, 750);
        cb.showText(text);
        cb.setTextMatrix(50, 700);
        cb.showText(glyphs);
        cb.endText();
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            EmbeddedType0Font type0 = EmbeddedType0Font.ofSinglePageFont(reader);
            assertThat(type0.encodingName()).isEqualTo("/Identity-H");
            List<byte[]> shown = EmbeddedType0Font.shownStrings(pageContent(reader));
            assertThat(shown).hasSize(2);
            // With glyph substitution the string path shows glyph code CIDs, like the GlyphVector
            // path; without it, the string path uses Unicode code point CIDs. The GlyphVector path
            // uses the glyph codes the vector laid out. Either way, both shown texts must render
            // through the glyphs the font maps their characters to and extract back.
            List<ShownItem> stringItems = glyphSubstitution
                    ? legacyItems(text, liberation, false)
                    : plainItems(text, liberation);
            assertShownItems(type0, shown.get(0), stringItems, liberation);
            assertThat(type0.decode(shown.get(0))).as("the showText(String) part").isEqualTo(text);
            assertShownItems(type0, shown.get(1), glyphVectorItems(glyphs, text, liberation), liberation);
            assertThat(type0.decode(shown.get(1))).as("the showText(GlyphVector) part").isEqualTo(text);
        }
    }

    /**
     * The glyph vector of an astral character must select the original outline and extract back
     * to its code point, including when its glyph index equals a previously shown BMP character.
     */
    @ParameterizedTest
    @CsvSource({"𠕆,㛇", "𡄤,ñ"})
    void showTextStringAndGlyphVectorWithAstralCharacterBothExtractBack(String astralText, String plain)
            throws Exception {
        TrueTypeTableReader hei = TrueTypeTableReader.fromFile(HEI_IVS_TTF);
        int glyph = hei.glyphOf(astralText.codePointAt(0));
        assertThat(glyph).as("the font maps the astral code point").isPositive();
        GlyphVector glyphs = glyphVectorOf(HEI_IVS_TTF, astralText);
        // AWT lays out one glyph per char of the surrogate pair: the mapped glyph and the
        // non-glyph marker 0xFFFF, which the show path skips
        assertThat(glyphs.getNumGlyphs()).as("one glyph per char of the surrogate pair").isEqualTo(2);
        assertThat(glyphs.getGlyphCode(0)).as("AWT maps the astral character to the font's glyph")
                .isEqualTo(glyph);
        assertThat(glyphs.getGlyphCode(1)).isEqualTo(0xFFFF);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        document.setGlyphSubstitutionEnabled(false);
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        PdfContentByte cb = writer.getDirectContent();
        BaseFont font = BaseFont.createFont(HEI_IVS_TTF, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        font.setSubset(false);
        cb.beginText();
        cb.setFontAndSize(font, 14);
        cb.setTextMatrix(50, 750);
        cb.showText(plain);
        cb.setTextMatrix(50, 700);
        cb.showText(glyphs);
        cb.endText();
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            EmbeddedType0Font type0 = EmbeddedType0Font.ofSinglePageFont(reader);
            List<byte[]> shown = EmbeddedType0Font.shownStrings(pageContent(reader));
            assertThat(shown).hasSize(2);
            assertShownItems(type0, shown.get(0), plainItems(plain, hei), hei);
            assertThat(type0.decode(shown.get(0))).as("the showText(String) part").isEqualTo(plain);
            List<ShownItem> astralItems = List.of(new ShownItem(-1, glyph, astralText,
                    hei.advanceWidthPerMille(glyph)));
            assertShownItems(type0, shown.get(1), astralItems, hei);
            assertThat(type0.decode(shown.get(1))).as("the showText(GlyphVector) part")
                    .isEqualTo(astralText);
        }
    }

    // ------------------------------------------------------------------
    // helpers: PDF construction
    // ------------------------------------------------------------------

    private static byte[] createFormPdf(String... fieldNames) throws DocumentException, IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        for (String fieldName : fieldNames) {
            TextField textField = new TextField(writer, new Rectangle(50, 700, 500, 740), fieldName);
            writer.addAnnotation(textField.getTextField(), 1);
        }
        document.close();
        return out.toByteArray();
    }

    private static byte[] fillForm(byte[] formPdf, String fontPath, Map<String, String> values,
            boolean glyphSubstitution, boolean subset) throws DocumentException, IOException {
        PdfReader reader = new PdfReader(formPdf);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = new PdfStamper(reader, out);
        stamper.getWriter().getPdfDocument().setGlyphSubstitutionEnabled(glyphSubstitution);
        BaseFont font = BaseFont.createFont(fontPath, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        AcroFields fields = stamper.getAcroFields();
        for (String fieldName : values.keySet()) {
            fields.setFieldProperty(fieldName, "textfont", font, null);
        }
        font.setSubset(subset);
        for (Map.Entry<String, String> entry : values.entrySet()) {
            assertThat(fields.setField(entry.getKey(), entry.getValue()))
                    .as("field %s was filled", entry.getKey()).isTrue();
        }
        stamper.close();
        reader.close();
        return out.toByteArray();
    }

    private static GlyphVector glyphVectorOf(String text) throws IOException, java.awt.FontFormatException {
        return glyphVectorOf(LIBERATION_TTF, text);
    }

    private static GlyphVector glyphVectorOf(String fontPath, String text)
            throws IOException, java.awt.FontFormatException {
        java.awt.Font awtFont = java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, new java.io.File(fontPath))
                .deriveFont(14f);
        return awtFont.createGlyphVector(new FontRenderContext(new AffineTransform(), false, false), text);
    }

    /**
     * Copies Hei_MSCS.ttf and relabels its (3,1) cmap record to (0,6), an encoding id the
     * library ignores, so that the font's BMP mappings are reachable only through the
     * (3,10) format 12 record. No new binary file is committed; the font is derived into
     * the test's temporary directory.
     */
    private static Path fontWithOnlyFormat12Cmap(Path directory) throws IOException {
        byte[] font = Files.readAllBytes(Path.of(HEI_IVS_TTF));
        int cmapOffset = tableOffset(font, "cmap");
        int numSubtables = u16(font, cmapOffset + 2);
        for (int i = 0; i < numSubtables; i++) {
            int entry = cmapOffset + 4 + i * 8;
            if (u16(font, entry) == 3 && u16(font, entry + 2) == 1) {
                font[entry + 2] = 0;
                font[entry + 3] = 6;
            }
        }
        Path derived = directory.resolve("format12-only-cmap.ttf");
        Files.write(derived, font);
        return derived;
    }

    private static int tableOffset(byte[] font, String table) {
        int numTables = u16(font, 4);
        for (int i = 0; i < numTables; i++) {
            int entry = 12 + i * 16;
            if (table.equals(new String(font, entry, 4, StandardCharsets.ISO_8859_1))) {
                return u32(font, entry + 8);
            }
        }
        throw new IllegalArgumentException("font has no " + table + " table");
    }

    private static int u16(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private static int u32(byte[] data, int offset) {
        return (u16(data, offset) << 16) | u16(data, offset + 2);
    }

    // ------------------------------------------------------------------
    // helpers: assertions on the generated PDF
    // ------------------------------------------------------------------

    /**
     * Asserts the field text for a non-symbolic, non-CFF font in the Unicode CID convention:
     * the CIDs of BMP characters are their code points, and every shown character renders
     * through the mapped glyph, extracts back to the original text and has the per CID
     * width.
     */
    private static EmbeddedType0Font assertUnicodeCidFieldText(byte[] pdf, String fieldName, String value,
            TrueTypeTableReader original) throws IOException {
        EmbeddedType0Font font = assertFieldText(pdf, fieldName, value, plainItems(value, original), original);
        assertThat(font.descendantSubtype()).isEqualTo("/CIDFontType2");
        assertThat(font.hasCidToGidMapEntry()).as("CIDToGIDMap of a non-symbolic TrueType font is a stream").isTrue();
        assertThat(font.isIdentityCidToGidMap()).as("CIDToGIDMap of a non-symbolic TrueType font is a stream").isFalse();
        return font;
    }

    /**
     * Asserts the field text for a font in the legacy glyph code CID convention: the CIDs
     * are the glyph indices of the font.
     */
    private static EmbeddedType0Font assertLegacyCidFieldText(byte[] pdf, String fieldName, String value,
            TrueTypeTableReader original, boolean symbolic) throws IOException {
        return assertFieldText(pdf, fieldName, value, legacyItems(value, original, symbolic), original);
    }

    private static EmbeddedType0Font assertFieldText(byte[] pdf, String fieldName, String value,
            List<ShownItem> expected, TrueTypeTableReader original) throws IOException {
        try (PdfReader reader = new PdfReader(pdf)) {
            AcroFields fields = reader.getAcroFields();
            assertThat(fields.getField(fieldName)).as("field value of %s", fieldName).isEqualTo(value);
            EmbeddedType0Font font = EmbeddedType0Font.ofFieldAppearance(fields, fieldName);
            assertThat(font.encodingName()).as("encoding of %s", fieldName).isEqualTo("/Identity-H");
            List<byte[]> shown = font.shownStrings();
            assertThat(shown).as("show operators in the appearance of %s", fieldName).hasSize(1);
            assertShownItems(font, shown.get(0), expected, original);
            assertThat(font.decode(shown.get(0))).as("extracted text of %s", fieldName).isEqualTo(value);
            return font;
        }
    }

    /**
     * Asserts, per shown item, that the CID (when its value is fixed by the convention)
     * matches, that the CID selects the glyph the font maps the character to, both through
     * the CIDToGIDMap and in the embedded font program's outline, that ToUnicode maps the
     * CID back to the item's text, and that the CID has the item's advance width.
     */
    private static void assertShownItems(EmbeddedType0Font font, byte[] shown, List<ShownItem> expected,
            TrueTypeTableReader original) throws IOException {
        int[] cids = EmbeddedType0Font.cidsOf(shown);
        assertThat(cids).as("number of shown CIDs").hasSameSizeAs(expected);
        TrueTypeTableReader embedded = null;
        if ("/CIDFontType2".equals(font.descendantSubtype())) {
            embedded = new TrueTypeTableReader(font.fontProgram());
        }
        for (int i = 0; i < expected.size(); i++) {
            ShownItem item = expected.get(i);
            if (item.expectedCid() >= 0) {
                assertThat(cids[i]).as("CID of '%s'", item.unicode()).isEqualTo(item.expectedCid());
            }
            int glyph = font.glyphIndexForCid(cids[i]);
            assertThat(glyph).as("glyph index selected by CID %d of '%s'", cids[i], item.unicode())
                    .isEqualTo(item.glyph());
            assertThat(font.unicodeForCid(cids[i])).as("ToUnicode mapping of CID %d", cids[i])
                    .isEqualTo(item.unicode());
            assertThat((double) font.widthForCid(cids[i])).as("width of CID %d of '%s'", cids[i], item.unicode())
                    .isCloseTo(item.width(), within(0.999));
            if (embedded != null) {
                assertThat(embedded.glyphOutline(glyph))
                        .as("embedded glyph outline of CID %d of '%s'", cids[i], item.unicode())
                        .isEqualTo(original.glyphOutline(item.glyph()));
            }
        }
    }

    /**
     * The shown items of a text in the Unicode CID convention: BMP characters use their
     * code points as CIDs, an ideographic variation sequence uses the variant glyph of the
     * font's format 14 cmap, and an astral character's CID numbering is implementation
     * defined.
     */
    private static List<ShownItem> plainItems(String value, TrueTypeTableReader font) {
        List<ShownItem> items = new ArrayList<>();
        int index = 0;
        while (index < value.length()) {
            int codePoint = value.codePointAt(index);
            int charCount = Character.charCount(codePoint);
            int following = index + charCount < value.length() ? value.codePointAt(index + charCount) : -1;
            if (following >= 0 && isVariationSelector(following) && font.ivsGlyphOf(codePoint, following) > 0) {
                int variantGlyph = font.ivsGlyphOf(codePoint, following);
                items.add(new ShownItem(-1, variantGlyph,
                        new String(new int[]{codePoint, following}, 0, 2),
                        font.advanceWidthPerMille(variantGlyph)));
                index += charCount + Character.charCount(following);
                continue;
            }
            int glyph = font.glyphOf(codePoint);
            assertThat(glyph).as("the font maps U+%04X", codePoint).isGreaterThanOrEqualTo(0);
            int cid = codePoint <= 0xFFFF ? codePoint : -1;
            items.add(new ShownItem(cid, glyph, new String(new int[]{codePoint}, 0, 1),
                    font.advanceWidthPerMille(glyph)));
            index += charCount;
        }
        return items;
    }

    /**
     * The shown items of a text in the legacy glyph code CID convention: every character,
     * including astral characters, uses the glyph index the font maps it to as its CID.
     */
    private static List<ShownItem> legacyItems(String value, TrueTypeTableReader font, boolean symbolic) {
        List<ShownItem> items = new ArrayList<>();
        int index = 0;
        while (index < value.length()) {
            int codePoint = value.codePointAt(index);
            int charCount = Character.charCount(codePoint);
            if (symbolic) {
                assertThat(codePoint).as("a symbolic font only shows low byte codes").isLessThanOrEqualTo(0xFF);
            }
            int glyph = symbolic ? font.symbolicGlyphOf(codePoint) : font.glyphOf(codePoint);
            assertThat(glyph).as("the font maps U+%04X", codePoint).isGreaterThanOrEqualTo(0);
            items.add(new ShownItem(glyph, glyph, new String(new int[]{codePoint}, 0, charCount),
                    font.advanceWidthPerMille(glyph)));
            index += charCount;
        }
        return items;
    }

    /**
     * The shown items of a GlyphVector: every glyph must render through the glyph code the
     * vector laid out, with the laid out character as its Unicode text.
     */
    private static List<ShownItem> glyphVectorItems(GlyphVector glyphs, String text, TrueTypeTableReader font) {
        List<ShownItem> items = new ArrayList<>();
        for (int i = 0; i < glyphs.getNumGlyphs(); i++) {
            int glyph = glyphs.getGlyphCode(i);
            items.add(new ShownItem(-1, glyph, new String(new int[]{text.codePointAt(i)}, 0, 1),
                    font.advanceWidthPerMille(glyph)));
        }
        return items;
    }

    private static boolean isVariationSelector(int codePoint) {
        return (codePoint >= 0xFE00 && codePoint <= 0xFE0F) || (codePoint >= 0xE0100 && codePoint <= 0xE01EF);
    }

    private static byte[] pageContent(PdfReader reader) throws IOException {
        PdfObject contents = PdfReader.getPdfObject(reader.getPageN(1).get(PdfName.CONTENTS));
        if (contents instanceof PRStream) {
            return PdfReader.getStreamBytes((PRStream) contents);
        }
        PdfArray streams = (PdfArray) contents;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < streams.size(); i++) {
            PRStream stream = (PRStream) PdfReader.getPdfObject(streams.getPdfObject(i));
            out.write(PdfReader.getStreamBytes(stream));
        }
        return out.toByteArray();
    }

    private static byte[] concat(List<byte[]> parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }
}
