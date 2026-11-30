package org.openpdf.text.xml;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.pdf.PdfWriter;
import org.xml.sax.InputSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The SAX parsers in this package already ignore external entities. These tests check that they do not fetch an
 * external DTD either, which would let an XML document make requests to arbitrary hosts (blind SSRF).
 */
class XmlParserExternalDtdTest {

    private HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().toString());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void xmlParserDoesNotFetchExternalDtd() throws Exception {
        String xml = """
                <?xml version="1.0"?>
                <!DOCTYPE itext SYSTEM "%s">
                <itext><paragraph>hello</paragraph></itext>""".formatted(url("/itext.dtd"));
        Document document = new Document();
        PdfWriter.getInstance(document, new ByteArrayOutputStream());

        XmlParser.parse(document, new InputSource(new StringReader(xml)));

        assertThat(requests).isEmpty();
    }

    @Test
    void tagMapDoesNotFetchExternalDtd() {
        String xml = """
                <?xml version="1.0"?>
                <!DOCTYPE tagmap SYSTEM "%s">
                <tagmap><tag name="p" alias="paragraph"/></tagmap>""".formatted(url("/tagmap.dtd"));

        TagMap tagMap = new TagMap(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        assertThat(tagMap).isNotEmpty();
        assertThat(requests).isEmpty();
    }

    private String url(String path) {
        return "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + path;
    }
}
