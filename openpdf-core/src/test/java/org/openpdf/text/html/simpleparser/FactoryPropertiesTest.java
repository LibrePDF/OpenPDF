package org.openpdf.text.html.simpleparser;

import java.io.StringReader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Element;
import org.openpdf.text.Paragraph;

/**
 * @author Serhiy Yakovyn
 */
class FactoryPropertiesTest {

    @Test
    void shouldCreateRelativeLeadingForLineHeightNUmber() {
        // given
        final Map<String, String> h = new HashMap<>();
        final String style = "line-height:1.4";
        h.put("style", style);
        final ChainedProperties cprops = new ChainedProperties();
        // when
        FactoryProperties.insertStyle(h, cprops);
        // then
        Assertions.assertThat(h.get("leading")).isEqualTo("0,1.4");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            line-height: 150%                    | 18.0,0
            line-height: 1.5em                   | 18.0,0
            line-height: 1.5                     | 0,1.5
            line-height: .5in                    | 36.0,0
            line-height: normal                  | 0,1.5
            line-height: 0                       | 0.0,0
            font-size: 20pt; line-height: 150%   | 30.0,0
            font-size: 20pt; line-height: 1.5em  | 30.0,0
            font-size: 200%; line-height: 150%   | 36.0,0
            line-height: inherit                 |
            line-height: small                   |
            line-height: -1                      |
            """)
    void lineHeightShouldBecomeTheLeading(String style, String leading) {
        Map<String, String> h = new HashMap<>();
        h.put("style", style);

        FactoryProperties.insertStyle(h, new ChainedProperties());

        Assertions.assertThat(h.get("leading")).isEqualTo(leading);
    }

    /**
     * The order in which the properties are read is not the one in the style, so there is one of each kind.
     */
    @ParameterizedTest
    @ValueSource(strings = {"120%", "normal", "1.2", "14pt"})
    void lineHeightShouldNotHideTheOtherProperties(String lineHeight) {
        Map<String, String> h = new HashMap<>();
        h.put("style", "line-height: " + lineHeight + "; color: red; background-color: yellow; text-align: center; "
                + "font-size: 20pt; font-family: Times-Roman; font-weight: bold; font-style: italic; "
                + "text-decoration: underline; padding-left: 10pt");

        FactoryProperties.insertStyle(h, new ChainedProperties());

        Assertions.assertThat(h).containsKeys("leading", "b", "i", "u")
                .containsEntry("color", "red")
                .containsEntry("background-color", "yellow")
                .containsEntry("align", "center")
                .containsEntry("size", "20.0pt")
                .containsEntry("face", "Times-Roman")
                .containsEntry("indent", "10.0");
    }

    /**
     * The font size of an element can come from its tag, an attribute, a style sheet or its parent.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            <p style='line-height: 150%'>text</p>                                          | 18
            <h1 style='line-height: 150%'>text</h1>                                        | 36
            <h1 style='line-height: 1.5em; font-size: 20pt'>text</h1>                      | 30
            <font size='6' style='line-height: 150%'>text</font>                           | 36
            <font size='+2' style='line-height: 150%'>text</font>                          | 27
            <p class='large' style='line-height: 150%'>text</p>                            | 45
            <div style='font-size: 20pt'><p style='line-height: 150%'>text</p></div>       | 30
            <div style='font-size: 20pt; line-height: 150%'><p>text</p></div>              | 30
            <div style='line-height: 20pt'><p style='line-height: inherit'>text</p></div>  | 20
            """)
    void relativeLineHeightShouldUseTheFontSizeOfTheElement(String html, float leading) throws Exception {
        StyleSheet styleSheet = new StyleSheet();
        styleSheet.loadStyle("large", "size", "30pt");

        List<Element> elements = HTMLWorker.parseToList(new StringReader(html), styleSheet);

        Assertions.assertThat(((Paragraph) elements.get(0)).getTotalLeading()).isEqualTo(leading);
    }

    @Test
    void styleWithoutALengthShouldNotReadTheFontSizeOfTheParent() throws Exception {
        List<Element> elements = HTMLWorker.parseToList(
                new StringReader("<font size='1.2.3pt'><p style='color: red'>text</p></font>"), null);

        Assertions.assertThat(elements).hasSize(1);
    }
}
