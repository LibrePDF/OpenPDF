package org.openpdf.pdf;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.svg.SvgLoader;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class SvgRenderingTest {

    private static final String SHAPES = """
            <svg xmlns="http://www.w3.org/2000/svg" width="200" height="100" viewBox="0 0 200 100">
              <rect x="10" y="10" width="80" height="40" rx="5" fill="#ff0000" stroke="blue" stroke-width="2"/>
              <circle cx="150" cy="50" r="30" style="fill: rgb(0, 128, 0); fill-opacity: 0.5"/>
              <path d="M10 90 Q 50 60 90 90 A 20 20 0 0 1 130 90" fill="none" stroke="black"
                    stroke-dasharray="4 2"/>
              <g transform="translate(5 5)"><polygon points="170,80 190,80 180,95"/></g>
            </svg>""";

    private static byte[] render(String html, String baseUrl) throws Exception {
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString(html, baseUrl);
        renderer.layout();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.createPDF(out);
        return out.toByteArray();
    }

    private static byte[] render(String body) throws Exception {
        return render("<html><body><p>Before</p>" + body + "<p>After</p></body></html>", null);
    }

    /** Returns the content of the form XObjects on the first page, where the SVG images are painted. */
    private static List<String> forms(byte[] pdf) throws Exception {
        List<String> result = new ArrayList<>();
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary resources = reader.getPageN(1).getAsDict(PdfName.RESOURCES);
            PdfDictionary xObjects = resources == null ? null : resources.getAsDict(PdfName.XOBJECT);
            if (xObjects == null) {
                return result;
            }
            for (PdfName name : xObjects.getKeys()) {
                PdfObject object = PdfReader.getPdfObject(xObjects.get(name));
                if (object instanceof PRStream stream && PdfName.FORM.equals(stream.getAsName(PdfName.SUBTYPE))) {
                    result.add(new String(PdfReader.getStreamBytes(stream), UTF_8)
                            + "\nBBox " + stream.getAsArray(PdfName.BBOX));
                }
            }
        }
        return result;
    }

    private static String text(byte[] pdf) throws Exception {
        try (PdfReader reader = new PdfReader(pdf)) {
            return new PdfTextExtractor(reader).getTextFromPage(1);
        }
    }

    @Test
    void inlineSvgIsPaintedAsVectorGraphics() throws Exception {
        byte[] pdf = render(SHAPES);

        List<String> forms = forms(pdf);
        assertThat(forms).hasSize(1);
        String content = forms.getFirst();
        assertThat(content)
                .contains("1 0 0 rg")
                .contains("0 0 1 RG")
                .contains(" c\n")
                .contains("[4 2] 0 d")
                .contains("B\n")
                .contains(" gs\n")
                .doesNotContain("Do");
        // 200 x 100 CSS pixels are 150 x 75 points.
        assertThat(content).contains("BBox [0, 0, 150, 75]");
        assertThat(text(pdf)).contains("Before", "After");
    }

    @Test
    void svgFileInImgIsPainted(@TempDir Path folder) throws Exception {
        Files.writeString(folder.resolve("shapes.svg"), SHAPES);
        String html = "<html><body><img src='shapes.svg' style='width: 400px'/></body></html>";

        byte[] pdf = render(html, folder.toUri().toString());

        assertThat(forms(pdf)).singleElement().asString()
                .contains("1 0 0 rg")
                .contains("BBox [0, 0, 300, 150]");
    }

    @Test
    void svgDataUriIsPainted() throws Exception {
        String base64 = Base64.getEncoder().encodeToString(SHAPES.getBytes(UTF_8));
        String encoded = "data:image/svg+xml;utf8," + SHAPES.replace("#", "%23").replace("\n", " ");

        assertThat(forms(render("<img src='data:image/svg+xml;base64," + base64 + "'/>"))).hasSize(1);
        assertThat(forms(render("<img src=\"" + encoded.replace("\"", "'") + "\"/>"))).hasSize(1);
    }

    @Test
    void svgTextIsRealText() throws Exception {
        byte[] pdf = render("""
                <svg width="300" height="50"><text x="10" y="30" font-size="20" fill="navy">Vector text</text></svg>
                """);

        assertThat(text(pdf)).contains("Vector text");
        assertThat(forms(pdf).getFirst()).contains("0 0 0.50196 rg").contains("Tj");
    }

    @Test
    void useAndSymbolArePainted() throws Exception {
        byte[] pdf = render("""
                <svg width="100" height="100">
                  <defs><circle id="dot" cx="5" cy="5" r="5" fill="orange"/></defs>
                  <symbol id="box" viewBox="0 0 10 10"><rect width="10" height="10" fill="purple"/></symbol>
                  <use href="#dot" x="20"/><use xlink:href="#box" x="50" width="40" height="40"/>
                </svg>""");

        assertThat(forms(pdf).getFirst())
                .contains("1 0.64706 0 rg")
                .contains("0.50196 0 0.50196 rg");
    }

    @Test
    void cssSizeScalesTheImage() throws Exception {
        String svg = "<svg viewBox='0 0 20 10' style='width: 200px'><rect width='20' height='10'/></svg>";

        assertThat(forms(render(svg)).getFirst()).contains("BBox [0, 0, 150, 75]");
    }

    @Test
    void brokenSvgDoesNotStopTheDocument(@TempDir Path folder) throws Exception {
        Files.writeString(folder.resolve("broken.svg"), "<svg><rect");
        String html = "<html><body><p>Before</p><img src='broken.svg'/><img src='missing.svg'/>"
                + "<svg><path d='M 0 0 L x'/><rect width='-5' height='10'/></svg><p>After</p></body></html>";

        byte[] pdf = render(html, folder.toUri().toString());

        assertThat(text(pdf)).contains("Before", "After");
    }

    @Test
    void hostileSvgEndsQuickly() {
        StringBuilder nested = new StringBuilder("<svg width='10' height='10'>");
        nested.append("<g>".repeat(5_000)).append("<rect width='1' height='1'/>").append("</g>".repeat(5_000));
        nested.append("<g id='a'><use href='#a'/><use href='#b'/></g><g id='b'><use href='#a'/><use href='#a'/></g>");
        nested.append("</svg>");

        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> render(nested.toString()));
    }

    @Test
    void entitiesAndExternalReferencesAreNotLoaded() {
        String laughs = """
                <?xml version="1.0"?>
                <!DOCTYPE svg [
                  <!ENTITY a "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa">
                  <!ENTITY b "&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;">
                  <!ENTITY c "&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;">
                  <!ENTITY d "&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;">
                  <!ENTITY e "&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;&d;">
                  <!ENTITY f "&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;&e;">
                ]>
                <svg xmlns="http://www.w3.org/2000/svg"><text>&f;</text></svg>""";
        String external = """
                <?xml version="1.0"?>
                <!DOCTYPE svg [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                <svg xmlns="http://www.w3.org/2000/svg"><text>&x;</text></svg>""";

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> SvgLoader.parse(laughs.getBytes(UTF_8)));
        var root = SvgLoader.parse(external.getBytes(UTF_8));
        assertThat(root == null || root.getTextContent().isBlank()).isTrue();
    }

    @Test
    void svgWithDoctypeIsRead() {
        String svg = """
                <?xml version="1.0" standalone="no"?>
                <!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd">
                <svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="5" height="5"/></svg>""";

        assertThat(SvgLoader.parse(svg.getBytes(UTF_8))).isNotNull();
    }

    @Test
    void svgUris() {
        assertThat(SvgLoader.isSvg("images/logo.SVG?v=2")).isTrue();
        assertThat(SvgLoader.isSvg("data:image/svg+xml;base64,AAAA")).isTrue();
        assertThat(SvgLoader.isSvg("logo.png")).isFalse();
        assertThat(SvgLoader.isSvg("data:image/png;base64,AAAA")).isFalse();
        assertThat(SvgLoader.decodeDataUri("data:image/svg+xml,%3Csvg/%3E")).asString(UTF_8).isEqualTo("<svg/>");
        assertThat(SvgLoader.decodeDataUri("data:image/svg+xml;base64,!!!")).isNull();
    }
}
