/*
 * $Id: XfaFile.java 3117 2008-01-31 05:53:22Z xlv $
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

package org.openpdf.rups.model;

import org.openpdf.rups.io.OutputStreamResource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.Text;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Class that deals with the XFA file that can be inside a PDF file.
 */
public class XfaFile implements OutputStreamResource {

    /**
     * The spaces that a nested element is indented with when the XML is written.
     */
    private static final String INDENT = "   ";

    private static final String XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n";

    /**
     * The DOM Document object (XML).
     */
    protected Document xfaDocument;

    /**
     * Constructs an XFA file from an OutputStreamResource. This resource can be an XML file or a node in a RUPS
     * application.
     *
     * @param resource the XFA resource
     * @throws IOException  thrown when an I/O operation goes wrong
     * @throws SAXException thrown when the resource is not well-formed XML, or has a DOCTYPE declaration
     */
    public XfaFile(OutputStreamResource resource) throws IOException, SAXException {
        // Is there a way to avoid loading everything in memory?
        // Can we somehow get the XML from the PDF as an InputSource, Reader or InputStream?
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        resource.writeTo(baos);
        ByteArrayInputStream bais = new ByteArrayInputStream(baos.toByteArray());
        xfaDocument = createBuilder().parse(bais);
    }

    /**
     * Creates a parser that never resolves external entities and refuses DOCTYPE declarations, which XFA does not
     * need.
     *
     * @return the parser
     * @throws SAXException when the XML parser cannot be configured that way
     */
    private static DocumentBuilder createBuilder() throws SAXException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new ThrowingErrorHandler());
            return builder;
        } catch (ParserConfigurationException e) {
            throw new SAXException("The XML parser cannot be configured to refuse DOCTYPE declarations", e);
        }
    }

    /**
     * Getter for the XFA Document object.
     *
     * @return a Document object (DOM)
     */
    public Document getXfaDocument() {
        return xfaDocument;
    }

    /**
     * Writes a formatted XML file to the OutputStream.
     *
     * @see org.openpdf.rups.io.OutputStreamResource#writeTo(java.io.OutputStream)
     */
    public void writeTo(OutputStream os) throws IOException {
        if (xfaDocument == null) {
            return;
        }
        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            os.write(XML_DECLARATION.getBytes(StandardCharsets.UTF_8));
            transformer.transform(new DOMSource(indented(xfaDocument)), new StreamResult(os));
        } catch (TransformerException e) {
            throw new IOException("The XFA document cannot be written as XML", e);
        }
    }

    /**
     * Copies a document and indents the copy. The white space between elements is replaced by a new line and the
     * indentation of the element. An element that has text of its own is copied as it is, because white space
     * is part of that text.
     *
     * @param document the document to copy
     * @return the indented copy
     */
    private static Document indented(Document document) {
        Document copy = (Document) document.cloneNode(true);
        Element root = copy.getDocumentElement();
        if (root != null) {
            indent(root, 0);
        }
        return copy;
    }

    private static void indent(Element parent, int depth) {
        boolean hasNodes = false;
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Text text) {
                if (!text.getData().isBlank()) {
                    return;
                }
            } else {
                hasNodes = true;
            }
        }
        if (!hasNodes) {
            return;
        }
        Document document = parent.getOwnerDocument();
        String indentation = "\n" + INDENT.repeat(depth + 1);
        Node child = parent.getFirstChild();
        while (child != null) {
            Node next = child.getNextSibling();
            if (child instanceof Text) {
                parent.removeChild(child);
            } else {
                parent.insertBefore(document.createTextNode(indentation), child);
                if (child instanceof Element element) {
                    indent(element, depth + 1);
                }
            }
            child = next;
        }
        parent.appendChild(document.createTextNode("\n" + INDENT.repeat(depth)));
    }

    /**
     * Reports every problem of the parser as an exception, and writes nothing to the console.
     */
    private static final class ThrowingErrorHandler implements ErrorHandler {

        @Override
        public void warning(SAXParseException exception) {
            // a warning does not stop the parser
        }

        @Override
        public void error(SAXParseException exception) throws SAXParseException {
            throw exception;
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXParseException {
            throw exception;
        }
    }
}
