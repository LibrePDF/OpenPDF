package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chapter;
import org.openpdf.text.Document;
import org.openpdf.text.HeaderFooter;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class PdfDocumentPageNumberTest {

    @Test
    void newPageOnAnEmptyPageDoesNotCountThePageAgain() throws Exception {
        List<String> pages = textOfPages(document -> {
            document.newPage();
            document.add(new Paragraph("one"));
            document.newPage();
            document.newPage();
            document.add(new Paragraph("two"));
        });

        assertThat(pages).hasSize(2);
        assertThat(pages.get(0)).contains("page 1.", "one", "event 1.");
        assertThat(pages.get(1)).contains("page 2.", "two", "event 2.");
    }

    @Test
    void chaptersHaveConsecutivePageNumbers() throws Exception {
        List<String> pages = textOfPages(document -> {
            for (int number = 1; number <= 3; number++) {
                Chapter chapter = new Chapter(new Paragraph("chapter"), number);
                chapter.add(new Paragraph("text"));
                document.add(chapter);
            }
        });

        assertThat(pages).hasSize(3);
        assertThat(pages.get(0)).contains("page 1.", "event 1.");
        assertThat(pages.get(1)).contains("page 2.", "event 2.");
        assertThat(pages.get(2)).contains("page 3.", "event 3.");
    }

    @Test
    void newPageSizeOnAnEmptyPageKeepsThePageNumber() throws Exception {
        List<String> pages = textOfPages(document -> {
            document.setPageSize(PageSize.A5);
            document.newPage();
            document.add(new Paragraph("one"));
        });

        assertThat(pages).hasSize(1);
        assertThat(pages.get(0)).contains("page 1.", "event 1.");
    }

    @Test
    void pageCountThatIsSetOnAnEmptyPageAppliesToThatPage() throws Exception {
        List<String> pages = textOfPages(document -> {
            document.add(new Paragraph("title"));
            document.newPage();
            document.resetPageCount();
            document.newPage();
            document.add(new Paragraph("one"));
            document.newPage();
            document.add(new Paragraph("two"));
        });

        assertThat(pages).hasSize(3);
        assertThat(pages.get(1)).contains("page 1.", "one");
        assertThat(pages.get(2)).contains("page 2.", "two");
    }

    @Test
    void pageCountThatIsTheNumberOfTheEmptyPageAppliesToo() throws Exception {
        List<String> pages = textOfPages(document -> {
            document.add(new Paragraph("title"));
            document.newPage();
            document.setPageCount(2);
            document.newPage();
            document.add(new Paragraph("one"));
        });

        assertThat(pages).hasSize(2);
        assertThat(pages.get(1)).contains("page 3.", "one", "event 3.");
    }

    @Test
    void newPageOnAnEmptyPageKeepsTheSideOfMirroredMargins() throws Exception {
        List<Float> leftMargins = new ArrayList<>();
        Document document = new Document(PageSize.A4, 100, 20, 50, 50);
        PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
        document.setMarginMirroring(true);
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override
            public void onEndPage(PdfWriter writer, Document document) {
                leftMargins.add(document.left());
            }
        });
        document.open();
        document.newPage();
        document.add(new Paragraph("one"));
        document.newPage();
        document.add(new Paragraph("two"));
        document.close();

        assertThat(leftMargins).containsExactly(100f, 20f);
    }

    private interface Content {

        void addTo(Document document) throws Exception;
    }

    /**
     * Returns the text of the pages of a document with the page number in the footer and from a page event.
     */
    private static List<String> textOfPages(Content content) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4);
        PdfWriter writer = PdfWriter.getInstance(document, output);
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override
            public void onEndPage(PdfWriter writer, Document document) {
                ColumnText.showTextAligned(writer.getDirectContent(), PdfContentByte.ALIGN_LEFT,
                        new Phrase("event " + writer.getPageNumber() + "."), 100, 800, 0);
            }
        });
        document.setFooter(new HeaderFooter(new Phrase("page "), new Phrase(".")));
        document.open();
        content.addTo(document);
        document.close();

        List<String> pages = new ArrayList<>();
        try (PdfReader reader = new PdfReader(output.toByteArray())) {
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                pages.add(new PdfTextExtractor(reader).getTextFromPage(page));
            }
        }
        return pages;
    }
}
