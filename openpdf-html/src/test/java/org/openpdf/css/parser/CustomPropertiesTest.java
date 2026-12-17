package org.openpdf.css.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.openpdf.css.sheet.StylesheetInfo.Origin.AUTHOR;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.css.sheet.CustomPropertyDeclaration;

/**
 * The substitution of <code>var()</code> and the values of the custom properties of an element.
 */
class CustomPropertiesTest {
    private static final Map<String, String> VALUES = Map.of(
            "--color", "red",
            "--n", "10",
            "--border", "1px solid",
            "--empty", "",
            "--string", "\"a) b\"");

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            var(--color)                           | red
            `var( --color )`                       | red
            VAR(--color)                           | red
            var(--\\63olor)                        | red
            var(--border) var(--color)             | 1px solid red
            var(--color, blue)                     | red
            var(--color, var(--missing))           | red
            var(--color,)                          | red
            var(--missing, blue)                   | blue
            var(--missing,blue)                    | blue
            var(--missing, 1px, 2px)               | 1px, 2px
            var(--missing, var(--color))           | red
            var(--missing, var(--other, 5px))      | 5px
            var(--missing, var(--other, var(--n))) | 10
            var(--missing, (1 + 2) [x] {y})        | (1 + 2) [x] {y}
            var(--missing, rgb(1, 2, 3)) solid     | rgb(1, 2, 3) solid
            rgb(var(--n), var(--n), 0)             | rgb(10, 10, 0)
            calc(var(--n) * 2px)                   | calc(10 * 2px)
            url(a.png) var(--color)                | url(a.png) red
            var(--string) var(--color)             | "a) b" red
            "var(--color)" var(--color)            | "var(--color)" red
            a /* var(--missing) */ var(--color)    | a /* var(--missing) */ red
            no variables, here                     | no variables, here
            """)
    void substitutesTheValueOfACustomProperty(String value, String expected) {
        assertThat(CustomProperties.substitute(value, VALUES)).isEqualTo(expected);
    }

    @Test
    void aCustomPropertyWithoutValueUsesTheFallbackAlsoWhenThatIsEmpty() {
        assertThat(CustomProperties.substitute("var(--missing,)", VALUES)).isEmpty();
        assertThat(CustomProperties.substitute("a var(--empty) b", VALUES)).isEqualTo("a  b");
        assertThat(CustomProperties.substitute("var(--empty)", VALUES)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "var(--missing)",
        "1px var(--missing) 2px",
        "var(--missing, var(--other))",
        "var(--Color)",
        "var()",
        "var(color)",
        "var(--color blue)",
        "var(--color",
        "var(--missing, blue",
        "var(--color, blue",
        "var(--missing, (blue)",
        "var(--missing, blue))",
        "var(--color, ])",
        "var(--missing, ])",
        "rgb(var(--n), 0, 0",
        "var(--color) )",
        "var(--missing, var(nope))",
    })
    void aValueThatCannotBeSubstitutedIsInvalid(String value) {
        assertThat(CustomProperties.substitute(value, VALUES)).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            var(--n)px                | 10/**/px
            var(--n)var(--n)          | 10/**/10
            +var(--n)                 | +/**/10
            12px/var(--n)             | 12px//**/10
            #var(--color)             | #/**/red
            var(--missing, 1)var(--n) | 1/**/10
            var(--n)%                 | 10/**/%
            var(--n)(1)               | 10/**/(1)
            (var(--n))                | (10)
            var(--n),var(--n)         | 10,10
            var(--n) px               | 10 px
            [var(--n)]                | [10]
            """)
    void aSubstitutedValueDoesNotBecomeOneTokenWithTheTextNextToIt(String value, String expected) {
        assertThat(CustomProperties.substitute(value, VALUES)).isEqualTo(expected);
    }

    @Test
    void findsTheCustomPropertiesAValueRefersTo() {
        assertThat(CustomProperties.references("1px solid red")).isEmpty();
        assertThat(CustomProperties.references("var(--a) VAR( --b , var(--c, var(--a))) 'var(--d)'"))
                .containsExactly("--a", "--b", "--c", "--a");
        assertThat(CustomProperties.references("var(--a, var(b))")).isNull();
        assertThat(CustomProperties.references("var(--a")).isNull();
    }

    @Test
    void anElementHasTheCustomPropertiesOfItsParentAndItsOwn() {
        Map<String, String> inherited = Map.of("--a", "1px", "--b", "2px");

        Map<String, String> values = CustomProperties.compute(inherited, declarations(
                "--b", "3px",
                "--c", "var(--a) var(--b)",
                "--B", "4px"));

        assertThat(values).containsOnly(
                entry("--a", "1px"), entry("--b", "3px"), entry("--c", "1px 3px"), entry("--B", "4px"));
        assertThat(CustomProperties.compute(inherited, List.of())).isEqualTo(inherited);
    }

    @Test
    void theLastDeclarationOfACustomPropertyIsItsValue() {
        assertThat(CustomProperties.compute(Map.of(), declarations("--a", "1px", "--b", "var(--a)", "--a", "2px")))
                .containsOnly(entry("--a", "2px"), entry("--b", "2px"));
    }

    @Test
    void customPropertiesMayReferToEachOtherInAnyOrder() {
        assertThat(CustomProperties.compute(Map.of(), declarations(
                "--d", "var(--c) var(--b)",
                "--c", "var(--b)",
                "--b", "var(--a, none)",
                "--a", "1px")))
                .containsOnly(entry("--a", "1px"), entry("--b", "1px"), entry("--c", "1px"), entry("--d", "1px 1px"));
    }

    @Test
    void aCustomPropertyThatRefersToItselfHasNoValue() {
        Map<String, String> inherited = Map.of("--a", "inherited", "--one", "inherited");

        Map<String, String> values = CustomProperties.compute(inherited, declarations(
                "--a", "var(--a) 1px",
                "--one", "var(--two)",
                "--two", "var(--three, 2px)",
                "--three", "calc(var(--one) + 1px)",
                "--uses-cycle", "var(--one)",
                "--uses-fallback", "var(--two, fallback)",
                "--fine", "3px"));

        assertThat(values).containsOnly(entry("--uses-fallback", "fallback"), entry("--fine", "3px"));
    }

    @Test
    void aCycleThroughAFallbackValueIsACycle() {
        assertThat(CustomProperties.compute(Map.of(), declarations(
                "--a", "var(--b, 1px)",
                "--b", "var(--missing, var(--a))",
                "--c", "var(--missing, var(--c))")))
                .isEmpty();
    }

    @Test
    void aCustomPropertyWithoutValueOfTheParentIsNotACycle() {
        assertThat(CustomProperties.compute(Map.of("--b", "2px"), declarations(
                "--a", "var(--missing)",
                "--b", "var(--missing)",
                "--c", "var(--missing, var(--b, 3px))")))
                .containsOnly(entry("--c", "3px"));
    }

    @Test
    void theKeywordsOfAllPropertiesApplyToCustomProperties() {
        Map<String, String> inherited = Map.of("--a", "1px", "--b", "2px", "--c", "3px", "--d", "4px");

        Map<String, String> values = CustomProperties.compute(inherited, declarations(
                "--a", "initial",
                "--b", "inherit",
                "--c", "UNSET",
                "--d", "revert",
                "--e", "inherit",
                "--f", "var(--a, gone) var(--b)",
                "--g", "initial value"));

        assertThat(values).containsOnly(entry("--b", "2px"), entry("--c", "3px"), entry("--d", "4px"),
                entry("--f", "gone 2px"), entry("--g", "initial value"));
    }

    @Test
    void manyCustomPropertiesThatReferToEachOtherDoNotOverflowTheStack() {
        int count = 20_000;
        List<CustomPropertyDeclaration> chain = new ArrayList<>();
        List<CustomPropertyDeclaration> cycle = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            chain.add(declaration("--p" + i, i == count - 1 ? "1px" : "var(--p" + (i + 1) + ")"));
            cycle.add(declaration("--p" + i, "var(--p" + (i + 1) % count + ")"));
        }

        assertThat(CustomProperties.compute(Map.of(), chain)).hasSize(count).containsEntry("--p0", "1px");
        assertThat(CustomProperties.compute(Map.of(), cycle)).isEmpty();
    }

    @Test
    void deeplyNestedBracketsAndFallbacksDoNotOverflowTheStack() {
        int depth = 50_000;
        String brackets = "(".repeat(depth) + "var(--color)" + ")".repeat(depth);
        String fallbacks = "var(--missing, ".repeat(depth) + "var(--color)" + ")".repeat(depth);

        assertThat(CustomProperties.substitute(brackets, VALUES))
                .isEqualTo("(".repeat(depth) + "red" + ")".repeat(depth));
        assertThat(CustomProperties.substitute(fallbacks, VALUES)).isEqualTo("red");
        assertThat(CustomProperties.references(fallbacks)).hasSize(depth + 1);
    }

    private static List<CustomPropertyDeclaration> declarations(String... namesAndValues) {
        List<CustomPropertyDeclaration> result = new ArrayList<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            result.add(declaration(namesAndValues[i], namesAndValues[i + 1]));
        }
        return result;
    }

    private static CustomPropertyDeclaration declaration(String name, String value) {
        return new CustomPropertyDeclaration(name, value, false, AUTHOR);
    }
}
