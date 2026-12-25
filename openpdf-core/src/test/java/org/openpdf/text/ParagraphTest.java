package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.draw.LineSeparator;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class ParagraphTest {

    @Test
    void testParagraphInParagraphAlign() {
        // given
        Paragraph outer = new Paragraph("Outer\n");
        outer.setAlignment(Element.ALIGN_LEFT);
        Paragraph inner = new Paragraph("Inner");
        inner.setAlignment(Element.ALIGN_RIGHT);
        // when
        outer.add(inner);
        // then
        assertThat(outer.alignment).isEqualTo(Element.ALIGN_LEFT);
    }

    @Test
    void copyOfParagraphIsKeptTogether() {
        Paragraph paragraph = new Paragraph("text");
        assertThat(new Paragraph(paragraph).getKeepTogether()).isFalse();
        assertThat(new ListItem(paragraph).getKeepTogether()).isFalse();

        paragraph.setKeepTogether(true);

        assertThat(new Paragraph(paragraph).getKeepTogether()).isTrue();
        assertThat(new ListItem(paragraph).getKeepTogether()).isTrue();
    }

    @Test
    void multipliedLeadingUsesTheFontSizeThatTheTextStartsWith() {
        Paragraph paragraph = new Paragraph();
        paragraph.setMultipliedLeading(1.5f);
        assertThat(paragraph.getTotalLeading()).isEqualTo(18f);

        paragraph.add(new Chunk(new LineSeparator()));
        paragraph.add(new Chunk("\n", new Font(Font.HELVETICA, 8)));
        assertThat(paragraph.getTotalLeading()).isEqualTo(18f);

        paragraph.add(new Phrase("text", new Font(Font.HELVETICA, 40)));
        paragraph.add(new Chunk("small", new Font(Font.HELVETICA, 8)));
        assertThat(paragraph.getTotalLeading()).isEqualTo(60f);

        paragraph.setLeading(5, 1.5f);
        assertThat(paragraph.getTotalLeading()).isEqualTo(65f);

        paragraph.setLeading(20);
        assertThat(paragraph.getTotalLeading()).isEqualTo(20f);
    }

    @Test
    void textWithoutAFontSizeCountsAsDefaultSize() {
        Paragraph paragraph = new Paragraph("text");
        paragraph.setMultipliedLeading(1.5f);
        paragraph.add(new Chunk("small", new Font(Font.HELVETICA, 6)));
        paragraph.add(new Chunk("large", new Font(Font.HELVETICA, 40)));

        assertThat(paragraph.getTotalLeading()).isEqualTo(18f);
    }

    @Test
    void multipliedLeadingUsesTheFontOfTheParagraphIfItHasASize() {
        Paragraph paragraph = new Paragraph("", new Font(Font.HELVETICA, 10));
        paragraph.setMultipliedLeading(1.5f);
        paragraph.add(new Chunk("large", new Font(Font.HELVETICA, 40)));

        assertThat(paragraph.getTotalLeading()).isEqualTo(15f);
    }

    @Test
    void copyOfParagraphIsNotSplitAtTheEndOfThePage() throws Exception {
        Paragraph paragraph = new Paragraph("first\nsecond\nthird\nfourth");
        paragraph.setKeepTogether(true);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(new Rectangle(200, 200), 20, 20, 20, 20);
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("filler\nfiller\nfiller\nfiller\nfiller\nfiller"));
        document.add(new Paragraph(paragraph));
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            assertThat(extractor.getTextFromPage(1)).contains("filler").doesNotContain("first");
            assertThat(extractor.getTextFromPage(2)).contains("first", "second", "third", "fourth");
        }
    }

}
