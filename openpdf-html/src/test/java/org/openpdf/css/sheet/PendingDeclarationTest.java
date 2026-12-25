package org.openpdf.css.sheet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openpdf.css.sheet.StylesheetInfo.Origin.AUTHOR;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.openpdf.css.constants.CSSName;
import org.openpdf.css.parser.FSCMYKColor;
import org.openpdf.css.parser.FSRGBColor;
import org.openpdf.css.parser.PropertyValue;
import org.w3c.dom.css.CSSPrimitiveValue;
import org.w3c.dom.css.CSSValue;

/**
 * A declaration that refers to a custom property, and the declarations it is for an element.
 */
class PendingDeclarationTest {

    @Test
    void isTheDeclarationsOfItsPropertyWithTheCustomPropertiesOfAnElement() {
        PendingDeclaration border = pending(CSSName.BORDER_TOP_SHORTHAND, "var(--width) solid var(--color, blue)");

        List<PropertyDeclaration> red = border.resolve(Map.of("--width", "2px", "--color", "red"));
        List<PropertyDeclaration> blue = border.resolve(Map.of("--width", "0.5em"));

        assertThat(red).extracting(PropertyDeclaration::getCSSName).containsExactlyInAnyOrder(
                CSSName.BORDER_TOP_WIDTH, CSSName.BORDER_TOP_STYLE, CSSName.BORDER_TOP_COLOR);
        assertThat(value(red, CSSName.BORDER_TOP_WIDTH).getCssText()).isEqualTo("2px");
        assertThat(value(red, CSSName.BORDER_TOP_COLOR).getFSColor()).isEqualTo(new FSRGBColor(255, 0, 0));
        assertThat(value(blue, CSSName.BORDER_TOP_WIDTH).getCssText()).isEqualTo("0.5em");
        assertThat(value(blue, CSSName.BORDER_TOP_COLOR).getFSColor()).isEqualTo(new FSRGBColor(0, 0, 255));
        assertThat(red).allMatch(declaration -> !declaration.isImportant() && declaration.getOrigin() == AUTHOR);
    }

    @Test
    void isNoDeclarationWhenACustomPropertyHasNoValueOrTheValueIsNotValid() {
        PendingDeclaration width = pending(CSSName.WIDTH, "var(--width)");

        assertThat(width.resolve(Map.of())).isNull();
        assertThat(width.resolve(Map.of("--width", "red"))).isNull();
        assertThat(width.resolve(Map.of("--width", "10px 20px"))).isNull();
        assertThat(width.resolve(Map.of("--width", ""))).isNull();
        assertThat(width.resolve(Map.of("--width", "10px"))).hasSize(1);
    }

    @Test
    void aSubstitutedValueIsNotPartOfTheTokenNextToIt() {
        assertThat(pending(CSSName.WIDTH, "var(--n)px").resolve(Map.of("--n", "10"))).isNull();
        assertThat(pending(CSSName.COLOR, "#var(--hex)").resolve(Map.of("--hex", "ff0000"))).isNull();
    }

    @Test
    void aCmykColorIsValidOnlyWhereTheStyleSheetAllowsIt() {
        Map<String, String> custom = Map.of("--ink", "cmyk(0, 1, 1, 0)");
        PendingDeclaration cmyk = new PendingDeclaration(CSSName.COLOR, "var(--ink)", false, AUTHOR, null, true);

        assertThat(value(cmyk.resolve(custom), CSSName.COLOR).getFSColor()).isInstanceOf(FSCMYKColor.class);
        assertThat(pending(CSSName.COLOR, "var(--ink)").resolve(custom)).isNull();
    }

    @Test
    void aKeywordOfAllPropertiesCanComeFromACustomProperty() {
        List<PropertyDeclaration> margins = pending(CSSName.MARGIN_SHORTHAND, "var(--m)")
                .resolve(Map.of("--m", "inherit"));

        assertThat(margins).hasSize(4)
                .allMatch(margin -> margin.getValue().getCssValueType() == CSSValue.CSS_INHERIT);
    }

    @Test
    void theFingerprintTellsDeclarationsApart() {
        PropertyDeclaration string = new PropertyDeclaration(CSSName.COLOR,
                new PropertyValue(CSSPrimitiveValue.CSS_STRING, "var(--a)", "var(--a)"), false, AUTHOR);

        assertThat(pending(CSSName.COLOR, "var(--a)").getFingerprint())
                .isEqualTo(pending(CSSName.COLOR, "var(--a)").getFingerprint())
                .isEqualTo(new PendingDeclaration(CSSName.COLOR, "var(--a)", true, AUTHOR, "other.css", false)
                        .getFingerprint())
                .isNotEqualTo(new PendingDeclaration(CSSName.COLOR, "var(--a)", false, AUTHOR, "sheet.css", true)
                        .getFingerprint())
                .isNotEqualTo(pending(CSSName.COLOR, "var(--b)").getFingerprint())
                .isNotEqualTo(pending(CSSName.BACKGROUND_COLOR, "var(--a)").getFingerprint())
                .isNotEqualTo(string.getFingerprint());
    }

    static Stream<CSSName> properties() {
        return IntStream.range(0, CSSName.countCSSNames())
                .mapToObj(CSSName::getByID)
                .filter(name -> CSSName.isImplemented(name) && CSSName.getPropertyBuilder(name) != null);
    }

    /**
     * A declaration that is not valid for an element takes the declarations of its properties away. These are
     * the property itself, or the properties of a shorthand property, and never a shorthand property.
     */
    @ParameterizedTest
    @MethodSource("properties")
    void knowsThePropertiesOfEveryProperty(CSSName name) {
        Set<String> primitive = new HashSet<>();
        CSSName.allCSS2PrimitivePropertyNames().forEachRemaining(primitive::add);

        List<CSSName> properties = pending(name, "var(--a)").getProperties();

        assertThat(properties).isNotEmpty().doesNotHaveDuplicates()
                .allMatch(property -> primitive.contains(property.toString()));
        if (primitive.contains(name.toString())) {
            assertThat(properties).containsExactly(name);
        } else {
            assertThat(properties).hasSizeGreaterThan(1);
        }
    }

    @Test
    void aShorthandPropertyHasThePropertiesItSets() {
        assertThat(pending(CSSName.COLOR, "var(--a)").getProperties()).containsExactly(CSSName.COLOR);
        assertThat(pending(CSSName.MARGIN_SHORTHAND, "var(--a)").getProperties()).containsExactlyInAnyOrder(
                CSSName.MARGIN_TOP, CSSName.MARGIN_RIGHT, CSSName.MARGIN_BOTTOM, CSSName.MARGIN_LEFT);
        assertThat(pending(CSSName.BORDER_SHORTHAND, "var(--a)").getProperties()).hasSize(12);
        assertThat(pending(CSSName.FONT_SHORTHAND, "var(--a)").getProperties())
                .contains(CSSName.FONT_FAMILY, CSSName.FONT_SIZE, CSSName.LINE_HEIGHT, CSSName.FONT_WEIGHT);
    }

    private static PendingDeclaration pending(CSSName name, String text) {
        return new PendingDeclaration(name, text, false, AUTHOR, "sheet.css", false);
    }

    private static PropertyValue value(List<PropertyDeclaration> declarations, CSSName name) {
        assertThat(declarations).isNotNull();
        return declarations.stream()
                .filter(declaration -> declaration.getCSSName() == name)
                .map(declaration -> (PropertyValue) declaration.getValue())
                .findFirst()
                .orElseThrow();
    }
}
