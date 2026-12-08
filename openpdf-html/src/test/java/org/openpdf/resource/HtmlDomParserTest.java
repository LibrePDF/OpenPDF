package org.openpdf.resource;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.pdf.ITextRenderer;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

/**
 * The DOMParser of htmlunit-neko must build the same document as its SAX parser did with a transformer.
 */
class HtmlDomParserTest {

    static Stream<Path> htmlDocuments() throws IOException {
        List<Path> files;
        try (Stream<Path> paths = Stream.concat(Files.walk(Path.of("src/test/resources")),
                Files.walk(Path.of("src/main/resources")))) {
            files = paths.filter(Files::isRegularFile)
                    .filter(path -> path.toString().matches(".*\\.(html|xhtml|htm)$"))
                    .toList();
        }
        assertThat(files).hasSizeGreaterThan(10);
        return files.stream();
    }

    @ParameterizedTest
    @MethodSource("htmlDocuments")
    void domParserBuildsTheSameDocumentAsTheSaxParser(Path file) throws IOException {
        String html = Files.readString(file, StandardCharsets.UTF_8);

        assertSameDocument(html);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<p>no html element<table><tr><td>1</table>",
        "<html><head><title>t</title></head><body><p>a <b>b</b>\n  <br>c</p></body></html>",
        "<!DOCTYPE html><html xmlns=\"http://www.w3.org/1999/xhtml\"><body><div class=x>&nbsp;&amp;</div></body></html>",
        "<html><body><svg xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"1\"/></svg></body></html>",
        "<html><body><ul><li>a<li>b</ul><img src=a.png alt=\"\"><!-- c --></body></html>",
        "<html><body><pre>  x\n\n  y  </pre><textarea>a\n</textarea></body></html>",
    })
    void domParserBuildsTheSameDocumentForMalformedHtml(String html) {
        assertSameDocument(html);
    }

    @Test
    void elementsAreNamespaceAware() {
        Document document = XMLResource.load(
                "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body><p>a</p></body></html>").getDocument();

        Element paragraph = (Element) document.getElementsByTagName("p").item(0);
        assertThat(paragraph.getLocalName()).isEqualTo("p");
        assertThat(paragraph.getNamespaceURI()).isEqualTo("http://www.w3.org/1999/xhtml");
    }

    @Test
    void deeplyNestedElementsDoNotOverflowTheStack() {
        String html = "<div>".repeat(100_000) + "x";

        Document document = XMLResource.load(html).getDocument();

        assertThat(document.getElementsByTagName("div").getLength()).isEqualTo(100_000);
        assertThat(document.getElementsByTagName("div").item(99_999).getNamespaceURI())
                .isEqualTo("http://www.w3.org/1999/xhtml");
    }

    @Test
    void configurationIsUsed() {
        String html = "<html><body><div/><p>a</p></body></html>";

        Document balanced = XMLResource.load(html, HtmlParserConfig.defaults()).getDocument();
        Document selfClosing = XMLResource.load(html,
                HtmlParserConfig.builder().allowSelfClosingTags(true).build()).getDocument();

        assertThat(balanced.getElementsByTagName("div").item(0).getChildNodes().getLength()).isEqualTo(1);
        assertThat(selfClosing.getElementsByTagName("div").item(0).getChildNodes().getLength()).isZero();
    }

    @Test
    void rendererUsesTheConfiguration() throws Exception {
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString("<html><body><div/><p>a</p></body></html>", null,
                HtmlParserConfig.builder().allowSelfClosingTags(true).build());

        Node div = renderer.getDocument().getElementsByTagName("div").item(0);
        assertThat(div.getChildNodes().getLength()).isZero();
    }

    private static void assertSameDocument(String html) {
        Document sax = XMLResource.parseWithXMLReader(new InputSource(new StringReader(html)));
        Document dom = XMLResource.parseHtml(new InputSource(new StringReader(html)), HtmlParserConfig.defaults());

        assertThat(dump(dom.getDocumentElement())).isEqualTo(dump(sax.getDocumentElement()));
    }

    /**
     * Writes the elements with their namespace, local name and attributes, and the text and comments. The namespace
     * declarations are left out: the transformer copied them into attributes of some elements, which the renderer
     * does not use.
     */
    private static String dump(Node root) {
        StringBuilder out = new StringBuilder();
        dump(root, "", out);
        return out.toString();
    }

    private static void dump(Node node, String indent, StringBuilder out) {
        switch (node.getNodeType()) {
            case Node.ELEMENT_NODE -> {
                out.append(indent).append('<').append(node.getNodeName())
                        .append(" ns=").append(node.getNamespaceURI())
                        .append(" local=").append(node.getLocalName());
                NamedNodeMap attributes = node.getAttributes();
                for (int i = 0; i < attributes.getLength(); i++) {
                    Node attribute = attributes.item(i);
                    if (!attribute.getNodeName().equals("xmlns") && !attribute.getNodeName().startsWith("xmlns:")) {
                        out.append(' ').append(attribute.getNodeName()).append("=\"")
                                .append(attribute.getNodeValue()).append('"');
                    }
                }
                out.append(">\n");
            }
            case Node.TEXT_NODE, Node.CDATA_SECTION_NODE ->
                    out.append(indent).append("text \"").append(node.getNodeValue()).append("\"\n");
            case Node.COMMENT_NODE -> out.append(indent).append("comment \"").append(node.getNodeValue()).append("\"\n");
            default -> out.append(indent).append("node ").append(node.getNodeType()).append('\n');
        }
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            dump(child, indent + "  ", out);
        }
    }
}
