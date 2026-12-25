package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class FontFactoryImpTest {

    /**
     * Registering the same family/name combination several times must not add duplicate
     * entries to the font family list, otherwise the list grows unbounded and slows down
     * the lookup loop in {@link FontFactoryImp#getFont}.
     */
    @Test
    void registerFamilyShouldNotStoreDuplicateFullNames() {
        FontFactoryImp fontFactory = new FontFactoryImp();

        fontFactory.registerFamily("my-family", "My-Font-Regular", null);
        fontFactory.registerFamily("my-family", "My-Font-Regular", null);
        fontFactory.registerFamily("my-family", "My-Font-Regular", null);

        // A distinct member of the same family must still be added.
        fontFactory.registerFamily("my-family", "My-Font-Bold", null);

        assertThat(fontFactory.getRegisteredFamilies()).contains("my-family");
        assertThat(fontFactory.getRegisteredFamily("my-family"))
                .containsExactlyInAnyOrder("My-Font-Regular", "My-Font-Bold");
    }

    @ParameterizedTest
    @CsvSource({
            "Jaldi-Bold, 1, 0",
            "Jaldi Bold, 1, 0",
            "test-font, 1, 0",
            "test-font, 3, 2",
            "test-font, 15, 14",
            "test-font, 0, 0",
            "test-font, -1, -1",
            "Jaldi, 1, 0",
            "file, 1, 0"
    })
    void registeredStyledFontShouldNotRepeatStyles(String name, int requestedStyle, int expectedStyle) {
        FontFactoryImp fontFactory = new FontFactoryImp();
        String path = getClass().getResource("/fonts/jaldi/Jaldi-Bold.otf").toExternalForm();
        fontFactory.register(path, "test-font");
        String fontName = "file".equals(name) ? path : name;

        Font font = fontFactory.getFont(fontName, BaseFont.IDENTITY_H, true, 12, requestedStyle, Color.BLUE);

        assertThat(font.getBaseFont().getPostscriptFontName()).isEqualTo("Jaldi-Bold");
        assertThat(font.getStyle()).isEqualTo(expectedStyle);
        assertThat(font.getSize()).isEqualTo(12);
        assertThat(font.getColor()).isEqualTo(Color.BLUE);
        assertThat(font.getBaseFont().getEncoding()).isEqualTo(BaseFont.IDENTITY_H);
        assertThat(font.getBaseFont().isEmbedded()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "Courier-Bold, 1, 0",
            "Helvetica-Oblique, 2, 0",
            "Times-BoldItalic, 15, 12",
            "Courier-Bold, 3, 2",
            "Courier, 15, 12",
            "Helvetica, 0, 0",
            "unknown-font, 3, 3"
    })
    void builtInFontsShouldOnlyApplyMissingStyles(String name, int requestedStyle, int expectedStyle) {
        Font font = new FontFactoryImp().getFont(name, 12, requestedStyle);

        assertThat(font.getStyle()).isEqualTo(expectedStyle);
    }

    @Test
    void registeredFileNameAliasShouldNotRepeatStyles() {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.register(getClass().getResource("/fonts/jaldi/Jaldi-Bold.otf").toExternalForm(), "test-font.otf");

        Font font = fontFactory.getRegisteredFont("test-font.otf", BaseFont.IDENTITY_H, true, 12, Font.BOLD, null);

        assertThat(font.getBaseFont().getPostscriptFontName()).isEqualTo("Jaldi-Bold");
        assertThat(font.getCalculatedStyle()).isEqualTo(Font.NORMAL);
    }

    @Test
    void styledFontShouldNotBeStrokedAgainInPdf() throws Exception {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.register(getClass().getResource("/fonts/jaldi/Jaldi-Bold.otf").toExternalForm(), "test-font");
        Font font = fontFactory.getFont("test-font", BaseFont.IDENTITY_H, true, 12, Font.BOLD);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph("Bold text", font));
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            String content = new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
            assertThat(content.contains("2 Tr")).as("synthetic bold rendering").isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {Font.UNDEFINED, Font.NORMAL, Font.BOLD, Font.ITALIC, Font.BOLDITALIC,
            Font.BOLDITALIC | Font.UNDERLINE | Font.STRIKETHRU})
    void unstyledRegisteredFontShouldKeepSyntheticStyles(int style) {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.register(getClass().getResource("/fonts/liberation/LiberationSerif-Regular.ttf").toExternalForm(),
                "test-font");

        Font font = fontFactory.getFont("test-font", BaseFont.IDENTITY_H, true, 12, style);

        assertThat(font.getBaseFont().getPostscriptFontName()).isEqualTo("LiberationSerif");
        assertThat(font.getStyle()).isEqualTo(style);
    }

    /**
     * A family without a font of the wanted style uses its closest font, and the missing styles are simulated.
     */
    @ParameterizedTest
    @CsvSource({
            "Regular, 0, Regular, 0",
            "Regular, 1, Regular, 1",
            "Regular, 7, Regular, 7",
            "Bold, 0, Bold, 0",
            "Bold, 2, Bold, 2",
            "Bold, 3, Bold, 2",
            "Regular Bold, 3, Bold, 2",
            "Regular Italic, 1, Regular, 1",
            "Regular Italic, 3, Italic, 1",
            "Regular Bold Italic, 3, Bold, 2",
            "Regular Bold Italic, 2, Italic, 0"
    })
    void familyShouldUseItsClosestFont(String members, int requestedStyle, String expected, int expectedStyle) {
        FontFactoryImp fontFactory = new FontFactoryImp();
        for (String member : members.split(" ")) {
            // The names give the styles, so the files only have to be different ones.
            fontFactory.registerFamily("test family", "Test " + member, fontOf(member));
        }

        Font font = fontFactory.getFont("Test Family", BaseFont.IDENTITY_H, true, 12, requestedStyle);

        assertThat(font.getBaseFont()).isNotNull();
        assertThat(font.getBaseFont().getPostscriptFontName()).isEqualTo(postscriptNameOf(expected));
        assertThat(font.getStyle()).isEqualTo(expectedStyle);
    }

    private static String fontOf(String member) {
        String file = switch (member) {
            case "Regular" -> "Sarabun/Sarabun-Regular.ttf";
            case "Bold" -> "Viaoda_Libre/ViaodaLibre-Regular.ttf";
            default -> "liberation/LiberationSerif-Regular.ttf";
        };
        return FontFactoryImpTest.class.getResource("/fonts/" + file).toExternalForm();
    }

    private static String postscriptNameOf(String member) {
        return switch (member) {
            case "Regular" -> "Sarabun-Regular";
            case "Bold" -> "ViaodaLibre-Regular";
            default -> "LiberationSerif";
        };
    }

    @Test
    void boldTextShouldStayInAFamilyWithoutABoldFont() throws Exception {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.register(getClass().getResource("/fonts/NotoSansKhmer/NotoSansKhmer-Regular.ttf")
                .toExternalForm());
        String khmer = "\u1780\u1781\u1782";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph(khmer,
                    fontFactory.getFont("Noto Sans Khmer", BaseFont.IDENTITY_H, true, 12, Font.BOLD)));
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains(khmer);
        }
    }

    /**
     * The regular font often has the name of its family. The closest font still comes first.
     */
    @Test
    void regularFontWithTheNameOfItsFamilyShouldNotHideACloserFont() {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.registerFamily("Test Family", "Test Family", fontOf("Regular"));
        fontFactory.registerFamily("Test Family", "Test Family Bold", fontOf("Bold"));

        Font font = fontFactory.getFont("Test Family", BaseFont.IDENTITY_H, true, 12, Font.BOLDITALIC);

        assertThat(font.getBaseFont().getPostscriptFontName()).isEqualTo("ViaodaLibre-Regular");
        assertThat(font.getStyle()).isEqualTo(Font.ITALIC);
    }

    @ParameterizedTest
    @ValueSource(ints = {Font.UNDEFINED, Font.BOLD, Font.BOLDITALIC})
    void fontThatCannotBeLoadedShouldKeepTheRequestedStyle(int style) {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.registerFamily("test family", "Test Bold", null);

        Font font = fontFactory.getFont("test family", 12, style);

        assertThat(font.getBaseFont()).isNull();
        assertThat(font.getStyle()).isEqualTo(style);
    }

    /**
     * A font that is registered with the name of the family itself is used for a style that the family does not have.
     */
    @Test
    void fontWithTheNameOfTheFamilyShouldComeBeforeItsClosestFont() {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.registerFamily("test family", "Test Italic", fontOf("Italic"));
        fontFactory.register(fontOf("Regular"), "test family");

        Font font = fontFactory.getFont("test family", BaseFont.IDENTITY_H, true, 12, Font.NORMAL);

        assertThat(font.getBaseFont().getPostscriptFontName()).isEqualTo("Sarabun-Regular");
    }

    @Test
    void registeredFamilyShouldBeFoundInAnyCase() {
        FontFactoryImp fontFactory = new FontFactoryImp();
        fontFactory.registerFamily("My Family", "My Family Bold", fontOf("Bold"));

        assertThat(fontFactory.isRegistered("My Family Bold")).isTrue();
        assertThat(fontFactory.getRegisteredFamily("My Family")).containsExactly("My Family Bold");
        for (String name : new String[]{"My Family", "my family", "MY FAMILY", "My Family Bold"}) {
            Font font = fontFactory.getFont(name, BaseFont.IDENTITY_H, true, 12, Font.BOLD);
            assertThat(font.getBaseFont()).as(name).isNotNull();
        }
    }
}
