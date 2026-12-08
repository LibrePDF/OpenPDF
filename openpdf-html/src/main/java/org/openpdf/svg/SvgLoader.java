package org.openpdf.svg;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Reads SVG files with the XML parser of the JDK. The parser loads no external DTDs or entities, and the secure
 * processing of the JDK limits entity expansion.
 */
public final class SvgLoader {

    private static final String DATA_SVG = "data:image/svg+xml";

    private SvgLoader() {
    }

    /**
     * Tells whether a URI names an SVG image: a {@code .svg} file or an SVG {@code data:} URI.
     */
    public static boolean isSvg(String uri) {
        String lower = uri.strip().toLowerCase(Locale.ROOT);
        if (lower.startsWith(DATA_SVG)) {
            return true;
        }
        int end = lower.length();
        for (char c : new char[] {'?', '#'}) {
            int index = lower.indexOf(c);
            if (index >= 0 && index < end) {
                end = index;
            }
        }
        return !lower.startsWith("data:") && lower.substring(0, end).endsWith(".svg");
    }

    /**
     * Tells whether a URI is an SVG {@code data:} URI.
     */
    public static boolean isDataUri(String uri) {
        return uri.strip().toLowerCase(Locale.ROOT).startsWith(DATA_SVG);
    }

    /**
     * Returns the bytes of an SVG {@code data:} URI, base64 encoded or URL encoded.
     *
     * @return the bytes, or {@code null} if the URI is invalid
     */
    public static byte @Nullable [] decodeDataUri(String uri) {
        String value = uri.strip();
        int comma = value.indexOf(',');
        if (comma < 0) {
            return null;
        }
        String data = value.substring(comma + 1);
        try {
            if (value.substring(0, comma).toLowerCase(Locale.ROOT).endsWith(";base64")) {
                return Base64.getDecoder().decode(data.replaceAll("\\s", ""));
            }
            return URLDecoder.decode(data.replace("+", "%2B"), StandardCharsets.UTF_8)
                    .getBytes(StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Parses an SVG file.
     *
     * @return the root element, or {@code null} if the file is not well-formed or its root is not {@code svg}
     */
    public static @Nullable Element parse(byte[] svg) {
        try {
            DocumentBuilder builder = newFactory().newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            builder.setEntityResolver((publicId, systemId) -> new InputSource(
                    new ByteArrayInputStream(new byte[0])));
            Element root = builder.parse(new ByteArrayInputStream(svg)).getDocumentElement();
            return root != null && SvgStyle.localName(root).equals("svg") ? root : null;
        } catch (ParserConfigurationException | SAXException | IOException e) {
            return null;
        }
    }

    private static DocumentBuilderFactory newFactory() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setValidating(false);
        factory.setExpandEntityReferences(false);
        factory.setXIncludeAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory;
    }
}
