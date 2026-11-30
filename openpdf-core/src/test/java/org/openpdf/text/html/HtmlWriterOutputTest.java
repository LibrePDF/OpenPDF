package org.openpdf.text.html;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Annotation;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Header;
import org.openpdf.text.Image;
import org.openpdf.text.MarkedObject;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;

/**
 * What {@link HtmlWriter} writes: the frame of the document, values that must not be read as markup, tables made with
 * {@link PdfPTable}, and images.
 */
class HtmlWriterOutputTest {

    private static String write(Consumer<Document> head, Consumer<Document> body) {
        return write(head, body, true);
    }

    private static String write(Consumer<Document> head, Consumer<Document> body, boolean creationDate) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        HtmlWriter writer = HtmlWriter.getInstance(document, out);
        writer.setCreationDateWritten(creationDate);
        head.accept(document);
        document.open();
        body.accept(document);
        document.close();
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String writeBody(Consumer<Document> body) {
        return write(document -> { }, body);
    }

    @Test
    void startsWithDocumentTypeAndDeclaresTheCharacterSet() {
        String html = writeBody(document -> document.add(new Paragraph("text")));

        assertThat(html).startsWith("<!DOCTYPE html>\n<html>");
        assertThat(html).containsSubsequence("<head>", "<meta charset=\"UTF-8\" />", "</head>", "<body");
    }

    @Test
    void writesTextOutsideLatin1() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        HtmlWriter writer = HtmlWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("Grüße, 日本"));
        writer.add("<p>Grüße, 日本</p>");
        document.close();

        String html = out.toString(StandardCharsets.UTF_8);

        // text of the document is written with character references, markup that is passed in is written as it is
        assertThat(html).contains("Gr&#252;&#223;e, &#26085;&#26412;");
        assertThat(html).contains("<p>Grüße, 日本</p>");
    }

    @Test
    void textOfCommentCanNotEndTheComment() {
        String html = writeBody(document -> document.add(
                new Annotation("title --> <script>alert(1)</script>", "content ---> <b>")));

        assertThat(html).doesNotContain("--> <script>").doesNotContain("---> <b>");
        assertThat(html).contains("<!-- title - -> <script>alert(1)</script>: content - - -> <b> -->");
    }

    @Test
    void fontFamilyCanNotEndTheStyleAttribute() {
        Font font = new Font() {
            @Override
            public String getFamilyname() {
                return "serif\" onmouseover=\"alert(1); color: red";
            }
        };
        font.setSize(20);

        String html = writeBody(document -> document.add(new Paragraph(new Chunk("text", font))));

        assertThat(html).doesNotContain("\" onmouseover=\"");
        assertThat(html).contains("font-family: serif&quot; onmouseover=&quot;alert(1) color: red; ");
    }

    @Test
    void styleClassCanNotEndTheAttribute() {
        String html = write(document -> document.setHtmlStyleClass("main\" onload=\"alert(1)"),
                document -> document.add(new Paragraph("text")));

        assertThat(html).doesNotContain("\" onload=\"alert(1)\"");
        assertThat(html).contains(" class=\"main&quot; onload=&quot;alert(1)\"");
    }

    @Test
    void scriptCanNotBeEndedByItsText() {
        String html = write(
                document -> document.add(new Header(HtmlTags.JAVASCRIPT, "var s = '</script><b>bold</b>';")),
                document -> document.add(new Paragraph("text")));

        assertThat(html).contains("var s = '<\\/script><b>bold<\\/b>';");
        assertThat(html.split("</script>", -1)).hasSize(2);
    }

    @Test
    void markupAttributeCanNotEndTheAttribute() {
        MarkedObject marked = new MarkedObject(new Paragraph("text"));
        marked.setMarkupAttribute("title", "a\"><script>alert(1)</script>");

        String html = writeBody(document -> document.add(marked));

        assertThat(html).doesNotContain("<script>alert(1)</script>");
        assertThat(html).contains(" title=\"a&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;\"");
    }

    @Test
    void writesBothTextDecorationsInOneProperty() {
        Font font = new Font(Font.HELVETICA, 20, Font.UNDERLINE | Font.STRIKETHRU);

        String html = writeBody(document -> document.add(new Paragraph(new Chunk("text", font))));

        assertThat(html).contains("text-decoration: underline line-through; ");
        assertThat(html.split("text-decoration", -1)).hasSize(2);
    }

    @Test
    void writesPdfPTable() {
        PdfPTable table = new PdfPTable(2);
        table.setHeaderRows(1);
        table.addCell("Name");
        table.addCell("Amount");
        PdfPCell wide = new PdfPCell(new Phrase("both columns"));
        wide.setColspan(2);
        wide.setBackgroundColor(Color.YELLOW);
        table.addCell(wide);
        table.addCell("a < b");
        PdfPCell empty = new PdfPCell();
        table.addCell(empty);

        String html = writeBody(document -> document.add(table));

        assertThat(html).containsSubsequence(
                "<table", " border=\"1\"", ">",
                "<tr>", "<th", "Name", "</th>", "<th", "Amount", "</th>", "</tr>",
                "<tr>", "<td", " bgcolor=\"#ffff00\"", " colspan=\"2\"", "both columns", "</td>", "</tr>",
                "<tr>", "<td", "a &lt; b", "</td>", "<td", "&nbsp;", "</td>", "</tr>",
                "</table>");
        assertThat(html.split("<tr>", -1)).hasSize(4);
    }

    @Test
    void writesTableInsideCellOfPdfPTable() {
        PdfPTable inner = new PdfPTable(1);
        inner.addCell("inner");
        PdfPTable outer = new PdfPTable(1);
        outer.addCell(new PdfPCell(inner));

        String html = writeBody(document -> document.add(outer));

        assertThat(html).containsSubsequence("<table", "<td", "<table", "inner", "</table>", "</td>", "</table>");
    }

    @Test
    void writesJpegImageWithoutUrlIntoTheDocument() throws Exception {
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "jpeg", jpeg);
        Image image = Image.getInstance(jpeg.toByteArray());

        String html = writeBody(document -> document.add(image));

        assertThat(html).contains("<img src=\"data:image/jpeg;base64,/9j/");
    }

    @Test
    void writesTheSameEveryTimeWithoutTheCreationDate() {
        Consumer<Document> body = document -> document.add(new Paragraph("text"));

        String first = write(document -> { }, body, false);
        String second = write(document -> { }, body, false);

        assertThat(first).isEqualTo(second).doesNotContain("CreationDate");
        assertThat(writeBody(body)).contains("<!-- CreationDate: ");
    }
}
