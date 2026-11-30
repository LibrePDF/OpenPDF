package org.openpdf.text.factories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.Color;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class StyleAttributesTest {

    @ParameterizedTest
    @ValueSource(strings = {"#f09", "#F09", "#ff0099", "#FF0099", " #ff0099 ", "rgb(255, 0, 153)", "rgb(255 0 153)",
            "rgb(100%, 0%, 60%)"})
    void decodesColour(String text) {
        assertThat(StyleAttributes.decodeColor(text)).isEqualTo(new Color(255, 0, 153));
    }

    @ParameterizedTest
    @ValueSource(strings = {"#f09a", "#ff0099aa", "rgba(255, 0, 153, 0.667)"})
    void decodesColourWithAlpha(String text) {
        assertThat(StyleAttributes.decodeColor(text)).isEqualTo(new Color(255, 0, 153, 170));
    }

    @Test
    void decodesNamedColours() {
        assertThat(StyleAttributes.decodeColor("black")).isEqualTo(Color.BLACK);
        assertThat(StyleAttributes.decodeColor("RED")).isEqualTo(Color.RED);
        assertThat(StyleAttributes.decodeColor("aliceblue")).isEqualTo(new Color(0xf0, 0xf8, 0xff));
        assertThat(StyleAttributes.decodeColor("transparent").getAlpha()).isZero();
    }

    @Test
    void decodesHslColours() {
        assertThat(StyleAttributes.decodeColor("hsl(0, 100%, 50%)")).isEqualTo(Color.RED);
        assertThat(StyleAttributes.decodeColor("hsl(120, 100%, 50%)")).isEqualTo(Color.GREEN);
        assertThat(StyleAttributes.decodeColor("hsl(240, 100%, 50%)")).isEqualTo(Color.BLUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "#", "#ab", "#zzz", "#12345", "nosuchcolour", "rgb(1, 2)"})
    void returnsNullForTextThatIsNotAColour(String text) {
        assertThat(StyleAttributes.decodeColor(text)).isNull();
    }

    @Test
    void returnsNullForNoColour() {
        assertThat(StyleAttributes.decodeColor(null)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"12, 12", "12pt, 12", "1in, 72", "2.54cm, 72", "25.4mm, 72", "2pc, 24", "-3.5, -3.5", "abc, 0"})
    void parsesLength(String text, float expected) {
        assertThat(StyleAttributes.parseLength(text)).isCloseTo(expected, within(1e-3f));
    }

    @ParameterizedTest
    @CsvSource({"12, 12", "1in, 72", "2em, 20", "2ex, 10", "150%, 15", "medium, 12", "x-large, 18", "XX-SMALL, 7.2",
            "larger, 12", "smaller, 8.9"})
    void parsesLengthRelativeToFontSize(String text, float expected) {
        assertThat(StyleAttributes.parseLength(text, 10f)).isCloseTo(expected, within(1e-3f));
    }

    @Test
    void parsesNoLengthAsZero() {
        assertThat(StyleAttributes.parseLength(null, 10f)).isZero();
    }

    @Test
    void parsesAttributes() {
        Properties attributes = StyleAttributes.parseAttributes(
                "Font-Family: \"Times\"; font-size: 12pt ;color:red;broken");

        assertThat(attributes).containsOnlyKeys("font-family", "font-size", "color")
                .containsEntry(StyleAttributes.CSS_KEY_FONTFAMILY, "Times")
                .containsEntry(StyleAttributes.CSS_KEY_FONTSIZE, "12pt")
                .containsEntry(StyleAttributes.CSS_KEY_COLOR, "red");
        assertThat(StyleAttributes.parseAttributes(null)).isEmpty();
    }
}
