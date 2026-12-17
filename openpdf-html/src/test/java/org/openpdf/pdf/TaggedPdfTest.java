package org.openpdf.pdf;

import org.junit.jupiter.api.Test;
import org.openpdf.resource.HtmlResource;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the structure tree and the marked content of a tagged PDF that is created from HTML.
 */
class TaggedPdfTest {

    @Test
    void pdfIsNotTaggedByDefault() throws Exception {
        ITextRenderer renderer = new ITextRenderer();
        assertThat(renderer.isTagged()).isFalse();
        assertThat(renderer.getPDFUAConformance()).isEqualTo(PdfWriter.PDFUANONE);

        byte[] pdf = render(html("", "<h1>Title</h1><ul><li>Item</li></ul>"), options -> { });

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getCatalog().get(PdfName.STRUCTTREEROOT)).isNull();
            assertThat(reader.getCatalog().get(PdfName.MARKINFO)).isNull();
            assertThat(content(reader, 1)).doesNotContain("BDC").doesNotContain("BMC");
        }
    }

    @Test
    void pdfUaConformanceMakesPdfTagged() {
        ITextRenderer renderer = new ITextRenderer();
        renderer.setPDFUAConformance(PdfWriter.PDFUA1);

        assertThat(renderer.isTagged()).isTrue();
        assertThat(renderer.getPDFUAConformance()).isEqualTo(PdfWriter.PDFUA1);
        assertThatThrownBy(() -> renderer.setPDFUAConformance(PdfWriter.PDFUA2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void headingsAndParagraphsAreInTheOrderOfTheDocument() throws Exception {
        byte[] pdf = tagged("", """
                <h1>Title</h1>
                <p>Plain text with <b>bold</b> and <i>italic</i> words.</p>
                <div>Text in a div <p>and a paragraph</p> and more text</div>
                <h2>Section</h2>
                <blockquote>A quote</blockquote>""");

        assertThat(structure(pdf)).isEqualTo("Document(H1 P Div(P P P) H2 BlockQuote(P))");
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getCatalog().getAsDict(PdfName.MARKINFO).getAsBoolean(PdfName.MARKED).booleanValue())
                    .isTrue();
        }
    }

    @Test
    void textBesideAnElementGetsSpan() throws Exception {
        byte[] pdf = tagged("", """
                <p>See the <a href="https://example.com/terms" title="Terms of sale">terms</a> for details.</p>""");

        assertThat(structure(pdf)).isEqualTo("Document(P(Span Link Span))");
    }

    @Test
    void linkAnnotationIsInTheStructureAndHasDescription() throws Exception {
        byte[] pdf = tagged("", """
                <p><a href="https://example.com/terms" title="Terms of sale">terms</a></p>
                <p><a href="https://example.com/about">About   us</a></p>""");

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary page = reader.getPageN(1);
            assertThat(page.getAsName(PdfName.TABS)).isEqualTo(PdfName.S);
            PdfArray annotations = page.getAsArray(PdfName.ANNOTS);
            List<String> descriptions = new ArrayList<>();
            for (int i = 0; i < annotations.size(); i++) {
                PdfDictionary annotation = annotations.getAsDict(i);
                assertThat(annotation.getAsNumber(PdfName.STRUCTPARENT)).isNotNull();
                descriptions.add(annotation.getAsString(PdfName.CONTENTS).toUnicodeString());
            }
            assertThat(descriptions).containsExactly("Terms of sale", "About us");

            for (PdfDictionary link : find(reader, PdfName.LINK)) {
                assertThat(kidTypes(link)).contains(PdfName.OBJR);
            }
        }
    }

    @Test
    void listItemsHaveLabelAndBody() throws Exception {
        byte[] pdf = tagged("", """
                <ul><li>One</li><li>Two <ol><li>Nested</li></ol></li></ul>
                <ul style="list-style: none"><li>No marker</li></ul>""");

        assertThat(structure(pdf)).isEqualTo("Document("
                + "L(LI(Lbl LBody) LI(Lbl LBody(P L(LI(Lbl LBody))))) "
                + "L(LI(LBody)))");
        try (PdfReader reader = new PdfReader(pdf)) {
            List<PdfDictionary> lists = find(reader, PdfName.L);
            assertThat(attribute(lists.get(0), "ListNumbering")).isEqualTo(new PdfName("Disc"));
            assertThat(attribute(lists.get(1), "ListNumbering")).isEqualTo(new PdfName("Decimal"));
        }
    }

    @Test
    void tableHasRowsCellsAndHeaderAttributes() throws Exception {
        byte[] pdf = tagged("", """
                <table>
                  <caption>Prices</caption>
                  <tfoot><tr><td colspan="2">Footer</td></tr></tfoot>
                  <thead><tr><th>Item</th><th>Price</th></tr></thead>
                  <tbody>
                    <tr><th>Widget</th><td>10</td></tr>
                    <tr><td rowspan="2">Tall</td><td></td></tr>
                    <tr><td>Text and <a href="https://example.com/">a link</a></td></tr>
                  </tbody>
                </table>""");

        assertThat(structure(pdf)).isEqualTo("Document(Table(Caption "
                + "THead(TR(TH TH)) "
                + "TBody(TR(TH TD) TR(TD TD) TR(TD(P(Span Link)))) "
                + "TFoot(TR(TD))))");
        try (PdfReader reader = new PdfReader(pdf)) {
            List<PdfDictionary> headers = find(reader, PdfName.TH);
            assertThat(attribute(headers.get(0), "Scope")).isEqualTo(new PdfName("Column"));
            assertThat(attribute(headers.get(2), "Scope")).isEqualTo(new PdfName("Row"));
            List<PdfDictionary> cells = find(reader, PdfName.TD);
            assertThat(attribute(cells.get(1), "RowSpan")).hasToString("2");
            assertThat(attribute(cells.getLast(), "ColSpan")).hasToString("2");
        }
    }

    @Test
    void repeatedTableHeaderIsTaggedOnce() throws Exception {
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < 120; i++) {
            rows.append("<tr><td>Row ").append(i).append("</td></tr>");
        }
        byte[] pdf = tagged("table { -fs-table-paginate: paginate; }",
                "<table><thead><tr><th>Header</th></tr></thead><tbody>" + rows + "</tbody></table>");

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isGreaterThan(1);
            List<PdfDictionary> headers = find(reader, PdfName.TH);
            assertThat(headers).hasSize(1);
            // one marked content sequence, on the first page: the header on the next pages is an artifact
            assertThat(headers.getFirst().getDirectObject(PdfName.K).isNumber()).isTrue();
            assertThat(content(reader, 2)).contains("/Pagination");
        }
    }

    @Test
    void imageIsFigureWithAlternativeText() throws Exception {
        byte[] pdf = tagged("", """
                <p><img src="norway.png" alt="Flag of Norway" width="40" height="30"/></p>
                <p><img src="norway.png" alt="" width="40" height="30"/></p>""");

        assertThat(structure(pdf)).isEqualTo("Document(P(Figure))");
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary figure = find(reader, PdfName.FIGURE).getFirst();
            assertThat(figure.getAsString(PdfName.ALT).toUnicodeString()).isEqualTo("Flag of Norway");
            assertThat(((PdfArray) attribute(figure, "BBox")).size()).isEqualTo(4);
        }
    }

    @Test
    void inlineSvgWithTitleIsFigure() throws Exception {
        byte[] pdf = tagged("", """
                <p><svg xmlns="http://www.w3.org/2000/svg" width="40" height="40"><title>Red circle</title>
                <circle cx="20" cy="20" r="15" fill="red"/></svg></p>
                <p><svg xmlns="http://www.w3.org/2000/svg" width="40" height="40">
                <circle cx="20" cy="20" r="15" fill="blue"/></svg></p>""");

        assertThat(structure(pdf)).isEqualTo("Document(P(Figure))");
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary figure = find(reader, PdfName.FIGURE).getFirst();
            assertThat(figure.getAsString(PdfName.ALT).toUnicodeString()).isEqualTo("Red circle");
        }
    }

    @Test
    void backgroundsBordersAndPageMarginsAreArtifacts() throws Exception {
        byte[] pdf = tagged("""
                @page { @bottom-center { content: "Page " counter(page); font-family: Arimo; } }
                p { background-color: #eeeeee; border: 1px solid black; }""", "<p>Text</p>");

        assertThat(structure(pdf)).isEqualTo("Document(P)");
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(content(reader, 1)).contains("/Artifact BMC").contains("/Pagination").contains("/P <<");
        }
    }

    @Test
    void elementThatIsNotDisplayedHasNoStructureElement() throws Exception {
        byte[] pdf = tagged(".hidden { display: none; }", """
                <p>Shown</p>
                <div class="hidden"><p>Hidden</p><ul><li>Hidden item</li></ul></div>
                <p></p>""");

        assertThat(structure(pdf)).isEqualTo("Document(P)");
    }

    @Test
    void generatedContentIsTagged() throws Exception {
        byte[] pdf = tagged("h1::before { content: 'Chapter 1: '; }", "<h1>Title</h1>");

        assertThat(structure(pdf)).isEqualTo("Document(H1)");
        try (PdfReader reader = new PdfReader(pdf)) {
            // the generated text and the text of the heading
            assertThat(((PdfArray) find(reader, PdfName.H1).getFirst().getDirectObject(PdfName.K)).size())
                    .isEqualTo(2);
        }
    }

    @Test
    void languageComesFromTheDocument() throws Exception {
        byte[] pdf = tagged("", "<p>English</p><p lang=\"nb\">Norsk</p>");

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getCatalog().getAsString(PdfName.LANG)).hasToString("en");
            List<PdfDictionary> paragraphs = find(reader, PdfName.P);
            assertThat(paragraphs.get(0).get(PdfName.LANG)).isNull();
            assertThat(paragraphs.get(1).getAsString(PdfName.LANG)).hasToString("nb");
        }
    }

    @Test
    void everyDocumentOfOnePdfHasItsOwnStructure() throws Exception {
        ITextRenderer renderer = newRenderer();
        renderer.setTagged(true);
        renderer.setDocumentFromString(html("", "<h1>First</h1>"));
        renderer.layout();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.createPDF(out, false);
        renderer.setDocumentFromString(html("", "<p>Second</p>"));
        renderer.layout();
        renderer.writeNextDocument();
        renderer.finishPDF();

        assertThat(structure(out.toByteArray())).isEqualTo("Document(H1) Document(P)");
    }

    @Test
    void documentOfTheHtmlParserIsTagged() throws Exception {
        ITextRenderer renderer = newRenderer();
        renderer.setTagged(true);
        renderer.setDocument(HtmlResource.load(html("", """
                <h1>Title</h1>
                <p>Text and <a href="https://example.com/">a link</a></p>
                <ul><li>Item</ul>""")).getDocument(), null);
        renderer.layout();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.createPDF(out);

        assertThat(structure(out.toByteArray())).isEqualTo("Document(H1 P(Span Link) L(LI(Lbl LBody)))");
    }

    // ---- helpers, also used by TaggedPdfConformanceTest

    @Test
    void rowGroupsAreLeftOutOfPdfA1a() throws Exception {
        String table = """
                <table><thead><tr><th>Head</th><th>Head</th></tr></thead>
                <tfoot><tr><td colspan="2">Foot</td></tr></tfoot>
                <tbody><tr><td>Body</td><td>Body</td></tr></tbody></table>""";

        byte[] pdfA2a = render(html("", table), renderer -> renderer.setPDFXConformance(PdfWriter.PDFA2A));
        // PDF 1.4, which PDF/A-1 is based on, has no structure types for the row groups of a table
        byte[] pdfA1a = render(html("", table), renderer -> renderer.setPDFXConformance(PdfWriter.PDFA1A));

        assertThat(structure(pdfA2a))
                .isEqualTo("Document(Table(THead(TR(TH TH)) TBody(TR(TD TD)) TFoot(TR(TD))))");
        assertThat(structure(pdfA1a)).isEqualTo("Document(Table(TR(TH TH) TR(TD TD) TR(TD)))");
    }

    static String html(String style, String body) {
        return """
                <html lang="en"><head><title>Tagged PDF</title><style>
                body { font-family: Arimo; font-size: 11pt; }
                %s
                </style></head><body>%s</body></html>""".formatted(style, body);
    }

    static byte[] tagged(String style, String body) throws Exception {
        return render(html(style, body), renderer -> renderer.setTagged(true));
    }

    static byte[] render(String html, Consumer<ITextRenderer> options) throws Exception {
        ITextRenderer renderer = newRenderer();
        options.accept(renderer);
        URL image = TaggedPdfTest.class.getClassLoader().getResource("norway.png");
        renderer.setDocumentFromString(html, image.toString().replace("norway.png", ""));
        renderer.layout();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.createPDF(out);
        return out.toByteArray();
    }

    static ITextRenderer newRenderer() throws Exception {
        ITextRenderer renderer = new ITextRenderer();
        for (String font : List.of("Arimo-Regular.ttf", "Arimo-Bold.ttf", "Arimo-Italic.ttf")) {
            URL url = TaggedPdfTest.class.getResource("fonts/arimo/" + font);
            renderer.getFontResolver().addFont(Path.of(url.toURI()).toString(), BaseFont.IDENTITY_H, true);
        }
        return renderer;
    }

    /** Returns the structure tree as text, for example <code>Document(H1 P(Span Link))</code>. */
    static String structure(byte[] pdf) throws IOException {
        try (PdfReader reader = new PdfReader(pdf)) {
            return describe(structureKids(reader.getCatalog().getAsDict(PdfName.STRUCTTREEROOT)));
        }
    }

    private static String describe(List<PdfDictionary> elements) {
        return elements.stream()
                .map(element -> {
                    List<PdfDictionary> kids = structureKids(element);
                    String role = PdfName.decodeName(element.getAsName(PdfName.S).toString());
                    return kids.isEmpty() ? role : role + "(" + describe(kids) + ")";
                })
                .collect(Collectors.joining(" "));
    }

    private static List<PdfDictionary> find(PdfReader reader, PdfName role) {
        List<PdfDictionary> found = new ArrayList<>();
        collect(structureKids(reader.getCatalog().getAsDict(PdfName.STRUCTTREEROOT)), role, found);
        return found;
    }

    private static void collect(List<PdfDictionary> elements, PdfName role, List<PdfDictionary> found) {
        for (PdfDictionary element : elements) {
            if (role.equals(element.getAsName(PdfName.S))) {
                found.add(element);
            }
            collect(structureKids(element), role, found);
        }
    }

    /** Returns the kids of a structure element that are structure elements. */
    private static List<PdfDictionary> structureKids(PdfDictionary element) {
        List<PdfDictionary> kids = new ArrayList<>();
        for (PdfObject kid : kids(element)) {
            if (kid instanceof PdfDictionary dictionary && dictionary.get(PdfName.S) != null) {
                kids.add(dictionary);
            }
        }
        return kids;
    }

    /** Returns the types of the kids of a structure element that are dictionaries, such as OBJR and MCR. */
    private static List<PdfName> kidTypes(PdfDictionary element) {
        List<PdfName> types = new ArrayList<>();
        for (PdfObject kid : kids(element)) {
            if (kid instanceof PdfDictionary dictionary) {
                types.add(dictionary.getAsName(PdfName.TYPE));
            }
        }
        return types;
    }

    private static List<PdfObject> kids(PdfDictionary element) {
        PdfObject kids = element.getDirectObject(PdfName.K);
        List<PdfObject> result = new ArrayList<>();
        if (kids instanceof PdfArray array) {
            for (int i = 0; i < array.size(); i++) {
                result.add(array.getDirectObject(i));
            }
        } else if (kids != null) {
            result.add(kids);
        }
        return result;
    }

    private static PdfObject attribute(PdfDictionary element, String name) {
        return element.getAsDict(PdfName.A).getDirectObject(new PdfName(name));
    }

    private static String content(PdfReader reader, int page) throws IOException {
        return new String(reader.getPageContent(page), StandardCharsets.ISO_8859_1);
    }
}
