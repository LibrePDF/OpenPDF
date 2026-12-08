package org.openpdf.svg;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class PathDataTest {

    /** Records the segments as text, with coordinates rounded to two decimals. */
    private static final class Recorder implements PathSink {
        final List<String> segments = new ArrayList<>();

        @Override
        public void moveTo(double x, double y) {
            segments.add("M " + n(x) + " " + n(y));
        }

        @Override
        public void lineTo(double x, double y) {
            segments.add("L " + n(x) + " " + n(y));
        }

        @Override
        public void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
            segments.add("C " + n(x1) + " " + n(y1) + " " + n(x2) + " " + n(y2) + " " + n(x3) + " " + n(y3));
        }

        @Override
        public void closePath() {
            segments.add("Z");
        }

        private static String n(double value) {
            String s = String.format(Locale.ROOT, "%.2f", value);
            return s.equals("-0.00") ? "0.00" : s;
        }
    }

    private static List<String> draw(String data) {
        Recorder recorder = new Recorder();
        int count = PathData.draw(data, recorder);
        assertThat(count).isEqualTo(recorder.segments.size());
        return recorder.segments;
    }

    @Test
    void absoluteAndRelativeLines() {
        assertThat(draw("M10 20 L30 40 l5 5 H0 v10 h3 V1 Z")).containsExactly(
                "M 10.00 20.00", "L 30.00 40.00", "L 35.00 45.00", "L 0.00 45.00", "L 0.00 55.00",
                "L 3.00 55.00", "L 3.00 1.00", "Z");
    }

    @Test
    void numbersAfterMoveAreLines() {
        assertThat(draw("m1 1 2 2 3 3")).containsExactly("M 1.00 1.00", "L 3.00 3.00", "L 6.00 6.00");
    }

    @Test
    void compactNumbers() {
        assertThat(draw("M1-2.5.5.5L1e1,2E-1")).containsExactly("M 1.00 -2.50", "L 0.50 0.50", "L 10.00 0.20");
    }

    @Test
    void relativeMoveAfterCloseStartsAtTheSubpathStart() {
        assertThat(draw("M10 10 l5 0 z m1 1")).containsExactly(
                "M 10.00 10.00", "L 15.00 10.00", "Z", "M 11.00 11.00");
    }

    @Test
    void smoothCubicReflectsTheControlPoint() {
        assertThat(draw("M0 0 C0 10 10 10 10 0 S20 -10 20 0")).containsExactly(
                "M 0.00 0.00", "C 0.00 10.00 10.00 10.00 10.00 0.00", "C 10.00 -10.00 20.00 -10.00 20.00 0.00");
    }

    @Test
    void quadraticCurvesBecomeCubicCurves() {
        assertThat(draw("M0 0 Q15 30 30 0 T60 0")).containsExactly(
                "M 0.00 0.00", "C 10.00 20.00 20.00 20.00 30.00 0.00", "C 40.00 -20.00 50.00 -20.00 60.00 0.00");
    }

    @Test
    void halfCircleArcIsTwoCurvesEndingAtTheEndPoint() {
        List<String> segments = draw("M0 0 A10 10 0 0 1 20 0");
        assertThat(segments).hasSize(3);
        assertThat(segments.get(2)).endsWith("20.00 0.00");
        assertThat(segments.get(1)).endsWith("10.00 -10.00");
    }

    @Test
    void arcFlagsNeedNoSeparators() {
        assertThat(draw("M0 0a10 10 0 1020 0")).hasSize(3).last().asString().endsWith("20.00 0.00");
    }

    @Test
    void tooSmallArcRadiiAreScaledUp() {
        List<String> segments = draw("M0 0 A1 1 0 0 1 20 0");
        assertThat(segments.getLast()).endsWith("20.00 0.00");
        assertThat(segments.get(1)).endsWith("10.00 -10.00");
    }

    @Test
    void arcWithZeroRadiusIsALine() {
        assertThat(draw("M0 0 A0 5 0 0 1 20 0")).containsExactly("M 0.00 0.00", "L 20.00 0.00");
    }

    @Test
    void pathIsDrawnUpToTheFirstError() {
        assertThat(draw("M0 0 L10 10 L20 x L30 30")).containsExactly("M 0.00 0.00", "L 10.00 10.00");
        assertThat(draw("M0 0 L10")).containsExactly("M 0.00 0.00");
        assertThat(draw("M0 0 Z 5 5")).containsExactly("M 0.00 0.00", "Z");
    }

    @Test
    void pathMustStartWithAMove() {
        assertThat(draw("L10 10 20 20")).isEmpty();
        assertThat(draw("")).isEmpty();
        assertThat(draw("  ")).isEmpty();
    }

    @Test
    void longRandomInputEnds() {
        StringBuilder data = new StringBuilder("M0 0");
        String pieces = "MLHVCSQTAZmlhvcsqtaz0123456789.-e, ";
        java.util.Random random = new java.util.Random(1);
        for (int i = 0; i < 200_000; i++) {
            data.append(pieces.charAt(random.nextInt(pieces.length())));
        }
        assertThat(PathData.draw(data.toString(), new Recorder())).isPositive();
    }
}
