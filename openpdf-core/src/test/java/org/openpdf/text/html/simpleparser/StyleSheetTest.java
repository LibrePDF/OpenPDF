package org.openpdf.text.html.simpleparser;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.io.StringReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Element;

class StyleSheetTest {

    @Test
    void classStyleHasPrecedenceOverTagStyle() {
        StyleSheet styleSheet = new StyleSheet();
        styleSheet.loadTagStyle("p", "color", "#000000");
        styleSheet.loadTagStyle("p", "size", "12");
        styleSheet.loadStyle("white-text", "color", "#ffffff");
        Map<String, String> props = new HashMap<>();
        props.put("class", "white-text");

        styleSheet.applyStyle("p", props);

        assertThat(props).containsOnly(Map.entry("color", "#ffffff"), Map.entry("size", "12"));
    }

    @Test
    void attributeHasPrecedenceOverClassStyleAndTagStyle() {
        StyleSheet styleSheet = new StyleSheet();
        styleSheet.loadTagStyle("p", "color", "#000000");
        styleSheet.loadTagStyle("p", "align", "left");
        styleSheet.loadStyle("white-text", "color", "#ffffff");
        styleSheet.loadStyle("white-text", "align", "center");
        Map<String, String> props = new HashMap<>();
        props.put("class", "white-text");
        props.put("color", "#ff0000");

        styleSheet.applyStyle("p", props);

        assertThat(props).containsOnly(Map.entry("color", "#ff0000"), Map.entry("align", "center"));
    }

    @Test
    void classWithoutStylesIsKept() {
        StyleSheet styleSheet = new StyleSheet();
        styleSheet.loadTagStyle("p", "color", "#000000");
        Map<String, String> props = new HashMap<>();
        props.put("class", "unknown");

        styleSheet.applyStyle("P", props);

        assertThat(props).containsOnly(Map.entry("class", "unknown"), Map.entry("color", "#000000"));
    }

    @Test
    void htmlWorkerUsesTheColorOfTheClass() throws Exception {
        StyleSheet styleSheet = new StyleSheet();
        styleSheet.loadTagStyle("p", "color", "#000000");
        styleSheet.loadStyle("white-text", "color", "#ffffff");

        List<Element> elements = HTMLWorker.parseToList(
                new StringReader("<p class=\"white-text\">My text</p><p>Other text</p>"), styleSheet, new HashMap<>());

        assertThat(colorsOfChunks(elements.get(0))).containsOnly(Color.WHITE);
        assertThat(colorsOfChunks(elements.get(1))).containsOnly(Color.BLACK);
    }

    private static List<Color> colorsOfChunks(Element element) {
        return element.getChunks().stream().map(Chunk.class::cast).map(chunk -> chunk.getFont().getColor()).toList();
    }
}
