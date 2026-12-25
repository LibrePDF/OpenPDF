package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class MarkedSectionTest {

    @Test
    void setChapterNumberChangesTheNumberOfMarkedSections() {
        Chapter chapter = new Chapter("Chapter", 1);
        MarkedSection section = addMarkedSection(chapter.addMarkedSection(), "Section");
        MarkedSection subsection = addMarkedSection(section.addSection(), "Subsection");

        chapter.setChapterNumber(3);

        assertThat(getTitle(section)).isEqualTo("3.1. Section");
        assertThat(getTitle(subsection)).isEqualTo("3.1.1. Subsection");
    }

    @Test
    void markedSectionsOfAnAutomaticallyNumberedChapterHaveItsNumber() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, out);
        document.open();
        for (int i = 0; i < 2; i++) {
            ChapterAutoNumber chapter = new ChapterAutoNumber("Chapter");
            chapter.addSection("Plain").add(new Paragraph("text"));
            addMarkedSection(chapter.addMarkedSection(), "Marked").add(new Paragraph("text"));
            document.add(chapter);
        }
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            assertThat(extractor.getTextFromPage(1)).contains("1. Chapter", "1.1. Plain", "1.2. Marked");
            assertThat(extractor.getTextFromPage(2)).contains("2. Chapter", "2.1. Plain", "2.2. Marked");
        }
    }

    private static MarkedSection addMarkedSection(MarkedSection section, String title) {
        section.setTitle(new MarkedObject(new Paragraph(title)));
        return section;
    }

    private static String getTitle(MarkedSection section) {
        return ((Paragraph) section.getTitle().element).getContent();
    }
}
