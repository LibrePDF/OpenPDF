package org.openpdf.text.xml;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.Document;
import org.openpdf.text.pdf.PdfWriter;
import org.xml.sax.InputSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * The SAX parsers in this package already ignore external entities. These tests check that they do not load an
 * external DTD either, which would let an XML document make requests to arbitrary hosts (blind SSRF).
 *
 * <p>The document type declaration of each test names a DTD that is not well-formed. A parser that loads it fails,
 * a parser that leaves it alone reads the document.
 */
class XmlParserExternalDtdTest {

    @TempDir
    Path tempDir;

    @Test
    void xmlParserDoesNotLoadExternalDtd() throws Exception {
        String xml = """
                <?xml version="1.0"?>
                <!DOCTYPE itext SYSTEM "%s">
                <itext><paragraph>hello</paragraph></itext>""".formatted(brokenDtd("itext.dtd"));
        Document document = new Document();
        PdfWriter.getInstance(document, new ByteArrayOutputStream());

        assertThatCode(() -> XmlParser.parse(document, new InputSource(new StringReader(xml))))
                .doesNotThrowAnyException();
    }

    @Test
    void tagMapDoesNotLoadExternalDtd() throws Exception {
        String xml = """
                <?xml version="1.0"?>
                <!DOCTYPE tagmap SYSTEM "%s">
                <tagmap><tag name="p" alias="paragraph"/></tagmap>""".formatted(brokenDtd("tagmap.dtd"));

        TagMap tagMap = new TagMap(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        assertThat(tagMap).isNotEmpty();
    }

    /**
     * Writes a DTD that no parser can read, and returns its URL.
     */
    private String brokenDtd(String name) throws IOException {
        Path dtd = tempDir.resolve(name);
        Files.writeString(dtd, "<!ELEMENT");
        return dtd.toUri().toString();
    }
}
