package org.openpdf.pdf;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.openpdf.pdf.SvgRenderingTest.forms;
import static org.openpdf.pdf.SvgRenderingTest.render;

import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Tests the gradients, clipping paths, masks and markers of SVG images in the PDF.
 */
class SvgEffectsRenderingTest {

    private static final String RED = "1 0 0 rg";
    /** The clip operator and the end of the path, which PDF content has on two lines. */
    private static final String CLIP = "W\nn";

    private static String svg(String content) {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"100\" viewBox=\"0 0 200 100\">"
                + content + "</svg>";
    }

    /** Returns the PDF as text: the dictionaries of the PDF are not compressed, only the streams. */
    private static String raw(byte[] pdf) {
        return new String(pdf, ISO_8859_1);
    }

    private static int count(String text, String part) {
        return (int) Pattern.compile(Pattern.quote(part)).matcher(text).results().count();
    }

    @Test
    void linearGradientIsAnAxialShading() throws Exception {
        byte[] pdf = render(svg("""
                <defs><linearGradient id="g">
                  <stop offset="0" stop-color="red"/><stop offset="0.5" stop-color="lime"/>
                  <stop offset="1" stop-color="blue"/>
                </linearGradient></defs>
                <rect x="10" y="10" width="100" height="50" fill="url(#g)"/>"""));

        String content = forms(pdf).getFirst();
        assertThat(content).contains(" sh").contains(CLIP).doesNotContain("\nf\n");
        assertThat(raw(pdf)).contains("/ShadingType 2").contains("/FunctionType 3").contains("/Bounds[0.5]");
    }

    @Test
    void radialGradientIsARadialShading() throws Exception {
        byte[] pdf = render(svg("""
                <radialGradient id="g" fx="0.3" fy="0.3">
                  <stop offset="0" stop-color="white"/><stop offset="1" stop-color="green"/>
                </radialGradient>
                <circle cx="50" cy="50" r="40" fill="url(#g)"/>"""));

        assertThat(forms(pdf).getFirst()).contains(" sh");
        assertThat(raw(pdf)).contains("/ShadingType 3").contains("/FunctionType 2");
    }

    @Test
    void gradientInheritsStopsThroughHref() throws Exception {
        byte[] pdf = render(svg("""
                <linearGradient id="base"><stop offset="0" stop-color="red"/><stop offset="1" stop-color="blue"/>
                </linearGradient>
                <linearGradient id="g" href="#base" x2="0" y2="1"/>
                <rect width="100" height="50" fill="url(#g)"/>"""));

        assertThat(forms(pdf).getFirst()).contains(" sh");
        assertThat(raw(pdf)).contains("/ShadingType 2");
    }

    @Test
    void gradientWithoutStopsPaintsNothing() throws Exception {
        byte[] pdf = render(svg("""
                <linearGradient id="g"/>
                <rect width="100" height="50" fill="url(#g)"/>"""));

        assertThat(forms(pdf).getFirst()).doesNotContain(" sh").doesNotContain("re\nf");
        assertThat(raw(pdf)).doesNotContain("/ShadingType");
    }

    @Test
    void clipPathClipsTheElement() throws Exception {
        String content = forms(render(svg("""
                <clipPath id="c"><polygon points="100,10 40,90 160,90"/></clipPath>
                <rect width="200" height="100" fill="red" clip-path="url(#c)"/>"""))).getFirst();

        int clip = content.indexOf("100 10 m");
        assertThat(clip).isPositive();
        assertThat(content.indexOf(CLIP, clip)).isGreaterThan(clip);
        assertThat(content.indexOf(RED)).isGreaterThan(content.indexOf(CLIP, clip));
    }

    @Test
    void clipPathWithTransformedShapesIsTransformed() throws Exception {
        String content = forms(render(svg("""
                <clipPath id="c" transform="translate(10 0)">
                  <rect width="20" height="20" transform="translate(5 5)"/>
                </clipPath>
                <rect width="200" height="100" fill="red" clip-path="url(#c)"/>"""))).getFirst();

        assertThat(content).contains("15 5 m").contains("35 25 l");
    }

    @Test
    void emptyClipPathHidesTheElement() throws Exception {
        String content = forms(render(svg("""
                <clipPath id="c"/>
                <rect width="200" height="100" fill="red" clip-path="url(#c)"/>"""))).getFirst();

        assertThat(content).doesNotContain(RED);
    }

    @Test
    void maskIsALuminositySoftMask() throws Exception {
        byte[] pdf = render(svg("""
                <mask id="m"><rect width="200" height="100" fill="white"/></mask>
                <rect width="200" height="100" fill="red" mask="url(#m)"/>"""));

        assertThat(raw(pdf)).contains("/SMask").contains("/Luminosity").contains("/Transparency");
        assertThat(forms(pdf)).anySatisfy(form -> assertThat(form).contains(RED).contains("gs"));
    }

    @Test
    void markersArePaintedAtEveryVertex() throws Exception {
        String content = forms(render(svg("""
                <marker id="dot" markerWidth="4" markerHeight="4" refX="2" refY="2">
                  <circle cx="2" cy="2" r="2" fill="red"/>
                </marker>
                <polyline points="10,10 50,50 90,10 130,50" fill="none" stroke="black"
                          marker-start="url(#dot)" marker-mid="url(#dot)" marker-end="url(#dot)"/>"""))).getFirst();

        assertThat(count(content, RED)).isEqualTo(4);
    }

    @Test
    void markerShorthandInStyleSetsAllMarkers() throws Exception {
        String content = forms(render(svg("""
                <marker id="dot" markerWidth="4" markerHeight="4"><rect width="2" height="2" fill="red"/></marker>
                <path d="M10 10 L50 50 L90 10" fill="none" stroke="black" style="marker: url(#dot)"/>"""))).getFirst();

        assertThat(count(content, RED)).isEqualTo(3);
    }

    @Test
    void markerThatContainsItselfEnds() throws Exception {
        String content = forms(render(svg("""
                <marker id="m" markerWidth="10" markerHeight="10">
                  <path d="M0 0 L5 5 L10 0" stroke="red" marker-mid="url(#m)" marker-end="url(#m)"/>
                </marker>
                <path d="M10 10 L50 50 L90 10" stroke="black" marker-mid="url(#m)"/>"""))).getFirst();

        assertThat(content).contains("50 50 l");
    }
}
