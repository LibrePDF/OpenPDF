package org.openpdf.text.html;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.ExceptionConverter;

/**
 * What {@link HtmlParser} does with attribute values, with input that it cannot read, and with document type
 * declarations.
 */
class HtmlParserInputTest {

    /**
     * Parses HTML into a document and writes that document as HTML again.
     */
    private static String roundTrip(String html) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        HtmlWriter.getInstance(document, out);
        document.open();
        HtmlParser.parse(document, new StringReader(html));
        document.close();
        return out.toString(StandardCharsets.UTF_8);
    }

    @Test
    void keepsTheCaseOfReferencesOfTagsWithoutPeer() {
        // "anchor" is a tag of the library itself and has no entry in the map of HTML tags
        String html = roundTrip("<html><body><p><anchor reference=\"http://example.com/Path?Q=Value\" "
                + "name=\"TopOfPage\">Link</anchor></p></body></html>");

        assertThat(html).contains(" href=\"http://example.com/Path?Q=Value\"");
        assertThat(html).contains(" name=\"TopOfPage\"");
    }

    @Test
    void keepsTheCaseOfReferencesOfHtmlTags() {
        String html = roundTrip(
                "<html><body><p><a href=\"http://example.com/Path?Q=Value\">Link</a></p></body></html>");

        assertThat(html).contains(" href=\"http://example.com/Path?Q=Value\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"thick", "", " ", "1px", "0x1", "NaN"})
    void readsTableWhoseBorderIsNotANumber(String border) {
        String html = "<html><body><table border=\"" + border + "\"><tr><td>cell</td></tr></table></body></html>";

        assertThat(roundTrip(html)).contains("cell");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<html><body><p>not closed</body></html>",
            "<html><body><td>cell without table</td></body></html>",
            "<html><body><tr><td>row without table</td></tr></body></html>",
            "<html><body><li>item without list</li></body></html>",
            "<html><body><table><p>text</p></table></body></html>",
            "<html><body><table width=\"wide\"><tr><td>cell</td></tr></table></body></html>",
            "<html><body><font size=\"big\">text</font></body></html>",
            "<html><body><img src=\"no-such-file.png\" /></body></html>",
            "<html><body>&nbsp;</body></html>",
            "not html at all"})
    void inputThatCannotBeReadEndsInOneKindOfException(String html) {
        try {
            roundTrip(html);
        } catch (RuntimeException e) {
            assertThat(e).isInstanceOf(ExceptionConverter.class);
        }
    }

    @Test
    void doesNotLoadTheDtdOfADocumentTypeDeclaration() throws IOException {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        try {
            String dtd = "http://127.0.0.1:" + server.getAddress().getPort() + "/xhtml1-strict.dtd";
            String html = "<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.0 Strict//EN\" \"" + dtd + "\">"
                    + "<html><body><p>text</p></body></html>";

            assertThat(roundTrip(html)).contains("text");
            assertThat(requests).hasValue(0);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void doesNotReadFilesThroughExternalEntities() {
        String html = "<!DOCTYPE html [<!ENTITY file SYSTEM \"file:///etc/passwd\">]>"
                + "<html><body><p>start &file; end</p></body></html>";

        assertThatCode(() -> assertThat(roundTrip(html)).doesNotContain("root:")).doesNotThrowAnyException();
    }

    @Test
    void stopsAtEntitiesThatExpandWithoutEnd() {
        StringBuilder html = new StringBuilder("<!DOCTYPE html [<!ENTITY e0 \"expand\">");
        for (int k = 1; k <= 12; k++) {
            String previous = "&e" + (k - 1) + ";";
            html.append("<!ENTITY e").append(k).append(" \"").append(previous.repeat(10)).append("\">");
        }
        html.append("]><html><body><p>&e12;</p></body></html>");

        assertTimeoutPreemptively(Duration.ofSeconds(20), () ->
                assertThatThrownBy(() -> roundTrip(html.toString())).isInstanceOf(ExceptionConverter.class));
    }
}
