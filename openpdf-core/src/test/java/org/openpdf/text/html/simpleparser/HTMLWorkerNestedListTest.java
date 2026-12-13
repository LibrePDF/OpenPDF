package org.openpdf.text.html.simpleparser;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.List;
import org.openpdf.text.ListItem;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class HTMLWorkerNestedListTest {

    @Test
    void nestedListIsIndentedByTheIndentationOfTheItemsOfItsParent() throws IOException {
        String html = """
                <ul>
                  <li>Level 1</li>
                  <li>Level 2 items:
                    <ul>
                      <li>Level 2</li>
                      <li>Level 2</li>
                    </ul>
                  </li>
                  <li>Level 1</li>
                </ul>""";

        List list = (List) parse(html).getFirst();

        assertThat(list.getItems()).hasSize(4);
        float indentationOfItems = ((ListItem) list.getItems().getFirst()).getIndentationLeft();
        assertThat(indentationOfItems).isPositive();
        List nested = (List) list.getItems().get(2);
        assertThat(nested.getItems()).hasSize(2);
        assertThat(nested.getIndentationLeft()).isEqualTo(indentationOfItems);
        assertThat(list.getIndentationLeft()).isZero();
    }

    @Test
    void everyLevelOfNestedListsIsIndented() throws IOException {
        String html = "<ol><li>one<ol><li>two<ul><li>three</li></ul></li></ol></li><li>last</li></ol>";

        List first = (List) parse(html).getFirst();
        List second = (List) first.getItems().get(1);
        List third = (List) second.getItems().get(1);

        assertThat(second.getIndentationLeft())
                .isEqualTo(((ListItem) first.getItems().getFirst()).getIndentationLeft())
                .isPositive();
        assertThat(third.getIndentationLeft())
                .isEqualTo(((ListItem) second.getItems().getFirst()).getIndentationLeft())
                .isPositive();
        // the numbering continues after the nested list
        assertThat(((ListItem) first.getItems().get(2)).getListSymbol().getContent()).isEqualTo("2. ");
    }

    @Test
    void nestedListsAreWrittenToADocument() throws IOException {
        String html = "<ul><li>Level 1<ul><li>Level 2<ul><li>Level 3</li></ul></li></ul></li></ul>";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, out);
        document.open();
        for (Element element : parse(html)) {
            document.add(element);
        }
        document.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("Level 1", "Level 2", "Level 3");
        }
    }

    private static java.util.List<Element> parse(String html) throws IOException {
        return HTMLWorker.parseToList(new StringReader(html), new StyleSheet(), new HashMap<>());
    }
}
