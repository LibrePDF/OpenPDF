/*
 * {{{ header & license
 * Copyright (c) 2004, 2005 Who?
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public License
 * as published by the Free Software Foundation; either version 2.1
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * }}}
 */
package org.openpdf.resource;

import com.google.errorprone.annotations.CheckReturnValue;
import javax.xml.transform.TransformerException;
import org.htmlunit.cyberneko.parsers.DOMParser;
import org.htmlunit.cyberneko.xerces.dom.DocumentImpl;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.openpdf.util.Configuration;
import org.openpdf.util.InputSources;
import org.openpdf.util.XRLog;
import org.openpdf.util.XRRuntimeException;
import org.xml.sax.EntityResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.ext.EntityResolver2;
import org.xml.sax.helpers.XMLFilterImpl;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.sax.SAXSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.lang.ref.Reference;
import java.lang.ref.SoftReference;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * @author Patrick Wright
 */
public class XMLResource extends AbstractResource {
    private static final String EXTERNAL_GENERAL_ENTITIES = "http://xml.org/sax/features/external-general-entities";
    private static final String DISALLOW_DOCTYPE_DECL = "http://apache.org/xml/features/disallow-doctype-decl";
    private static final String NAMESPACES = "http://xml.org/sax/features/namespaces";

    /** Logs the problems that the parsers report. */
    private static final ErrorHandler LOGGING_ERROR_HANDLER = new ErrorHandler() {
        @Override
        public void error(SAXParseException ex) {
            XRLog.load(ex.getMessage());
        }

        @Override
        public void fatalError(SAXParseException ex) {
            XRLog.load(ex.getMessage());
        }

        @Override
        public void warning(SAXParseException ex) {
            XRLog.load(ex.getMessage());
        }
    };
    private static final XMLResourceBuilder XML_RESOURCE_BUILDER = new XMLResourceBuilder();
    /** The configured parser classes that could not be created, so that they are not tried again. */
    private static final Set<String> failedXMLReaderClasses = ConcurrentHashMap.newKeySet();

    private final Document document;
    private final long elapsedLoadTime;

    private XMLResource(@Nullable InputSource source, Document document, long elapsedLoadTime) {
        super(source);
        this.document = document;
        this.elapsedLoadTime = elapsedLoadTime;
    }

    /**
     * Loads the document at the URL. The stream to the URL is closed when the document is loaded.
     *
     * @param source the URL of the document
     * @return the loaded document
     */
    public static XMLResource load(URL source) {
        try (InputStream stream = source.openStream()) {
            InputSource inputSource = new InputSource(stream);
            inputSource.setSystemId(source.toString());
            return load(inputSource);
        } catch (IOException e) {
            throw new XRRuntimeException("Can't load the resource " + source + ". " + e.getMessage(), e);
        }
    }

    public static XMLResource load(InputStream stream) {
        return load(InputSources.fromStream(stream));
    }

    public static XMLResource load(InputSource source) {
        return XML_RESOURCE_BUILDER.createXMLResource(source, HtmlParserConfig.defaults());
    }

    /**
     * Loads an HTML document with the HTML parser of htmlunit-neko configured as given. The configuration is not
     * used when another parser is configured in {@code xr.load.xml-reader}.
     *
     * @param source the document
     * @param config the configuration of the HTML parser
     * @return the loaded document
     */
    public static XMLResource load(InputSource source, HtmlParserConfig config) {
        return XML_RESOURCE_BUILDER.createXMLResource(source, config);
    }

    /**
     * Loads an HTML document from a string with the HTML parser of htmlunit-neko configured as given.
     *
     * @param html the document
     * @param config the configuration of the HTML parser
     * @return the loaded document
     * @see #load(InputSource, HtmlParserConfig)
     */
    public static XMLResource load(String html, HtmlParserConfig config) {
        return load(new InputSource(new StringReader(html)), config);
    }

    public static XMLResource load(Reader reader) {
        return load(new InputSource(reader));
    }

    public static XMLResource load(String xml) {
        return load(new StringReader(xml));
    }

    public static XMLResource load(Source source) {
        return XML_RESOURCE_BUILDER.createXMLResource(source);
    }

    public Document getDocument() {
        return document;
    }

    @CheckReturnValue
    public long getElapsedLoadTime() {
        return elapsedLoadTime;
    }

    /**
     * Creates the SAX parser that reads documents: the class named in the configuration property
     * {@code xr.load.xml-reader} if it is set and not {@code default}, otherwise the HTML parser of htmlunit-neko.
     * The hardened JDK XML parser is only used if htmlunit-neko is missing from the class path.
     *
     * @return a new parser
     */
    public static XMLReader newXMLReader() {
        XMLReader xmlReader = newConfiguredXMLReader(Configuration.valueFor("xr.load.xml-reader"));
        if (xmlReader == null) {
            xmlReader = newHtmlParser();
        }
        XRLog.load("SAX XMLReader in use (parser): " + xmlReader.getClass().getName());
        return xmlReader;
    }

    /**
     * Creates the parser of the given class, or returns null if no class or {@code default} is given or it cannot be
     * created. A class that cannot be created is not tried again.
     */
    @Nullable
    static XMLReader newConfiguredXMLReader(@Nullable String xmlReaderClass) {
        if (xmlReaderClass == null || xmlReaderClass.isBlank() || xmlReaderClass.equalsIgnoreCase("default")
                || failedXMLReaderClasses.contains(xmlReaderClass)) {
            return null;
        }
        try {
            Class<?> readerClass = Class.forName(xmlReaderClass);
            return (XMLReader) readerClass.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | ClassCastException | LinkageError ex) {
            failedXMLReaderClasses.add(xmlReaderClass);
            XRLog.load(Level.WARNING, """
                    The XMLReader class '%s' configured in xr.load.xml-reader could not be created: %s.
                    Falling back to the HTML parser of htmlunit-neko.
                    Hint: Use value 'default' in the configuration to use it without this warning.
                    """.formatted(xmlReaderClass, ex));
            return null;
        }
    }

    /**
     * Creates the HTML parser of htmlunit-neko, which is a dependency of openpdf-html, or the hardened JDK XML parser
     * if it is missing from the class path.
     */
    private static XMLReader newHtmlParser() {
        try {
            return new org.htmlunit.cyberneko.parsers.SAXParser();
        } catch (LinkageError ex) {
            XRLog.load(Level.WARNING, "htmlunit-neko is not on the class path, using the JDK XML parser: " + ex);
        }
        try {
            return newDefaultXMLReader();
        } catch (ParserConfigurationException | SAXException ex) {
            throw new XRRuntimeException("Could not create a SAX parser, also not the JDK default.", ex);
        }
    }

    /**
     * Parses a document with the SAX parser of {@link #newXMLReader()} and copies its events into a DOM, the way
     * documents are parsed when a parser is configured in {@code xr.load.xml-reader}.
     *
     * @param source the document
     * @return the parsed document
     */
    static Document parseWithXMLReader(InputSource source) {
        return XML_RESOURCE_BUILDER.parse(source);
    }

    /**
     * Parses an HTML document directly into a DOM with the DOMParser of htmlunit-neko. The document is namespace
     * aware, like the one the SAX parser and a transformer built before: HTML elements are in the XHTML namespace when
     * the document declares it, and every element has a local name.
     *
     * @param source the document
     * @param config the configuration of the HTML parser
     * @return the parsed document
     */
    static Document parseHtml(InputSource source, HtmlParserConfig config) {
        DOMParser parser = new DOMParser(DocumentImpl.class);
        try {
            parser.setFeature(NAMESPACES, true);
            HtmlResource.configureParser(parser, config);
            parser.setErrorHandler(LOGGING_ERROR_HANDLER);
            parser.parse(source);
        } catch (SAXException | IOException e) {
            throw new XRRuntimeException("Can't load the HTML resource. " + e.getMessage(), e);
        }
        Document document = parser.getDocument();
        if (document.getDocumentURI() == null && source.getSystemId() != null) {
            document.setDocumentURI(source.getSystemId());
        }
        inheritDefaultNamespace(document);
        return document;
    }

    /**
     * Puts the elements without a namespace into the namespace of their closest ancestor without a prefix, as XML
     * namespace scoping does. The HTML parser puts the {@code html}, {@code head} and {@code body} elements that it
     * inserts into the XHTML namespace, but leaves the elements inside them without a namespace. The document is
     * walked without recursion, so deeply nested elements cannot overflow the stack.
     */
    private static void inheritDefaultNamespace(Document document) {
        record ScopedElement(Node element, String defaultNamespace) {
        }

        Element root = document.getDocumentElement();
        if (root == null) {
            return;
        }
        Deque<ScopedElement> pending = new ArrayDeque<>();
        pending.push(new ScopedElement(root, ""));
        while (!pending.isEmpty()) {
            ScopedElement scoped = pending.pop();
            Node node = scoped.element();
            String inherited = scoped.defaultNamespace();
            if (node.getNamespaceURI() == null && node.getPrefix() == null && !inherited.isEmpty()) {
                node = document.renameNode(node, inherited, node.getNodeName());
            }
            String defaultNamespace = node.getPrefix() == null && node.getNamespaceURI() != null
                    ? node.getNamespaceURI() : inherited;
            for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child.getNodeType() == Node.ELEMENT_NODE) {
                    pending.push(new ScopedElement(child, defaultNamespace));
                }
            }
        }
    }

    /**
     * Creates the JDK default reader, which is only used when no HTML parser can be loaded. Unlike the HTML
     * parser it would process document type declarations, so it refuses a document that has one. It is also
     * configured not to read external general entities and not to open external DTDs.
     */
    static XMLReader newDefaultXMLReader() throws ParserConfigurationException, SAXException {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setFeature(DISALLOW_DOCTYPE_DECL, true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setXIncludeAware(false);
        setOptionalFeature(factory, EXTERNAL_GENERAL_ENTITIES);
        SAXParser parser = factory.newSAXParser();
        setOptionalProperty(parser, XMLConstants.ACCESS_EXTERNAL_DTD);
        setOptionalProperty(parser, XMLConstants.ACCESS_EXTERNAL_SCHEMA);
        return parser.getXMLReader();
    }

    private static void setOptionalFeature(SAXParserFactory factory, String feature) {
        try {
            factory.setFeature(feature, false);
        } catch (ParserConfigurationException | SAXException e) {
            XRLog.load(Level.WARNING, "SAX parser does not support the feature " + feature, e);
        }
    }

    private static void setOptionalProperty(SAXParser parser, String property) {
        try {
            parser.setProperty(property, "");
        } catch (SAXException e) {
            XRLog.load(Level.WARNING, "SAX parser does not support the property " + property, e);
        }
    }

    private static class XMLResourceBuilder {

        private final XMLReaderPool parserPool = new XMLReaderPool();
        private final IdentityTransformerPool transformerPool = new IdentityTransformerPool();

        private XMLResource createXMLResource(InputSource inputSource, HtmlParserConfig config) {
            long start = System.currentTimeMillis();
            Document document = isXMLReaderConfigured() ? parse(inputSource) : parseHtml(inputSource, config);
            long elapsedLoadTime = System.currentTimeMillis() - start;
            XRLog.load("Loaded document in " + elapsedLoadTime + "ms");

            return new XMLResource(inputSource, document, elapsedLoadTime);
        }

        /**
         * Whether a parser other than htmlunit-neko is configured in {@code xr.load.xml-reader}.
         */
        private static boolean isXMLReaderConfigured() {
            String xmlReaderClass = Configuration.valueFor("xr.load.xml-reader");
            return xmlReaderClass != null && !xmlReaderClass.isBlank() && !xmlReaderClass.equalsIgnoreCase("default");
        }

        /**
         * Parses with the configured SAX parser and copies its events into a DOM.
         */
        private Document parse(InputSource inputSource) {
            XMLReader xmlReader = parserPool.get();
            try {
                return transform(new SAXSource(xmlReader, inputSource));
            } finally {
                parserPool.release(xmlReader);
            }
        }

        XMLResource createXMLResource(Source source) {
            long start = System.currentTimeMillis();
            Document document = transform(source);
            long elapsedLoadTime = System.currentTimeMillis() - start;

            //HACK: should rather use a default constructor
            XMLResource target = new XMLResource(null, document, elapsedLoadTime);
            XRLog.load("Loaded document in " + elapsedLoadTime + " ms.");
            return target;
        }

        private Document transform(Source source) {
            DOMResult result = new DOMResult();

            try {
                TransformerFactory factory = TransformerFactory.newInstance();

                // Disable access to external entities
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                
                // Try to set additional security attributes if supported
                // Some implementations (like Android's Xalan) may not support these
                try {
                    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
                } catch (IllegalArgumentException _) {
                    // These attributes are not supported on this platform (e.g., Android)
                    // Log and continue - FEATURE_SECURE_PROCESSING is already enabled
                    XRLog.load(Level.FINE, "TransformerFactory does not support ACCESS_EXTERNAL_DTD/STYLESHEET attributes. " +
                            "This is expected on some platforms like Android. Continuing with FEATURE_SECURE_PROCESSING enabled.");
                }

                Transformer transformer = factory.newTransformer();
                transformer.transform(source, result);
                return (Document) result.getNode();

            } catch (TransformerException ex) {
                throw new XRRuntimeException("Can't load the XML resource (using TrAX transformer). " + ex.getMessage(), ex);
            }
        }


    }


    private static class XMLReaderPool extends ObjectPool<XMLReader> {

        private final boolean preserveElementContentWhitespace = Configuration
                .isFalse("xr.load.ignore-element-content-whitespace", true);

        private XMLReaderPool() {
            this(Configuration.valueAsInt("xr.load.parser-pool-capacity", 3));
        }

        private XMLReaderPool(int capacity) {
            super(capacity);
        }

        @Override
        protected XMLReader newValue() {
            XMLReader xmlReader = newXMLReader();
            if (preserveElementContentWhitespace) {
                xmlReader = new WhitespacePreservingFilter(xmlReader);
            }
            addHandlers(xmlReader);
            setParserFeatures(xmlReader);
            return xmlReader;
        }

        /**
         * Adds the default EntityResolved and ErrorHandler for the DOM parser.
         */
        private void addHandlers(XMLReader xmlReader) {
            // add our own entity resolver
            xmlReader.setEntityResolver(FSEntityResolver.instance());
            xmlReader.setErrorHandler(LOGGING_ERROR_HANDLER);
        }

        /**
         * Sets all standard features for SAX parser, using values from Configuration.
         */
        private void setParserFeatures(XMLReader xmlReader) {
            try {        // perf: validation off
                xmlReader.setFeature("http://xml.org/sax/features/validation", false);
                // perf: namespaces
                xmlReader.setFeature("http://xml.org/sax/features/namespaces", true);
            } catch (SAXException s) {
                // nothing to do--some parsers will not allow setting features
                XRLog.load(Level.WARNING, "Could not set validation/namespace features for XML parser," +
                        "exception thrown.", s);
            }
            if (Configuration.isFalse("xr.load.configure-features", false)) {
                XRLog.load(Level.FINE, "SAX Parser: by request, not changing any parser features.");
                return;
            }

            // perf: validation off
            setFeature(xmlReader, "http://xml.org/sax/features/validation", "xr.load.validation");

            // mem: intern strings
            setFeature(xmlReader, "http://xml.org/sax/features/string-interning", "xr.load.string-interning");

            // perf: namespaces
            setFeature(xmlReader, "http://xml.org/sax/features/namespaces", "xr.load.namespaces");
            setFeature(xmlReader, "http://xml.org/sax/features/namespace-prefixes", "xr.load.namespace-prefixes");

            // util
            setFeature(xmlReader, "http://xml.org/sax/features/use-entity-resolver2", true);
            setFeature(xmlReader, "http://xml.org/sax/features/xmlns-uris", true);
        }

        /**
         * Attempts to set requested feature on the parser; logs exception if not supported
         * or not recognized.
         */
        private void setFeature(XMLReader xmlReader, String featureUri, String configName) {
            setFeature(xmlReader, featureUri, Configuration.isTrue(configName, false));
        }

        private void setFeature(XMLReader xmlReader, String featureUri, boolean value) {
            try {
                xmlReader.setFeature(featureUri, value);

                XRLog.load(Level.FINE, "SAX Parser feature: " +
                        featureUri.substring(featureUri.lastIndexOf('/')) +
                        " set to " +
                        xmlReader.getFeature(featureUri));
            } catch (SAXNotSupportedException ex) {
                XRLog.load(Level.WARNING, "SAX feature not supported on this XMLReader: " + featureUri, ex);
            } catch (SAXNotRecognizedException ex) {
                XRLog.load(Level.WARNING, "SAX feature not recognized on this XMLReader: " + featureUri +
                        ". Feature may be properly named, but not recognized by this parser.", ex);
            }
        }

    }


    private static class WhitespacePreservingFilter
            extends XMLFilterImpl implements EntityResolver2 {

        private WhitespacePreservingFilter(XMLReader parent) {
            super(parent);
        }

        @Override
        public void ignorableWhitespace(char[] ch, int start, int length) throws SAXException {
            getContentHandler().characters(ch, start, length);
        }

        @Override
        @Nullable
        public InputSource getExternalSubset(String name, String baseURI) throws SAXException, IOException {
            EntityResolver resolver = getEntityResolver();
            if (resolver instanceof EntityResolver2 entityResolver2) {
                return entityResolver2.getExternalSubset(name, baseURI);
            }
            return null;
        }

        @Override
        public InputSource resolveEntity(String name,
                                         String publicId,
                                         String baseURI,
                                         String systemId) throws SAXException, IOException {
            EntityResolver resolver = getEntityResolver();
            if (resolver instanceof EntityResolver2 entityResolver2) {
                return entityResolver2
                        .resolveEntity(name, publicId, baseURI, systemId);
            }
            return resolveEntity(publicId, systemId);
        }
    }

    private static class IdentityTransformerPool extends ObjectPool<Transformer> {
        private final TransformerFactory transformerFactory;

        private IdentityTransformerPool(int capacity) {
            super(capacity);
            TransformerFactory tf = TransformerFactory.newInstance();
            try {
                tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            } catch (TransformerConfigurationException e) {
                XRLog.init(Level.WARNING, "Problem configuring TrAX factory", e);
            }
            this.transformerFactory = tf;
        }

        private IdentityTransformerPool() {
            this(Configuration.valueAsInt("xr.load.parser-pool-capacity", 3));
        }

        @Override
        protected Transformer newValue() {
            try {
                return transformerFactory.newTransformer();
            } catch (TransformerConfigurationException ex) {
                throw new XRRuntimeException("Failed on configuring TrAX transformer.", ex);
            }
        }
    }


    private static abstract class ObjectPool<T> {
        private final Queue<Reference<T>> pool;

        private ObjectPool(int capacity) {
            pool = new ArrayBlockingQueue<>(capacity);
        }

        protected abstract T newValue();

        T get() {
            T obj = null;
            Reference<T> ref = pool.poll();
            if (ref != null) {
                obj = ref.get();
            }

            if (obj == null) {
                obj = newValue();
            }
            return obj;
        }

        void release(T obj) {
            pool.offer(new SoftReference<>(obj));
        }
    }
}
