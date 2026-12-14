package org.openpdf.css.style;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openpdf.css.constants.CSSName;
import org.openpdf.css.constants.IdentValue;
import org.openpdf.css.parser.FSRGBColor;
import org.openpdf.css.style.CalculatedStyle.Edge;
import org.openpdf.layout.LayoutContext;
import org.openpdf.pdf.ITextFontContext;
import org.openpdf.pdf.ITextRenderer;
import org.openpdf.render.PageBox;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Custom properties and <code>var()</code> in the styles of the elements, the pseudo-elements and the pages of a
 * document.
 */
class CustomPropertyStyleTest {
    private static final FSRGBColor RED = new FSRGBColor(204, 0, 0);
    private static final FSRGBColor GREEN = new FSRGBColor(0, 204, 0);
    private static final FSRGBColor BLUE = new FSRGBColor(0, 0, 204);
    private static final String ROOT = ":root { --red: #cc0000; --green: #00cc00; --blue: #0000cc; --gap: 12px } ";

    private ITextRenderer renderer;

    @Test
    void aDeclarationRefersToACustomPropertyOfTheRootElement() {
        layout(ROOT + "p { color: var(--red); margin-left: var(--gap); background-color: var( --green ) }",
                "<p id='p'>text</p>");

        assertThat(style("p").getColor()).isEqualTo(RED);
        assertThat(style("p").getBackgroundColor()).isEqualTo(GREEN);
        assertThat(px("p", CSSName.MARGIN_LEFT)).isEqualTo(12);
        assertThat(style("p").getCustomProperties()).containsOnly(entry("--red", "#cc0000"),
                entry("--green", "#00cc00"), entry("--blue", "#0000cc"), entry("--gap", "12px"));
    }

    @Test
    void aCustomPropertyIsInheritedAndCanBeChangedForAPartOfTheDocument() {
        layout(":root { --accent: #cc0000 } .other { --accent: #0000cc } p { color: var(--accent) }",
                "<p id='a'>a</p><div class='other'><p id='b'>b</p><div><p id='c'>c</p></div></div>"
                        + "<div><p id='d'>d</p></div>");

        assertThat(style("a").getColor()).isEqualTo(RED);
        assertThat(style("b").getColor()).isEqualTo(BLUE);
        assertThat(style("c").getColor()).isEqualTo(BLUE);
        assertThat(style("d").getColor()).isEqualTo(RED);
        assertThat(style("b").getCustomProperties()).containsOnly(entry("--accent", "#0000cc"));
    }

    @Test
    void theRootPseudoClassIsForTheRootElementOnly() {
        layout(":root { --accent: #cc0000; text-indent: 7px } body:root, p:root, :root :root { --accent: #0000cc } "
                + "html:root { text-indent: 9px } html { text-indent: 5px } p { color: var(--accent) }",
                "<p id='p'>text</p>");

        assertThat(style("p").getColor()).isEqualTo(RED);
        assertThat(pagePx(rootStyle().getFloatPropertyProportionalTo(CSSName.TEXT_INDENT, 0, context())))
                .isEqualTo(9);
    }

    @Test
    void theNameOfACustomPropertyIsCaseSensitive() {
        layout(":root { --accent: #cc0000; --Accent: #0000cc } #a { color: var(--accent) } "
                + "#b { color: var(--Accent) } #c { COLOR: VAR(--accent) } #d { color: var(--ACCENT, #00cc00) }",
                "<p id='a'>a</p><p id='b'>b</p><p id='c'>c</p><p id='d'>d</p>");

        assertThat(style("a").getColor()).isEqualTo(RED);
        assertThat(style("b").getColor()).isEqualTo(BLUE);
        assertThat(style("c").getColor()).isEqualTo(RED);
        assertThat(style("d").getColor()).isEqualTo(GREEN);
    }

    @Test
    void theFallbackValueIsUsedWhenTheCustomPropertyHasNoValue() {
        layout(ROOT + "#a { color: var(--missing, #0000cc) } #b { color: var(--missing, var(--green)) } "
                + "#c { color: var(--red, #0000cc) } #d { margin: var(--missing, 1px 2px) }",
                "<p id='a'>a</p><p id='b'>b</p><p id='c'>c</p><p id='d'>d</p>");

        assertThat(style("a").getColor()).isEqualTo(BLUE);
        assertThat(style("b").getColor()).isEqualTo(GREEN);
        assertThat(style("c").getColor()).isEqualTo(RED);
        assertThat(px("d", CSSName.MARGIN_TOP)).isEqualTo(1);
        assertThat(px("d", CSSName.MARGIN_LEFT)).isEqualTo(2);
    }

    @Test
    void aCustomPropertyThatRefersToAnotherHasItsValueWhereItIsDeclared() {
        layout(":root { --base: #cc0000; --accent: var(--base) } div { --base: #0000cc } "
                + "#a { color: var(--accent) } #b { --accent: var(--base); color: var(--accent) }",
                "<div><p id='a'>a</p><p id='b'>b</p></div>");

        assertThat(style("a").getColor()).isEqualTo(RED);
        assertThat(style("b").getColor()).isEqualTo(BLUE);
    }

    @Test
    void aStyleAttributeDeclaresAndUsesCustomProperties() {
        layout(ROOT + "span { color: var(--accent, #00cc00) }",
                "<p id='a' style='color: var(--red)'>a</p>"
                        + "<p id='b' style='--accent: #0000cc; color: var(--accent)'><span id='c'>c</span></p>"
                        + "<p><span id='d'>d</span></p>");

        assertThat(style("a").getColor()).isEqualTo(RED);
        assertThat(style("b").getColor()).isEqualTo(BLUE);
        assertThat(style("c").getColor()).isEqualTo(BLUE);
        assertThat(style("d").getColor()).isEqualTo(GREEN);
    }

    @Test
    void aShorthandPropertyIsExpandedWithTheValuesOfTheCustomProperties() {
        layout(ROOT + ":root { --width: 3px; --style: dashed } "
                + "#a { border: var(--width) var(--style) var(--red); margin: var(--gap) 0 } "
                + "#b { margin: var(--gap); margin-left: 3px } "
                + "#c { margin-left: 3px; margin: var(--gap) } "
                + "#d { font: italic var(--size, 20px)/2 var(--family, serif) }",
                "<p id='a'>a</p><p id='b'>b</p><p id='c'>c</p><p id='d'>d</p>");

        assertThat(style("a").getIdent(CSSName.BORDER_TOP_STYLE)).isEqualTo(IdentValue.DASHED);
        assertThat(style("a").getIdent(CSSName.BORDER_LEFT_STYLE)).isEqualTo(IdentValue.DASHED);
        assertThat(style("a").asColor(CSSName.BORDER_BOTTOM_COLOR)).isEqualTo(RED);
        assertThat(px("a", CSSName.BORDER_RIGHT_WIDTH)).isEqualTo(3);
        assertThat(px("a", CSSName.MARGIN_TOP)).isEqualTo(12);
        assertThat(px("a", CSSName.MARGIN_LEFT)).isZero();
        assertThat(px("b", CSSName.MARGIN_TOP)).isEqualTo(12);
        assertThat(px("b", CSSName.MARGIN_LEFT)).isEqualTo(3);
        assertThat(px("c", CSSName.MARGIN_LEFT)).isEqualTo(12);
        assertThat(style("d").getIdent(CSSName.FONT_STYLE)).isEqualTo(IdentValue.ITALIC);
        assertThat(px("d", CSSName.FONT_SIZE)).isEqualTo(20);
    }

    @Test
    void theValueOfACustomPropertyIsReadWhereItIsUsed() {
        layout(":root { --pad: 2em; --red-part: 204; --family: 'Courier New', monospace } "
                + "body { font-size: 10px } p { font-size: 20px; padding-left: var(--pad); "
                + "color: rgb(var(--red-part), 0, 0); font-family: var(--family) }",
                "<p id='p'>text</p>");

        assertThat(px("p", CSSName.PADDING_LEFT)).isEqualTo(40);
        assertThat(style("p").getColor()).isEqualTo(RED);
        assertThat(style("p").asStringArray(CSSName.FONT_FAMILY)).containsExactly("Courier New", "monospace");
    }

    @Test
    void aDeclarationWithoutAValueForItsCustomPropertyIsLikeUnset() {
        layout(ROOT + "body { color: #0000cc } "
                + "p { color: #cc0000; background-color: #cc0000; width: 100px; margin: 5px; border: 2px solid } "
                + "#a { color: var(--missing); background-color: var(--missing); width: var(--red); "
                + "margin: var(--missing); border: var(--gap) var(--red) }",
                "<p id='a'>a</p><p id='b'>b</p>");

        // an inherited property has the value of the parent, another property its initial value. The declaration
        // of p for the property does not apply: the declaration with var() has won the cascade.
        assertThat(style("a").getColor()).isEqualTo(BLUE);
        assertThat(style("a").isIdent(CSSName.BACKGROUND_COLOR, IdentValue.TRANSPARENT)).isTrue();
        assertThat(style("a").isAutoWidth()).isTrue();
        assertThat(px("a", CSSName.MARGIN_TOP)).isZero();
        assertThat(px("a", CSSName.MARGIN_LEFT)).isZero();
        assertThat(style("a").getIdent(CSSName.BORDER_TOP_STYLE)).isEqualTo(IdentValue.NONE);
        assertThat(style("b").getColor()).isEqualTo(RED);
        assertThat(style("b").isAutoWidth()).isFalse();
        assertThat(px("b", CSSName.MARGIN_TOP)).isEqualTo(5);
    }

    @Test
    void aDeclarationWithVarHasItsPlaceInTheCascade() {
        layout(ROOT + "#a { color: #00cc00 } p { color: var(--red) } "
                + ".b { color: #00cc00 } #b { color: var(--red) } "
                + ".c { color: var(--red) !important } #c { color: #00cc00 } "
                + ".d { color: var(--red) } #d { color: var(--blue) } .d { color: #00cc00 !important } "
                + ".e { color: var(--red) } .e { color: var(--blue) }",
                "<p id='a'>a</p><p id='b' class='b'>b</p><p id='c' class='c'>c</p><p id='d' class='d'>d</p>"
                        + "<p id='e' class='e'>e</p>");

        assertThat(style("a").getColor()).isEqualTo(GREEN);
        assertThat(style("b").getColor()).isEqualTo(RED);
        assertThat(style("c").getColor()).isEqualTo(RED);
        assertThat(style("d").getColor()).isEqualTo(GREEN);
        assertThat(style("e").getColor()).isEqualTo(BLUE);
    }

    @Test
    void theDeclarationsOfACustomPropertyHaveTheirPlaceInTheCascade() {
        layout("html { --a: #cc0000 !important; --b: #cc0000; --c: #cc0000 } "
                + ":root { --a: #0000cc; --b: #0000cc } html { --c: #0000cc } "
                + "#a { color: var(--a) } #b { color: var(--b) } #c { color: var(--c) }",
                "<p id='a'>a</p><p id='b'>b</p><p id='c'>c</p>");

        assertThat(style("a").getColor()).isEqualTo(RED);
        assertThat(style("b").getColor()).isEqualTo(BLUE);
        assertThat(style("c").getColor()).isEqualTo(BLUE);
    }

    @Test
    void customPropertiesThatReferToEachOtherHaveNoValue() {
        layout("body { color: #0000cc } :root { --a: var(--b); --b: var(--a); --c: var(--c) } "
                + "#a { color: var(--a, #00cc00) } #b { color: var(--c) }",
                "<p id='a'>a</p><p id='b'>b</p>");

        assertThat(style("a").getColor()).isEqualTo(GREEN);
        assertThat(style("b").getColor()).isEqualTo(BLUE);
        assertThat(style("a").getCustomProperties()).isEmpty();
    }

    @Test
    void theKeywordInitialTakesTheValueOfACustomPropertyAway() {
        layout(ROOT + ".initial { --red: initial } .inherit { --red: inherit } p { color: var(--red, #00cc00) }",
                "<div class='initial'><p id='a'>a</p></div><div class='inherit'><p id='b'>b</p></div>");

        assertThat(style("a").getColor()).isEqualTo(GREEN);
        assertThat(style("b").getColor()).isEqualTo(RED);
    }

    @Test
    void theContentAndTheCountersOfAPseudoElementReferToCustomProperties() throws IOException {
        layout(ROOT + ":root { --label: 'Note '; --counter: item } body { counter-reset: var(--counter) } "
                + "p::before { counter-increment: var(--counter); content: var(--label) counter(item) ': '; "
                + "color: var(--red) } "
                + "p.other { --label: 'Hint ' } p::after { content: var(--missing, ' (end)') }",
                "<p>first</p><p class='other'>second</p>");

        assertThat(text()).contains("Note 1: first (end)").contains("Hint 2: second (end)");
    }

    @Test
    void theFirstLineAndTheFirstLetterReferToCustomProperties() throws IOException {
        layout(ROOT + ":root { --big: 30px } p::first-letter { color: var(--red); font-size: var(--big) } "
                + "p::first-line { font-weight: var(--weight, bold); color: var(--missing) }",
                "<p>First line of the paragraph</p>");

        assertThat(text()).contains("irst line of the paragraph");
    }

    @Test
    void aPageAndItsMarginBoxesReferToTheCustomPropertiesOfTheRootElement() throws IOException {
        layout(ROOT + ":root { --size: 400px 600px; --inset: 100px; --title: 'Report title' } "
                + "@page { size: var(--size); margin: var(--inset) 50px; "
                + "@top-center { content: var(--title) ' page ' counter(page); color: var(--red) } "
                + "@bottom-center { content: var(--missing, 'Fallback footer') } }",
                "<p>text</p>");

        PageBox page = renderer.getRootBox().getLayer().getPages().getFirst();
        assertThat(pagePx(page.getWidth(context()))).isEqualTo(400);
        assertThat(pagePx(page.getHeight(context()))).isEqualTo(600);
        assertThat(pagePx(page.getMarginBorderPadding(context(), Edge.TOP))).isEqualTo(100);
        assertThat(pagePx(page.getMarginBorderPadding(context(), Edge.LEFT))).isEqualTo(50);
        assertThat(text()).contains("Report title page 1").contains("Fallback footer").contains("text");
    }

    @Test
    void aPageRuleDeclaresCustomPropertiesForThePageAndItsMarginBoxes() throws IOException {
        layout(":root { --inset: 100px; --title: 'From the root' } "
                + "@page { --inset: 40px; --title: 'From the page'; size: 400px 600px; margin: var(--inset); "
                + "@top-center { content: var(--title) } } p { margin-left: var(--inset) }",
                "<p id='p'>text</p>");

        PageBox page = renderer.getRootBox().getLayer().getPages().getFirst();
        assertThat(pagePx(page.getMarginBorderPadding(context(), Edge.TOP))).isEqualTo(40);
        assertThat(px("p", CSSName.MARGIN_LEFT)).isEqualTo(100);
        assertThat(text()).contains("From the page").doesNotContain("From the root");
    }

    @Test
    void aPageWithoutAValueForACustomPropertyHasItsInitialMargins() throws IOException {
        layout("@page { size: 400px 600px; margin: var(--missing); @top-center { content: var(--missing) } "
                + "@-fs-pdf-xmp-metadata { content: var(--missing) } }",
                "<p>text</p>");

        PageBox page = renderer.getRootBox().getLayer().getPages().getFirst();
        assertThat(pagePx(page.getMarginBorderPadding(context(), Edge.TOP))).isZero();
        assertThat(text()).contains("text");
    }

    @Test
    void aFloatedTableWithACaptionKeepsItsDeclarationsWithVar() throws IOException {
        layout(ROOT + "table { float: left; background-color: var(--red) }",
                "<table><caption>caption</caption><tr><td>cell</td></tr></table>");

        // the table gets a style of its own, without the float, in a box around the table and its caption.
        // The background of the table is painted with that style.
        assertThat(text()).contains("caption").contains("cell");
        assertThat(content()).contains("0.8 0 0 rg");
    }

    @Test
    void theXmpMetadataOfAPageCanBeNamedByACustomProperty() throws IOException {
        layout(":root { --metadata: element(metadata) } #m { position: running(metadata) } "
                + "@page { @-fs-pdf-xmp-metadata { content: var(--metadata) } }",
                "<div id='m'>metadata</div><p>text</p>");

        assertThat(text()).contains("text");
        PageBox page = renderer.getRootBox().getLayer().getPages().getFirst();
        assertThat(page.getMetadata()).isSameAs(element("m"));
    }

    @Test
    void anItemOfAFlexContainerKeepsItsDeclarationsWithVar() {
        layout(ROOT + ".flex { display: flex } span { --own: #0000cc; color: var(--red); "
                + "background-color: var(--own) }",
                "<div class='flex'><span id='s'>item</span></div>");

        assertThat(style("s").getColor()).isEqualTo(RED);
        assertThat(style("s").getBackgroundColor()).isEqualTo(BLUE);
        assertThat(style("s").getIdent(CSSName.DISPLAY)).isEqualTo(IdentValue.BLOCK);
        assertThat(style("s").getCustomProperties()).containsEntry("--own", "#0000cc");
    }

    @Test
    void elementsWithTheSameDeclarationsShareAStyleOnlyWithTheSameCustomProperties() {
        layout(ROOT + ".other { --red: #0000cc } p { color: var(--red) } i { font-weight: bold }",
                "<div><p id='a'>a</p><p id='b'>b</p></div><div class='other'><p id='c'>c</p></div>"
                        + "<div class='other'><p id='d'><i id='i'>d</i></p></div>");

        assertThat(style("a")).isSameAs(style("b")).isNotSameAs(style("c"));
        assertThat(style("c")).isSameAs(style("d"));
        // an element without declarations of custom properties has the map of its parent
        assertThat(style("i").getCustomProperties()).isSameAs(style("d").getCustomProperties())
                .isNotSameAs(style("a").getCustomProperties());
        assertThat(style("a").getCustomProperties()).isSameAs(rootStyle().getCustomProperties());
    }

    @Test
    void aDocumentWithoutCustomPropertiesHasNone() {
        layout("p { color: #cc0000 }", "<p id='p'>text</p>");

        assertThat(style("p").getColor()).isEqualTo(RED);
        assertThat(style("p").getCustomProperties()).isEmpty();
        assertThat(new EmptyStyle().getCustomProperties()).isEmpty();
        assertThat(new EmptyStyle(Map.of("--a", "1px")).getCustomProperties()).containsOnly(entry("--a", "1px"));
    }

    @Test
    void theDeclarationsOfAnElementCanBeListedBeforeTheCustomPropertiesAreKnown() {
        layout(ROOT + "p { color: var(--red); width: 100px }", "<p id='p'>text</p>");

        assertThat(renderer.getSharedContext().getCss().getCascadedPropertiesMap(element("p")))
                .containsKey("width").doesNotContainKey("color");
    }

    private void layout(String css, String body) {
        renderer = new ITextRenderer();
        renderer.setDocumentFromString("<html><head><style>" + css + "</style></head><body>" + body
                + "</body></html>");
        renderer.layout();
    }

    private String text() throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        renderer.createPDF(pdf);
        try (PdfReader reader = new PdfReader(pdf.toByteArray())) {
            return new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " ");
        }
    }

    /** The content stream of the first page. */
    private String content() throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        renderer.createPDF(pdf);
        try (PdfReader reader = new PdfReader(pdf.toByteArray())) {
            return new String(reader.getPageContent(1), StandardCharsets.ISO_8859_1);
        }
    }

    private CalculatedStyle style(String id) {
        return renderer.getSharedContext().getStyle(element(id));
    }

    private CalculatedStyle rootStyle() {
        return renderer.getSharedContext().getStyle(renderer.getDocument().getDocumentElement());
    }

    private LayoutContext context() {
        return renderer.getSharedContext().newLayoutContextInstance(new ITextFontContext());
    }

    /** The length of a property of an element in CSS pixels. */
    private float px(String id, CSSName name) {
        return pagePx(style(id).getFloatPropertyProportionalTo(name, 0, context()));
    }

    private float pagePx(float dots) {
        return dots / renderer.getSharedContext().getDotsPerPixel();
    }

    private Element element(String id) {
        Element element = find(renderer.getDocument().getDocumentElement(), id);
        assertThat(element).as("element " + id).isNotNull();
        return element;
    }

    private static Element find(Element element, String id) {
        if (id.equals(element.getAttribute("id"))) {
            return element;
        }
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element childElement) {
                Element found = find(childElement, id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
