package org.openpdf.svg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SvgValuesTest {

    private static final int[] RED = {255, 0, 0};

    @ParameterizedTest
    @CsvSource(textBlock = """
            10,     10
            10px,   10
            1.5e1,  15
            72pt,   96
            1in,    96
            25.4mm, 96
            2.54cm, 96
            6pc,    96
            2em,    20
            50%,    100
            ' 7 ',  7
            """)
    void lengths(String value, double expected) {
        assertThat(SvgValues.length(value, 200, 10)).isCloseTo(expected, within(1e-9));
    }

    @Test
    void invalidLengthsAreNaN() {
        assertThat(SvgValues.length("abc", 100, 16)).isNaN();
        assertThat(SvgValues.length("10 px", 100, 16)).isNaN();
        assertThat(SvgValues.length(null, 100, 16)).isNaN();
        assertThat(SvgValues.length("1e999", 100, 16)).isNaN();
    }

    @Test
    void colors() {
        assertThat(SvgValues.color("#f80", RED)).containsExactly(255, 136, 0);
        assertThat(SvgValues.color("#0080FF", RED)).containsExactly(0, 128, 255);
        assertThat(SvgValues.color("rgb(1, 2, 3)", RED)).containsExactly(1, 2, 3);
        assertThat(SvgValues.color("rgb(100%,0%,50%)", RED)).containsExactly(255, 0, 128);
        assertThat(SvgValues.color("rgba(300,-5,0,0.5)", RED)).containsExactly(255, 0, 0);
        assertThat(SvgValues.color("SteelBlue", RED)).containsExactly(70, 130, 180);
        assertThat(SvgValues.color("currentColor", RED)).containsExactly(255, 0, 0);
    }

    @Test
    void invalidColorsAreNull() {
        assertThat(SvgValues.color("#12", RED)).isNull();
        assertThat(SvgValues.color("#ggg", RED)).isNull();
        assertThat(SvgValues.color("notacolor", RED)).isNull();
        assertThat(SvgValues.color("rgb(a,b,c)", RED)).isNull();
    }

    @Test
    void transforms() {
        assertThat(SvgValues.transform("translate(10 20)")).containsExactly(1, 0, 0, 1, 10, 20);
        assertThat(SvgValues.transform("scale(2)")).containsExactly(2, 0, 0, 2, 0, 0);
        assertThat(SvgValues.transform("translate(10) scale(2,3)")).containsExactly(2, 0, 0, 3, 10, 0);
        assertThat(SvgValues.transform("matrix(1,2,3,4,5,6)")).containsExactly(1, 2, 3, 4, 5, 6);
    }

    @Test
    void rotationAroundAPointKeepsThePoint() {
        double[] m = SvgValues.transform("rotate(90 10 10)");
        assertThat(m[0] * 10 + m[2] * 10 + m[4]).isCloseTo(10, within(1e-9));
        assertThat(m[1] * 10 + m[3] * 10 + m[5]).isCloseTo(10, within(1e-9));
        assertThat(m[1]).isCloseTo(1, within(1e-9));
    }

    @Test
    void invalidTransformsAreTheIdentity() {
        assertThat(SvgValues.transform("translate(1,2,3)")).containsExactly(1, 0, 0, 1, 0, 0);
        assertThat(SvgValues.transform("rotate(x)")).containsExactly(1, 0, 0, 1, 0, 0);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            sans-serif,          false, false, Helvetica
            'Arial, sans-serif', true,  false, Helvetica-Bold
            serif,               false, true,  Times-Italic
            Times New Roman,     true,  true,  Times-BoldItalic
            monospace,           false, false, Courier
            Courier New,         true,  true,  Courier-BoldOblique
            """)
    void standardFontsForTheGenericFamilies(String family, boolean bold, boolean italic, String font) {
        assertThat(SvgPainter.defaultFont(family, bold, italic).getPostscriptFontName()).isEqualTo(font);
    }

    @Test
    void viewBoxIsCenteredAndScaledToFit() {
        double[] m = SvgPainter.viewBoxTransform(new double[] {0, 0, 10, 20}, null, 0, 0, 100, 100);
        assertThat(m).containsExactly(5, 0, 0, 5, 25, 0);
        double[] none = SvgPainter.viewBoxTransform(new double[] {0, 0, 10, 20}, "none", 0, 0, 100, 100);
        assertThat(none).containsExactly(10, 0, 0, 5, 0, 0);
        double[] slice = SvgPainter.viewBoxTransform(new double[] {0, 0, 10, 20}, "xMinYMin slice", 0, 0, 100, 100);
        assertThat(slice).containsExactly(10, 0, 0, 10, 0, 0);
    }
}
