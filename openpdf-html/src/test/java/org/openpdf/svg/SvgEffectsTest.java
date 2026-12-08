package org.openpdf.svg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;

class SvgEffectsTest {

    private static final int[] RED = {255, 0, 0};
    private static final int[] BLUE = {0, 0, 255};

    @Test
    void twoStopsAtTheEndsAreOneInterpolation() {
        PdfDictionary function = SvgShading.function(new double[] {0, 1}, new int[][] {RED, BLUE});

        assertThat(function.getAsNumber(PdfName.FUNCTIONTYPE).intValue()).isEqualTo(2);
        assertThat(function.getAsArray(PdfName.C0).toString()).isEqualTo("[1, 0, 0]");
        assertThat(function.getAsArray(PdfName.C1).toString()).isEqualTo("[0, 0, 1]");
    }

    @Test
    void stopsInsideTheRangeAreExtendedToTheEnds() {
        PdfDictionary function = SvgShading.function(new double[] {0.25, 0.75}, new int[][] {RED, BLUE});

        assertThat(function.getAsNumber(PdfName.FUNCTIONTYPE).intValue()).isEqualTo(3);
        assertThat(function.getAsArray(PdfName.FUNCTIONS).size()).isEqualTo(3);
        assertThat(function.getAsArray(PdfName.BOUNDS).toString()).isEqualTo("[0.25, 0.75]");
        PdfArray functions = function.getAsArray(PdfName.FUNCTIONS);
        assertThat(functions.getAsDict(0).getAsArray(PdfName.C1).toString()).isEqualTo("[1, 0, 0]");
        assertThat(functions.getAsDict(2).getAsArray(PdfName.C0).toString()).isEqualTo("[0, 0, 1]");
    }

    @Test
    void oneStopIsOneColor() {
        PdfDictionary function = SvgShading.function(new double[] {0.5}, new int[][] {RED});

        assertThat(function.getAsArray(PdfName.C0).toString()).isEqualTo(function.getAsArray(PdfName.C1).toString());
        assertThat(function.getAsNumber(PdfName.N)).isEqualTo(new PdfNumber(1));
    }

    @Test
    void verticesHaveTheDirectionsOfThePath() {
        VertexSink sink = new VertexSink();
        PathData.draw("M0 0 L10 0 L10 10", sink);

        List<VertexSink.Vertex> vertices = sink.vertices();
        assertThat(vertices).hasSize(3);
        assertThat(vertices.get(0).outAngle()).isCloseTo(0, within(1e-9));
        assertThat(vertices.get(0).inAngle()).isCloseTo(0, within(1e-9));
        assertThat(vertices.get(1).bisector()).isCloseTo(Math.PI / 4, within(1e-9));
        assertThat(vertices.get(2).inAngle()).isCloseTo(Math.PI / 2, within(1e-9));
    }

    @Test
    void curveVerticesUseTheControlPoints() {
        VertexSink sink = new VertexSink();
        PathData.draw("M0 0 C0 10 10 10 10 0", sink);

        List<VertexSink.Vertex> vertices = sink.vertices();
        assertThat(vertices.get(0).outAngle()).isCloseTo(Math.PI / 2, within(1e-9));
        assertThat(vertices.get(1).inAngle()).isCloseTo(-Math.PI / 2, within(1e-9));
    }

    @Test
    void closedPathEndsAtItsStart() {
        VertexSink sink = new VertexSink();
        PathData.draw("M0 0 L10 0 L10 10 Z", sink);

        List<VertexSink.Vertex> vertices = sink.vertices();
        assertThat(vertices).hasSize(4);
        assertThat(vertices.getLast().x()).isZero();
        assertThat(vertices.getLast().y()).isZero();
    }

    @Test
    void markerOrientation() {
        VertexSink.Vertex vertex = new VertexSink.Vertex(0, 0, 0, Math.PI / 2);

        assertThat(SvgPainter.orientation("auto", vertex, false)).isCloseTo(Math.PI / 4, within(1e-9));
        assertThat(SvgPainter.orientation("auto-start-reverse", vertex, true))
                .isCloseTo(Math.PI / 4 + Math.PI, within(1e-9));
        assertThat(SvgPainter.orientation("auto-start-reverse", vertex, false)).isCloseTo(Math.PI / 4, within(1e-9));
        assertThat(SvgPainter.orientation("90", vertex, false)).isCloseTo(Math.PI / 2, within(1e-9));
        assertThat(SvgPainter.orientation("45deg", vertex, false)).isCloseTo(Math.PI / 4, within(1e-9));
        assertThat(SvgPainter.orientation("NaN", vertex, false)).isZero();
        assertThat(SvgPainter.orientation("junk", vertex, false)).isZero();
        assertThat(SvgPainter.orientation(null, vertex, false)).isZero();
    }

    @Test
    void boundsIncludeAllPoints() {
        BoundsSink bounds = new BoundsSink();
        assertThat(bounds.box()).isNull();

        PathData.draw("M10 20 L30 5 L-5 40", bounds);

        assertThat(bounds.box()).containsExactly(-5, 5, 35, 35);
    }

    @Test
    void transformingSinkTransformsEveryPoint() {
        BoundsSink bounds = new BoundsSink();
        PathData.draw("M0 0 L10 10", new TransformingSink(bounds, new double[] {2, 0, 0, 3, 5, 7}));

        assertThat(bounds.box()).containsExactly(5, 7, 20, 30);
    }

    @Test
    void urlReferences() {
        assertThat(SvgStyle.urlId("url(#a)")).isEqualTo("a");
        assertThat(SvgStyle.urlId("url( '#b' ) red")).isEqualTo("b");
        assertThat(SvgStyle.urlId("url(other.svg#c)")).isNull();
        assertThat(SvgStyle.urlId("url(#)")).isNull();
        assertThat(SvgStyle.urlId("url(#d")).isNull();
        assertThat(SvgStyle.urlId("none")).isNull();
        assertThat(SvgStyle.urlId(null)).isNull();
    }
}
