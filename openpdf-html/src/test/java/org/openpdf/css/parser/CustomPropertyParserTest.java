package org.openpdf.css.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openpdf.css.sheet.StylesheetInfo.Origin.AUTHOR;
import static org.openpdf.css.sheet.StylesheetInfo.Origin.USER;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.css.constants.CSSName;
import org.openpdf.css.constants.MarginBoxName;
import org.openpdf.css.sheet.CustomPropertyDeclaration;
import org.openpdf.css.sheet.PageRule;
import org.openpdf.css.sheet.PendingDeclaration;
import org.openpdf.css.sheet.PropertyDeclaration;
import org.openpdf.css.sheet.Ruleset;
import org.openpdf.css.sheet.Stylesheet;

/**
 * Declarations of custom properties, and declarations that refer to one with <code>var()</code>, in a style sheet.
 */
class CustomPropertyParserTest {
    private final List<String> errors = new ArrayList<>();
    private final CSSParser parser = new CSSParser((uri, message) -> errors.add(message));

    @Test
    void readsTheDeclarationsOfCustomProperties() throws IOException {
        Ruleset ruleset = ruleset("""
            :root {
                --accent: #0a7;
                --Accent :  Red ;
                --empty:;
                --important: 1px solid !important;
                --list: 1px, "a;b" , url(x.png);
                --json: { "a": [1, 2]; "b": (3) };
                --comment: 1px /* kept */ 2px;
                --\\41 b: escaped;
                --last: var(--accent)
            }
            """);

        assertThat(ruleset.getPropertyDeclarations()).isEmpty();
        assertThat(ruleset.getCustomProperties()).containsExactly(
                new CustomPropertyDeclaration("--accent", "#0a7", false, AUTHOR),
                new CustomPropertyDeclaration("--Accent", "Red", false, AUTHOR),
                new CustomPropertyDeclaration("--empty", "", false, AUTHOR),
                new CustomPropertyDeclaration("--important", "1px solid", true, AUTHOR),
                new CustomPropertyDeclaration("--list", "1px, \"a;b\" , url(x.png)", false, AUTHOR),
                new CustomPropertyDeclaration("--json", "{ \"a\": [1, 2]; \"b\": (3) }", false, AUTHOR),
                new CustomPropertyDeclaration("--comment", "1px /* kept */ 2px", false, AUTHOR),
                new CustomPropertyDeclaration("--Ab", "escaped", false, AUTHOR),
                new CustomPropertyDeclaration("--last", "var(--accent)", false, AUTHOR));
        assertThat(errors).isEmpty();
    }

    @Test
    void keepsADeclarationWithVarForLater() throws IOException {
        Ruleset ruleset = ruleset("""
            p {
                COLOR: var(--accent);
                margin: 0 VAR( --gap , 2px ) !important;
                width: 10px;
                border-top: var(--width) solid rgb(var(--r), 0, 0)
            }
            """);

        List<PropertyDeclaration> declarations = ruleset.getPropertyDeclarations();
        assertThat(declarations).hasSize(4);
        assertPending(declarations.get(0), CSSName.COLOR, "var(--accent)", false);
        assertPending(declarations.get(1), CSSName.MARGIN_SHORTHAND, "0 VAR( --gap , 2px )", true);
        assertThat(declarations.get(2)).isNotInstanceOf(PendingDeclaration.class);
        assertThat(declarations.get(2).getCSSName()).isEqualTo(CSSName.WIDTH);
        assertPending(declarations.get(3), CSSName.BORDER_TOP_SHORTHAND, "var(--width) solid rgb(var(--r), 0, 0)",
                false);
        assertThat(ruleset.getCustomProperties()).isEmpty();
        assertThat(errors).isEmpty();
    }

    @Test
    void aStyleSheetWithVarReadsItsOtherDeclarationsAsBefore() throws IOException {
        String declarations = """
                color: #cc0000; margin: 1px 2px !important; font: bold 12px/1.5 "Some Font", serif;
                background: url(a.png) no-repeat; content: "a" counter(page) ")"; border: 1px solid red
            """;

        Ruleset with = ruleset("p {" + declarations + "} a { color: var(--x) }");
        Ruleset without = ruleset("p {" + declarations + "}");

        assertThat(with.getPropertyDeclarations()).isNotEmpty().usingRecursiveComparison()
                .isEqualTo(without.getPropertyDeclarations());
        assertThat(with.getPropertyDeclarations()).noneMatch(PendingDeclaration.class::isInstance);
        assertThat(errors).isEmpty();
    }

    @Test
    void aDeclarationWithAMalformedVarIsSkipped() throws IOException {
        Ruleset ruleset = ruleset("""
            p {
                color: var(accent);
                color: var(--accent;
                color: var();
                color: var(--a --b);
                color: var(--a, var(b));
                color: var(--a) !important 1px;
                color: var(--a) ];
                --custom: (unclosed;
                --custom: closed);
                --custom: a !important b;
                width: 10px
            }
            """);

        assertThat(ruleset.getPropertyDeclarations()).hasSize(1);
        assertThat(ruleset.getPropertyDeclarations().getFirst().getCSSName()).isEqualTo(CSSName.WIDTH);
        assertThat(ruleset.getCustomProperties()).isEmpty();
        assertThat(errors).hasSize(10).allMatch(error -> error.contains("Skipping declaration"));
    }

    @Test
    void aVarOfAnUnknownPropertyIsSkippedAsBefore() throws IOException {
        Ruleset ruleset = ruleset("p { no-such-property: var(--a); width: 10px }");

        assertThat(ruleset.getPropertyDeclarations()).hasSize(1);
        assertThat(errors).singleElement().asString().contains("no-such-property is an unrecognized CSS property");
    }

    @Test
    void aRuleWithOnlyCustomPropertiesIsKept() throws IOException {
        Stylesheet stylesheet = parser.parseStylesheet(null, USER, new StringReader(":root { --a: 1px } p { }"));

        assertThat(stylesheet.getContents()).hasSize(1);
        Ruleset ruleset = (Ruleset) stylesheet.getContents().getFirst();
        assertThat(ruleset.getCustomProperties())
                .containsExactly(new CustomPropertyDeclaration("--a", "1px", false, USER));
    }

    @Test
    void readsCustomPropertiesAndVarInAStyleAttribute() {
        Ruleset ruleset = parser.parseDeclaration(AUTHOR, "--gap: 4px; padding: var(--gap); color: red");

        assertThat(ruleset.getCustomProperties())
                .containsExactly(new CustomPropertyDeclaration("--gap", "4px", false, AUTHOR));
        assertThat(ruleset.getPropertyDeclarations()).hasSize(2);
        assertPending(ruleset.getPropertyDeclarations().getFirst(), CSSName.PADDING_SHORTHAND, "var(--gap)", false);
        assertThat(errors).isEmpty();
    }

    @Test
    void readsVarInAPageRuleAndItsMarginBoxes() throws IOException {
        Stylesheet stylesheet = parser.parseStylesheet(null, AUTHOR, new StringReader("""
            @page {
                --inset: 20mm;
                margin: var(--inset);
                @top-center { content: var(--title); color: red }
            }
            """));

        PageRule page = (PageRule) stylesheet.getContents().getFirst();
        assertThat(page.getRuleset().getCustomProperties())
                .containsExactly(new CustomPropertyDeclaration("--inset", "20mm", false, AUTHOR));
        assertPending(page.getRuleset().getPropertyDeclarations().getFirst(), CSSName.MARGIN_SHORTHAND,
                "var(--inset)", false);
        List<PropertyDeclaration> topCenter = page.getMarginBoxes().get(MarginBoxName.TOP_CENTER);
        assertThat(topCenter).hasSize(2);
        assertPending(topCenter.getFirst(), CSSName.CONTENT, "var(--title)", false);
        assertThat(errors).isEmpty();
    }

    @Test
    void aFontFaceRuleHasNoCustomProperties() throws IOException {
        Stylesheet stylesheet = parser.parseStylesheet(null, AUTHOR, new StringReader("""
            @font-face { --a: 1px; font-family: var(--family); src: url(font.ttf) }
            p { color: var(--a) }
            """));

        assertThat(stylesheet.getFontFaceRules()).hasSize(1);
        assertThat(errors).singleElement().asString().contains("Skipping declaration");
    }

    @Test
    void parsesTheValueOfADeclarationAfterSubstitution() {
        List<PropertyDeclaration> margins = parser.parseDeclarationValue(
                CSSName.MARGIN_SHORTHAND, " 1px/**/2px ", AUTHOR, true, "sheet.css");
        List<PropertyDeclaration> family = parser.parseDeclarationValue(
                CSSName.FONT_FAMILY, "Some Font, serif", AUTHOR, false, "sheet.css");

        assertThat(margins).extracting(PropertyDeclaration::getCSSName).containsExactly(
                CSSName.MARGIN_TOP, CSSName.MARGIN_RIGHT, CSSName.MARGIN_BOTTOM, CSSName.MARGIN_LEFT);
        assertThat(margins).extracting(declaration -> declaration.getValue().getCssText())
                .containsExactly("1px", "2px", "1px", "2px");
        assertThat(margins).allMatch(PropertyDeclaration::isImportant);
        assertThat(family).singleElement().extracting(declaration -> declaration.getValue().getCssText())
                .asString().contains("Some Font");
        assertThat(errors).isEmpty();
    }

    @Test
    void aValueThatIsNotValidForThePropertyAfterSubstitutionGivesNoDeclarations() {
        assertThat(parser.parseDeclarationValue(CSSName.WIDTH, "red", AUTHOR, false, "sheet.css")).isNull();
        assertThat(parser.parseDeclarationValue(CSSName.WIDTH, "1px;", AUTHOR, false, "sheet.css")).isNull();
        assertThat(parser.parseDeclarationValue(CSSName.WIDTH, "", AUTHOR, false, "sheet.css")).isNull();
        assertThat(parser.parseDeclarationValue(CSSName.COLOR, "red } p { color: blue", AUTHOR, false, "sheet.css"))
                .isNull();

        assertThat(errors).hasSize(4);
    }

    private Ruleset ruleset(String css) throws IOException {
        Stylesheet stylesheet = parser.parseStylesheet(null, AUTHOR, new StringReader(css));
        return (Ruleset) stylesheet.getContents().getFirst();
    }

    private static void assertPending(PropertyDeclaration declaration, CSSName name, String text, boolean important) {
        assertThat(declaration).isInstanceOf(PendingDeclaration.class);
        assertThat(declaration.getCSSName()).isEqualTo(name);
        assertThat(declaration.getValue().getCssText()).isEqualTo(text);
        assertThat(declaration.isImportant()).isEqualTo(important);
        assertThat(declaration.getOrigin()).isEqualTo(AUTHOR);
    }
}
