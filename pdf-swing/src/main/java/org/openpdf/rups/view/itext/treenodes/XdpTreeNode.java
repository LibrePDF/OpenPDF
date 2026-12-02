/*
 * $Id: XdpTreeNode.java 3242 2008-04-13 23:00:20Z xlv $
 *
 * Copyright 2007 Bruno Lowagie.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA  02110-1301  USA
 */

package org.openpdf.rups.view.itext.treenodes;

import org.openpdf.rups.view.icons.IconFetcher;
import org.openpdf.rups.view.icons.IconTreeNode;
import javax.xml.XMLConstants;
import org.w3c.dom.Attr;
import org.w3c.dom.Comment;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.ProcessingInstruction;
import org.w3c.dom.Text;

public class XdpTreeNode extends IconTreeNode {

    /**
     * A serial version UID.
     */
    private static final long serialVersionUID = -6431790925424045933L;

    /**
     * Constructs an XdpTreeNode
     *
     * @param node the XML node
     */
    public XdpTreeNode(Node node) {
        super(null, node);
        if (node instanceof Element element) {
            addAttributes(element.getAttributes());
        }
        if (node instanceof Element || node instanceof Document) {
            addChildNodes(node);
        }
        icon = IconFetcher.getIcon(switch (node) {
            case Attr _ -> "attribute.png";
            case Text _ -> "text.png";
            case ProcessingInstruction _ -> "pi.png";
            case Document _ -> "xfa.png";
            case null, default -> "tag.png";
        });
    }

    /**
     * The name of an element or attribute without its namespace prefix.
     */
    private static String localName(Node node) {
        String name = node.getLocalName();
        return name != null ? name : node.getNodeName();
    }

    private void addAttributes(NamedNodeMap attributes) {
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attribute = attributes.item(i);
            // a namespace declaration is not shown
            if (XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())) {
                continue;
            }
            this.add(new XdpTreeNode(attribute));
        }
    }

    private void addChildNodes(Node parent) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Comment) {
                continue;
            }
            this.add(new XdpTreeNode(n));
        }
    }

    public Node getNode() {
        return (Node) getUserObject();
    }

    public String toString() {
        return switch (getNode()) {
            case Element e -> localName(e);
            case Attr a -> localName(a) + "=\"" + a.getValue() + '"';
            case Text t -> t.getData();
            case ProcessingInstruction pi -> "<?" + pi.getTarget() + ' ' + pi.getData() + "?>";
            case Document _ -> "XFA Document";
            case Node n -> n.getNodeName();
        };
    }
}
