package org.openpdf.util;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Creates and resolves {@link URL}s with {@link URI}, instead of the deprecated constructors of {@link URL}.
 * <p>
 * The URLs in HTML and CSS are often not strictly valid, for example a path with a space or a backslash. Where
 * {@link URI} rejects such a URL, the characters it does not allow are percent-encoded, so that the URLs that the
 * constructors of {@link URL} accepted are still accepted. Relative URLs are also resolved against a {@code jar:} URL,
 * for example a stylesheet on the class path.
 *
 * @since 4.0.1
 */
public final class UrlUtil {

    private static final String UNSAFE_CHARACTERS = " \"<>\\^`{|}";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private UrlUtil() {
    }

    /**
     * Creates an absolute URL.
     *
     * @param spec the URL
     * @return the URL
     * @throws MalformedURLException if {@code spec} is not an absolute URL or has no known protocol
     */
    public static URL toURL(String spec) throws MalformedURLException {
        return toURL(toURI(spec), spec);
    }

    /**
     * Resolves a URL against a base URL, as {@code new URL(base, spec)} did.
     *
     * @param base the base URL
     * @param spec the URL to resolve, absolute or relative
     * @return the resolved URL
     * @throws MalformedURLException if the URLs cannot be resolved to an absolute URL with a known protocol
     */
    public static URL resolve(URL base, String spec) throws MalformedURLException {
        URI reference = toURI(spec);
        if (reference.isAbsolute()) {
            return toURL(reference, spec);
        }
        String baseUrl = base.toExternalForm();
        if (spec.isEmpty()) {
            return toURL(baseUrl);
        }
        int entry = baseUrl.indexOf("!/");
        if (entry >= 0 && baseUrl.regionMatches(true, 0, "jar:", 0, 4)) {
            // jar:file:/a.jar!/path: the path of the entry is resolved, as URI cannot resolve an opaque URI
            String archive = baseUrl.substring(0, entry + 1);
            return toURL(archive + toURI(baseUrl.substring(entry + 1)).resolve(reference));
        }
        URI baseUri = toURI(baseUrl);
        if (baseUri.isOpaque() && "file".equalsIgnoreCase(baseUri.getScheme())) {
            // file:C:/dir/page.html
            baseUri = toURI("file:/" + baseUri.getSchemeSpecificPart());
        }
        if (baseUri.isOpaque()) {
            throw new MalformedURLException("Cannot resolve " + spec + " against " + baseUrl);
        }
        URI resolved = baseUri.resolve(reference);
        return toURL(resolved, resolved.toString());
    }

    /**
     * Resolves a URL against a base URL.
     *
     * @param base the base URL
     * @param spec the URL to resolve, absolute or relative
     * @return the resolved URL
     * @throws MalformedURLException if the URLs cannot be resolved to an absolute URL with a known protocol
     * @see #resolve(URL, String)
     */
    public static URL resolve(String base, String spec) throws MalformedURLException {
        return resolve(toURL(base), spec);
    }

    private static URL toURL(URI uri, String spec) throws MalformedURLException {
        if (!uri.isAbsolute()) {
            throw new MalformedURLException("no protocol: " + spec);
        }
        try {
            return uri.toURL();
        } catch (IllegalArgumentException e) {
            throw malformed(spec, e);
        }
    }

    private static URI toURI(String spec) throws MalformedURLException {
        try {
            return new URI(spec);
        } catch (URISyntaxException _) {
            try {
                return new URI(encodeUnsafeCharacters(spec));
            } catch (URISyntaxException e) {
                throw malformed(spec, e);
            }
        }
    }

    /**
     * Percent-encodes the characters that a URI does not allow: spaces, control characters, non-ASCII characters,
     * the characters {@code " < > \ ^ ` { | }}, a {@code %} that does not start an escape, a second {@code #}
     * and square brackets after the host.
     */
    static String encodeUnsafeCharacters(String spec) {
        int authority = spec.indexOf("://");
        int pathStart = authority < 0 ? 0 : spec.indexOf('/', authority + 3);
        if (pathStart < 0) {
            pathStart = spec.length();
        }
        StringBuilder result = new StringBuilder(spec.length() + 16);
        boolean fragment = false;
        for (int i = 0; i < spec.length(); i++) {
            char c = spec.charAt(i);
            boolean encode;
            if (c == '%') {
                encode = i + 2 >= spec.length() || !isHex(spec.charAt(i + 1)) || !isHex(spec.charAt(i + 2));
            } else if (c == '#') {
                encode = fragment;
                fragment = true;
            } else if (c == '[' || c == ']') {
                encode = i >= pathStart;
            } else {
                encode = c <= 0x20 || c >= 0x7F || UNSAFE_CHARACTERS.indexOf(c) >= 0;
            }
            if (!encode) {
                result.append(c);
                continue;
            }
            int end = Character.isHighSurrogate(c) && i + 1 < spec.length() ? i + 2 : i + 1;
            for (byte b : spec.substring(i, end).getBytes(StandardCharsets.UTF_8)) {
                result.append('%').append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
            }
            i = end - 1;
        }
        return result.toString();
    }

    private static boolean isHex(char c) {
        return Character.digit(c, 16) >= 0 && c < 0x80;
    }

    private static MalformedURLException malformed(String spec, Exception cause) {
        MalformedURLException exception = new MalformedURLException(cause.getMessage() + ": " + spec);
        exception.initCause(cause);
        return exception;
    }
}
