package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.ListItem;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * On a page with room for only one line, the end of the page is reached while the page doesn't have any other content.
 */
class PdfDocumentShortPageTest {

    private static final Rectangle LABEL = new Rectangle(200, 80);
    private static final Font LARGE = new Font(Font.HELVETICA, 24);

    private static List<String> textOfPages(Rectangle pageSize, Element... elements) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(pageSize, 5, 5, 5, 5);
        PdfWriter.getInstance(document, output);
        document.open();
        for (Element element : elements) {
            document.add(element);
        }
        document.close();

        List<String> texts = new ArrayList<>();
        try (PdfReader reader = new PdfReader(output.toByteArray())) {
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                texts.add(new PdfTextExtractor(reader).getTextFromPage(page).trim());
            }
        }
        return texts;
    }

    @Test
    void wrappedLinesContinueOnTheNextPages() throws Exception {
        assertThat(textOfPages(LABEL, new Paragraph("Fragile glass handle with care this side up", LARGE)))
                .containsExactly("Fragile glass", "handle with care", "this side up");
    }

    @Test
    void linesOfAListItemContinueOnTheNextPages() throws Exception {
        org.openpdf.text.List list = new org.openpdf.text.List();
        list.add(new ListItem("one\ntwo", LARGE));

        assertThat(textOfPages(LABEL, list)).containsExactly("- one", "two");
    }

    @Test
    void linesOfVeryLargeTextContinueOnTheNextPages() throws Exception {
        assertThat(textOfPages(PageSize.A4, new Paragraph("A\nB\nC", new Font(Font.HELVETICA, 300))))
                .containsExactly("A", "B", "C");
    }

    @Test
    void lineBreakAfterTheLastLineDoesNotAddAPage() throws Exception {
        assertThat(textOfPages(LABEL, new Paragraph("one\n", LARGE), new Paragraph("two\n", LARGE)))
                .containsExactly("one", "two");
    }

    @Test
    void lineOfAPageEventDoesNotStartPagesWithoutEnd() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(LABEL, 5, 5, 5, 5);
        PdfWriter writer = PdfWriter.getInstance(document, output);
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override
            public void onStartPage(PdfWriter writer, Document document) {
                document.add(new Paragraph("title\n", LARGE));
            }
        });
        document.open();
        document.add(new Paragraph("body"));
        document.close();

        try (PdfReader reader = new PdfReader(output.toByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("body");
        }
    }
}
