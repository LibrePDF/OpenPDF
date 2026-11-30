package org.openpdf.rups.view.itext.treenodes;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.rups.model.XfaFile;
import org.xml.sax.SAXException;

class XdpTreeNodeTest {

    private static XdpTreeNode tree(String xml) throws IOException, SAXException {
        XfaFile xfa = new XfaFile(os -> os.write(xml.getBytes(StandardCharsets.UTF_8)));
        return new XdpTreeNode(xfa.getXfaDocument());
    }

    private static List<String> children(XdpTreeNode node) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < node.getChildCount(); i++) {
            names.add(node.getChildAt(i).toString());
        }
        return names;
    }

    @Test
    void documentShowsItsRootElementWithoutPrefix() throws IOException, SAXException {
        XdpTreeNode document = tree("<xdp:xdp xmlns:xdp=\"http://ns.adobe.com/xdp/\"><template/></xdp:xdp>");

        assertThat(document).hasToString("XFA Document");
        assertThat(children(document)).containsExactly("xdp");
    }

    @Test
    void elementShowsAttributesBeforeContent() throws IOException, SAXException {
        XdpTreeNode document = tree("<xdp><field name=\"total\" xdp:w=\"3\" xmlns:xdp=\"http://ns.adobe.com/xdp/\">"
                + "<value/>text</field></xdp>");
        XdpTreeNode field = (XdpTreeNode) document.getChildAt(0).getChildAt(0);

        assertThat(field).hasToString("field");
        assertThat(children(field)).containsExactly("name=\"total\"", "w=\"3\"", "value", "text");
    }

    @Test
    void namespaceDeclarationsAndCommentsAreNotShown() throws IOException, SAXException {
        XdpTreeNode document = tree("<xdp xmlns=\"http://ns.adobe.com/xdp/\" xmlns:x=\"urn:x\">"
                + "<!-- a comment --><template/></xdp>");

        assertThat(children((XdpTreeNode) document.getChildAt(0))).containsExactly("template");
    }

    @Test
    void processingInstructionShowsTargetAndData() throws IOException, SAXException {
        XdpTreeNode document = tree("<xdp><?xfa generator=\"test\"?></xdp>");

        assertThat(children((XdpTreeNode) document.getChildAt(0))).containsExactly("<?xfa generator=\"test\"?>");
    }
}
