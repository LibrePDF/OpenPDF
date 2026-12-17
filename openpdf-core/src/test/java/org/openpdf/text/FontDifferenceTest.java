package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.pdf.BaseFont;

class FontDifferenceTest {

    @ParameterizedTest
    @CsvSource({
            "Courier-Bold, 1, 2, 3",
            "Courier-Bold, 1, 4, 5",
            "Helvetica-Oblique, 2, 1, 3",
            "Times-BoldItalic, 3, 8, 11"
    })
    void paragraphShouldRetainIntrinsicStylesWhenAddingChunkStyles(String name, int initialStyle,
            int additionalStyle, int expectedStyle) {
        Font font = new FontFactoryImp().getFont(name, 12, initialStyle);
        Paragraph paragraph = new Paragraph();
        paragraph.setFont(font);

        paragraph.add(new Chunk("text", new Font(Font.UNDEFINED, Font.UNDEFINED, additionalStyle)));

        Font combined = ((Chunk) paragraph.getChunks().getFirst()).getFont();
        assertThat(combined.getCombinedStyle()).isEqualTo(expectedStyle);
    }

    @Test
    void changingFamilyShouldRetainInheritedBoldStyle() {
        Font font = new FontFactoryImp().getFont("Courier-Bold", 12, Font.BOLD);

        Font combined = font.difference(new Font(Font.TIMES_ROMAN, Font.UNDEFINED, Font.ITALIC));

        assertThat(combined.getCalculatedBaseFont(false).getPostscriptFontName()).isEqualTo("Times-BoldItalic");
    }

    @ParameterizedTest
    @CsvSource({"Helvetica, 3", "Helvetica-Bold, 2"})
    void changingBaseFontShouldRetainInheritedStyleWithoutDuplicatingIt(String name,
            int expectedSyntheticStyle) throws Exception {
        Font font = new FontFactoryImp().getFont("Courier-Bold", 12, Font.BOLD);
        BaseFont baseFont = BaseFont.createFont(name, BaseFont.WINANSI, false);

        Font combined = font.difference(new Font(baseFont, Font.UNDEFINED, Font.ITALIC));

        assertThat(combined.getBaseFont()).isSameAs(baseFont);
        assertThat(combined.getCombinedStyle()).isEqualTo(Font.BOLDITALIC);
        assertThat(combined.getCalculatedStyle()).isEqualTo(expectedSyntheticStyle);
    }
}
