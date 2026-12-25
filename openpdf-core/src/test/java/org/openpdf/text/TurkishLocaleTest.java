package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.html.HtmlWriter;
import org.openpdf.text.html.simpleparser.HTMLWorker;
import org.openpdf.text.html.simpleparser.StyleSheet;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPKCS7;

/**
 * In the Turkish locale the lower case of {@code I} is a dotless {@code \u0131} and the upper case of {@code i} is
 * {@code \u0130}. Names in a file format must not depend on that.
 */
class TurkishLocaleTest {

    private Locale defaultLocale;

    @BeforeEach
    void setTurkishLocale() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    @Test
    void readsUpperCaseHtmlTags() throws Exception {
        List<Element> elements = HTMLWorker.parseToList(
                new StringReader("<UL><LI>one</LI><LI>two</LI></UL><P><I>text</I></P>"), new StyleSheet());

        assertThat(elements).hasSize(2);
        assertThat(elements.get(0)).isInstanceOf(org.openpdf.text.List.class);
        assertThat(((org.openpdf.text.List) elements.get(0)).getItems()).hasSize(2);
        Chunk chunk = (Chunk) elements.get(1).getChunks().get(0);
        assertThat(chunk.getFont().isItalic()).isTrue();
    }

    @Test
    void appliesStyleOfUpperCaseTag() {
        StyleSheet styleSheet = new StyleSheet();
        styleSheet.loadTagStyle("LI", "color", "#ff0000");
        Map<String, String> props = new HashMap<>();

        styleSheet.applyStyle("li", props);

        assertThat(props).containsEntry("color", "#ff0000");
    }

    @Test
    void writesItalicFontAsItalicHtml() throws Exception {
        BaseFont italic = BaseFont.createFont(BaseFont.TIMES_ITALIC, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        HtmlWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("text", new Font(italic, 12)));
        document.close();

        assertThat(out.toString(StandardCharsets.UTF_8)).contains("italic");
    }

    @Test
    void readsLowerCaseNameOfCertificateField() {
        PdfPKCS7.X509Name name = new PdfPKCS7.X509Name("initials=AB,cn=Name");

        assertThat(name.getField("INITIALS")).isEqualTo("AB");
    }
}
