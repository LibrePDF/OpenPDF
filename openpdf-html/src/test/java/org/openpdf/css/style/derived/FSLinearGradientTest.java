package org.openpdf.css.style.derived;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.layout.LayoutContext;
import org.openpdf.pdf.ITextFontContext;
import org.openpdf.pdf.ITextRenderer;
import org.openpdf.render.Box;
import org.w3c.dom.Element;

class FSLinearGradientTest {

    private static List<FSLinearGradient.StopValue> stops(String gradient) {
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString("<html><body><div style='width: 100px; height: 10px; background-image: "
                + gradient + "'></div></body></html>");
        renderer.layout();
        Element div = (Element) renderer.getDocument().getElementsByTagName("div").item(0);
        Box box = renderer.getRootBox().getElementBoxes(div).getFirst();
        LayoutContext context = renderer.getSharedContext().newLayoutContextInstance(new ITextFontContext());
        return box.getStyle().getLinearGradient(context, 100, 10).getStopPoints();
    }

    @Test
    void stopsWithoutAPositionAreSpacedEvenlyBetweenTheirNeighbours() {
        List<FSLinearGradient.StopValue> stops = stops("linear-gradient(to right, red 0%, green 20%, blue, black 80%)");

        assertThat(stops).hasSize(4);
        float start = stops.get(1).getDotsValue();
        float end = stops.get(3).getDotsValue();
        assertThat(stops.get(2).getDotsValue()).isCloseTo((start + end) / 2, within(0.01f));
    }

    @Test
    void severalStopsWithoutAPosition() {
        List<FSLinearGradient.StopValue> stops = stops("linear-gradient(to right, red, green 40%, blue, white, black)");

        float green = stops.get(1).getDotsValue();
        float black = stops.get(4).getDotsValue();
        float step = (black - green) / 3;
        assertThat(stops.get(0).getDotsValue()).isZero();
        assertThat(stops.get(2).getDotsValue()).isCloseTo(green + step, within(0.01f));
        assertThat(stops.get(3).getDotsValue()).isCloseTo(green + 2 * step, within(0.01f));
    }
}
