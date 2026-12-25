package org.openpdf.pdf;

import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the page number of <code>target-counter(attr(href), page)</code>, also in a document with page
 * sequences that restart the page number (<code>-fs-page-sequence: start</code>).
 */
class TargetCounterTest {

    private static final Pattern FOOTER = Pattern.compile("footer-(\\d+)-");

    private static final String STYLE = """
            @page { size: A6; margin: 15mm; @bottom-center { content: "footer-" counter(page) "-"; } }
            .sequence { -fs-page-sequence: start; page-break-before: always; }
            .page { page-break-before: always; }
            a::after { content: "[" target-counter(attr(href), page) "]"; }
            """;

    @Test
    void targetInTheOnlyPageSequence() throws IOException {
        List<String> pages = pagesOf("""
                <p><a href="#alpha">toAlpha</a></p>
                <p><a href="#beta">toBeta</a></p>
                <div class="sequence">
                  <div id="alpha">alpha-target</div>
                  <div class="page" id="beta">beta-target</div>
                </div>
                """);

        assertThat(pages).hasSize(3);
        assertThat(pages.getFirst()).contains("toAlpha[1]", "toBeta[2]");
    }

    @Test
    void targetInTheLastOfSeveralPageSequences() throws IOException {
        List<String> pages = pagesOf("""
                <p><a href="#a1">toA1</a></p>
                <p><a href="#b1">toB1</a></p>
                <p><a href="#b3">toB3</a></p>
                <div class="sequence">
                  <div id="a1">a1-target</div>
                  <div class="page">a2</div>
                </div>
                <div class="sequence">
                  <div id="b1">b1-target</div>
                  <div class="page">b2</div>
                  <div class="page" id="b3">b3-target</div>
                </div>
                """);

        assertThat(pages).hasSize(6);
        assertThat(pages.getFirst()).contains("toA1[1]", "toB1[1]", "toB3[3]");
    }

    @Test
    void targetBeforeTheFirstPageSequence() throws IOException {
        List<String> pages = pagesOf("""
                <p><a href="#front">toFront</a></p>
                <div class="page" id="front">front-target</div>
                <div class="sequence">
                  <div>a1</div>
                  <div class="page">a2</div>
                </div>
                <div class="sequence">
                  <div>b1</div>
                </div>
                """);

        assertThat(pages).hasSize(5);
        assertThat(pages.getFirst()).contains("toFront[2]");
    }

    @Test
    void targetWithoutPageSequence() throws IOException {
        List<String> pages = pagesOf("""
                <p><a href="#second">toSecond</a></p>
                <p><a href="#third">toThird</a></p>
                <div class="page" id="second">second-target</div>
                <div class="page" id="third">third-target</div>
                """);

        assertThat(pages).hasSize(3);
        assertThat(pages.getFirst()).contains("toSecond[2]", "toThird[3]");
    }

    @Test
    void targetCounterIsThePageNumberThatThePageOfTheTargetShows() throws IOException {
        List<String> targets = List.of("front", "a1", "a2", "b1", "b2", "b3");
        StringBuilder links = new StringBuilder();
        for (String target : targets) {
            links.append("<p><a href=\"#").append(target).append("\">to-").append(target).append("</a></p>");
        }
        List<String> pages = pagesOf(links + """
                <div class="page" id="front">target-front</div>
                <div class="sequence">
                  <div id="a1">target-a1</div>
                  <div class="page" id="a2">target-a2</div>
                </div>
                <div class="sequence">
                  <div id="b1">target-b1</div>
                  <div class="page" id="b2">target-b2</div>
                  <div class="page" id="b3">target-b3</div>
                </div>
                """);

        assertThat(pages).hasSize(7);
        assertThat(pages.stream().map(TargetCounterTest::footerOf)).containsExactly("1", "2", "1", "2", "1", "2", "3");
        for (String target : targets) {
            String pageOfTarget = pages.stream()
                    .filter(page -> page.contains("target-" + target))
                    .findFirst().orElseThrow();
            assertThat(pages.getFirst())
                    .as("the reference to %s", target)
                    .contains("to-" + target + "[" + footerOf(pageOfTarget) + "]");
        }
    }

    @Test
    void targetAboveTheDocument() throws IOException {
        List<String> pages = pagesOf("""
                <p><a href="#above">toAbove</a></p>
                <div id="above" style="position: absolute; top: -200pt">above</div>
                <div class="sequence">sequence</div>
                """);

        assertThat(pages).hasSize(2);
        assertThat(pages.getFirst()).contains("toAbove[1]");
    }

    private static String footerOf(String page) {
        Matcher matcher = FOOTER.matcher(page);
        assertThat(matcher.find()).as("a footer in %s", page).isTrue();
        return matcher.group(1);
    }

    /**
     * Returns the text of every page, without white space: the text of a reference is drawn in several parts.
     */
    private static List<String> pagesOf(String body) throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString(
                "<html><head><style>" + STYLE + "</style></head><body>" + body + "</body></html>");
        renderer.layout();
        renderer.createPDF(pdf);

        List<String> pages = new ArrayList<>();
        try (PdfReader reader = new PdfReader(pdf.toByteArray())) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                pages.add(extractor.getTextFromPage(page).replaceAll("\\s", ""));
            }
        }
        return pages;
    }
}
