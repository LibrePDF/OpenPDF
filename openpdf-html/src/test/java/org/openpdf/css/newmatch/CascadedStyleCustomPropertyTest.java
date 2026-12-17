package org.openpdf.css.newmatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.openpdf.css.sheet.StylesheetInfo.Origin.AUTHOR;
import static org.openpdf.css.sheet.StylesheetInfo.Origin.USER;
import static org.openpdf.css.sheet.StylesheetInfo.Origin.USER_AGENT;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openpdf.css.constants.CSSName;
import org.openpdf.css.constants.IdentValue;
import org.openpdf.css.parser.FSRGBColor;
import org.openpdf.css.parser.PropertyValue;
import org.openpdf.css.sheet.CustomPropertyDeclaration;
import org.openpdf.css.sheet.PendingDeclaration;
import org.openpdf.css.sheet.PropertyDeclaration;
import org.openpdf.css.sheet.StylesheetInfo.Origin;

/**
 * The cascade of declarations that refer to a custom property, and of the declarations of custom properties.
 */
class CascadedStyleCustomPropertyTest {
    private static final Map<String, String> PARENT = Map.of("--color", "red", "--other", "blue", "--gap", "4px");

    @Test
    void aStyleWithoutCustomPropertiesIsItsOwnResolvedStyle() {
        CascadedStyle style = new CascadedStyle(List.of(color("green", false, AUTHOR)));

        assertThat(style.resolve(PARENT)).isSameAs(style);
        assertThat(style.getCustomProperties()).isNull();
        assertThat(CascadedStyle.emptyCascadedStyle.resolve(PARENT)).isSameAs(CascadedStyle.emptyCascadedStyle);
    }

    @Test
    void aDeclarationWithVarIsAPropertyOnlyOfTheResolvedStyle() {
        CascadedStyle style = new CascadedStyle(List.of(
                pending(CSSName.COLOR, "var(--color)", false, AUTHOR),
                pending(CSSName.MARGIN_SHORTHAND, "var(--gap) 0", false, AUTHOR)));

        CascadedStyle resolved = style.resolve(PARENT);

        assertThat(style.hasProperty(CSSName.COLOR)).isFalse();
        assertThat(colorOf(resolved)).isEqualTo(new FSRGBColor(255, 0, 0));
        assertThat(resolved.propertyByName(CSSName.MARGIN_TOP).getValue().getCssText()).isEqualTo("4px");
        assertThat(resolved.propertyByName(CSSName.MARGIN_LEFT).getValue().getCssText()).isEqualTo("0");
        assertThat(resolved.resolve(Map.of())).isSameAs(resolved);
        assertThat(colorOf(style.resolve(Map.of("--color", "blue")))).isEqualTo(new FSRGBColor(0, 0, 255));
    }

    @Test
    void theLastDeclarationOfTheHighestImportanceAndOriginWins() {
        assertThat(colorOf(resolved(color("green", false, AUTHOR), pending("var(--color)", false, AUTHOR))))
                .isEqualTo(new FSRGBColor(255, 0, 0));
        assertThat(colorOf(resolved(pending("var(--color)", false, AUTHOR), color("green", false, AUTHOR))))
                .isEqualTo(new FSRGBColor(0, 128, 0));
        assertThat(colorOf(resolved(pending("var(--color)", true, AUTHOR), color("green", false, AUTHOR))))
                .isEqualTo(new FSRGBColor(255, 0, 0));
        assertThat(colorOf(resolved(pending("var(--color)", false, AUTHOR), color("green", false, USER_AGENT))))
                .isEqualTo(new FSRGBColor(255, 0, 0));
        assertThat(colorOf(resolved(color("green", true, USER), pending("var(--color)", true, AUTHOR))))
                .isEqualTo(new FSRGBColor(0, 128, 0));
        assertThat(colorOf(resolved(pending("var(--color)", false, AUTHOR), pending("var(--other)", false, AUTHOR))))
                .isEqualTo(new FSRGBColor(0, 0, 255));
    }

    @Test
    void aDeclarationThatIsNotValidForTheElementTakesTheDeclarationsOfItsPropertiesAway() {
        CascadedStyle resolved = resolved(
                color("green", false, AUTHOR),
                declaration(CSSName.MARGIN_LEFT, new PropertyValue(IdentValue.AUTO), false, AUTHOR),
                declaration(CSSName.PADDING_LEFT, new PropertyValue(IdentValue.AUTO), false, AUTHOR),
                pending(CSSName.COLOR, "var(--missing)", false, AUTHOR),
                pending(CSSName.MARGIN_SHORTHAND, "var(--color)", false, AUTHOR));

        assertThat(resolved.hasProperty(CSSName.COLOR)).isFalse();
        assertThat(resolved.hasProperty(CSSName.MARGIN_LEFT)).isFalse();
        assertThat(resolved.hasProperty(CSSName.PADDING_LEFT)).isTrue();
    }

    @Test
    void theDeclarationsOfCustomPropertiesAreCascadedByImportanceAndOrigin() {
        CascadedStyle style = new CascadedStyle(List.of(pending("var(--a)", false, AUTHOR)), List.of(
                new CustomPropertyDeclaration("--a", "red", true, AUTHOR),
                new CustomPropertyDeclaration("--a", "blue", false, AUTHOR),
                new CustomPropertyDeclaration("--b", "1px", false, AUTHOR),
                new CustomPropertyDeclaration("--b", "2px", false, USER_AGENT),
                new CustomPropertyDeclaration("--c", "1px", true, AUTHOR),
                new CustomPropertyDeclaration("--c", "2px", true, USER),
                new CustomPropertyDeclaration("--d", "var(--gap) var(--b)", false, AUTHOR)));

        CascadedStyle resolved = style.resolve(PARENT);

        assertThat(style.getCustomProperties()).isNull();
        assertThat(resolved.getCustomProperties()).containsOnly(entry("--color", "red"), entry("--other", "blue"),
                entry("--gap", "4px"), entry("--a", "red"), entry("--b", "1px"), entry("--c", "2px"),
                entry("--d", "4px 1px"));
        assertThat(colorOf(resolved)).isEqualTo(new FSRGBColor(255, 0, 0));
    }

    @Test
    void aStyleWithOnlyDeclarationsOfCustomPropertiesHasTheirValuesWhenResolved() {
        CascadedStyle style = new CascadedStyle(List.of(color("green", false, AUTHOR)),
                List.of(new CustomPropertyDeclaration("--color", "var(--other)", false, AUTHOR)));

        CascadedStyle resolved = style.resolve(PARENT);

        assertThat(resolved).isNotSameAs(style);
        assertThat(resolved.getCustomProperties()).containsEntry("--color", "blue").hasSize(3);
        assertThat(colorOf(resolved)).isEqualTo(new FSRGBColor(0, 128, 0));
        assertThat(resolved.resolve(Map.of())).isSameAs(resolved);
    }

    @Test
    void aLayoutStyleKeepsTheDeclarationsWithVarAndTheCustomProperties() {
        CascadedStyle style = new CascadedStyle(
                List.of(pending("var(--own)", false, AUTHOR),
                        pending(CSSName.FLOAT, "var(--float)", true, AUTHOR),
                        declaration(CSSName.DISPLAY, new PropertyValue(IdentValue.INLINE), true, AUTHOR)),
                List.of(new CustomPropertyDeclaration("--own", "var(--other)", false, AUTHOR),
                        new CustomPropertyDeclaration("--float", "left", false, AUTHOR)));
        PropertyDeclaration[] layout = {
            CascadedStyle.createLayoutPropertyDeclaration(CSSName.FLOAT, IdentValue.NONE),
            CascadedStyle.createLayoutPropertyDeclaration(CSSName.DISPLAY, IdentValue.BLOCK),
        };

        CascadedStyle unresolved = CascadedStyle.createLayoutStyle(style, layout);
        CascadedStyle resolved = CascadedStyle.createLayoutStyle(style.resolve(PARENT), layout);

        for (CascadedStyle result : List.of(unresolved.resolve(PARENT), resolved.resolve(Map.of()))) {
            assertThat(colorOf(result)).isEqualTo(new FSRGBColor(0, 0, 255));
            assertThat(result.getIdent(CSSName.FLOAT)).isEqualTo(IdentValue.NONE);
            assertThat(result.getIdent(CSSName.DISPLAY)).isEqualTo(IdentValue.BLOCK);
            assertThat(result.getCustomProperties()).containsEntry("--own", "blue").containsEntry("--gap", "4px");
        }
        assertThat(unresolved.getFingerprint()).isNotEqualTo(style.getFingerprint());
    }

    @Test
    void theFingerprintTellsStylesWithDifferentCustomPropertiesApart() {
        List<PropertyDeclaration> declarations = List.of(color("green", false, AUTHOR));
        CascadedStyle one = new CascadedStyle(declarations, custom("--a", "1px"));

        assertThat(one.getFingerprint())
                .isEqualTo(new CascadedStyle(declarations, custom("--a", "1px")).getFingerprint())
                .isNotEqualTo(new CascadedStyle(declarations).getFingerprint())
                .isNotEqualTo(new CascadedStyle(declarations, custom("--a", "2px")).getFingerprint())
                .isNotEqualTo(new CascadedStyle(declarations, custom("--b", "1px")).getFingerprint())
                .isNotEqualTo(new CascadedStyle(declarations, custom("--a1", "px")).getFingerprint());
        assertThat(new CascadedStyle(List.of(pending("var(--a)", false, AUTHOR))).getFingerprint())
                .isEqualTo(new CascadedStyle(List.of(pending("var(--a)", false, AUTHOR))).getFingerprint())
                .isNotEqualTo(new CascadedStyle(List.of(pending("var(--b)", false, AUTHOR))).getFingerprint())
                .isNotEqualTo(CascadedStyle.emptyCascadedStyle.getFingerprint());
        // the order of the declarations is part of the fingerprint: the last one wins
        assertThat(new CascadedStyle(List.of(pending("var(--a)", false, AUTHOR), color("green", false, AUTHOR)))
                .getFingerprint())
                .isNotEqualTo(new CascadedStyle(List.of(color("green", false, AUTHOR),
                        pending("var(--a)", false, AUTHOR))).getFingerprint());
    }

    private static CascadedStyle resolved(PropertyDeclaration... declarations) {
        return new CascadedStyle(List.of(declarations)).resolve(PARENT);
    }

    private static FSRGBColor colorOf(CascadedStyle style) {
        return (FSRGBColor) ((PropertyValue) style.propertyByName(CSSName.COLOR).getValue()).getFSColor();
    }

    private static List<CustomPropertyDeclaration> custom(String name, String value) {
        return List.of(new CustomPropertyDeclaration(name, value, false, AUTHOR));
    }

    private static PropertyDeclaration color(String color, boolean important, Origin origin) {
        return new PendingDeclaration(CSSName.COLOR, color, important, origin, null, false)
                .resolve(Map.of()).getFirst();
    }

    private static PendingDeclaration pending(String text, boolean important, Origin origin) {
        return pending(CSSName.COLOR, text, important, origin);
    }

    private static PendingDeclaration pending(CSSName name, String text, boolean important, Origin origin) {
        return new PendingDeclaration(name, text, important, origin, null, false);
    }

    private static PropertyDeclaration declaration(
            CSSName name, PropertyValue value, boolean important, Origin origin) {
        return new PropertyDeclaration(name, value, important, origin);
    }
}
