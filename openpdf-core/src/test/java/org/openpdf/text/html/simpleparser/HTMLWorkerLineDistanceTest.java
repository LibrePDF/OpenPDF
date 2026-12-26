package org.openpdf.text.html.simpleparser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;

class HTMLWorkerLineDistanceTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "<h1>first<br/>second</h1> | 36",
            "<h1><b>first<br/>second</b></h1> | 36",
            "<h1><a href='x'>first<br/>second</a></h1> | 36",
            "<p style='font-size: 40pt'>first<br/>second</p> | 60",
            "<p style='font-size: 8pt'>first<br/>second</p> | 12",
            "<p><span style='font-size: 40pt'>first<br/>second</span></p> | 60",
            "<ul style='font-size: 30pt'><li>first<br/>second</li></ul> | 45",
            "<ul><li style='font-size: 30pt'>first<br/>second</li></ul> | 45",
            "<ul><li><span style='font-size: 30pt'>first<br/>second</span></li></ul> | 45",
            "<ul style='font-size: 30pt'><li><br/>first<br/>second</li></ul> | 45",
            // not changed by the font size
            "<p>first<br/>second</p> | 18",
            "<p style='font-size: 30pt; line-height: 200%'>first<br/>second</p> | 60",
            "<p style='font-size: 30pt; line-height: 40pt'>first<br/>second</p> | 40"
    }, quoteCharacter = '"')
    void linesHaveTheDistanceOfTheirFontSize(String html, float distance) throws Exception {
        Rectangle first = positionOf("first", html);
        Rectangle second = positionOf("second", html);

        assertThat(first.getBottom() - second.getBottom()).isCloseTo(distance, within(0.01f));
    }

    @Test
    void headingThatStartsWithLinkKeepsItsAlignment() throws Exception {
        Rectangle text = positionOf("first", "<h1 align='center'>first</h1>");
        Rectangle link = positionOf("first", "<h1 align='center'><a href='x'>first</a></h1>");

        assertThat(link.getLeft()).isCloseTo(text.getLeft(), within(0.01f));
    }

    /**
     * Adds the elements of the HTML to a document and returns where the text is on the page.
     */
    private static Rectangle positionOf(String text, String html) throws Exception {
        List<Rectangle> positions = new ArrayList<>();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override
            public void onGenericTag(PdfWriter writer, Document document, Rectangle rect, String tag) {
                if (tag.equals(text)) {
                    positions.add(rect);
                }
            }
        });
        document.open();
        for (Element element : HTMLWorker.parseToList(new StringReader(html), null)) {
            for (Element chunk : element.getChunks()) {
                ((Chunk) chunk).setGenericTag(((Chunk) chunk).getContent());
            }
            document.add(element);
        }
        document.close();
        assertThat(positions).hasSize(1);
        return positions.get(0);
    }
}
