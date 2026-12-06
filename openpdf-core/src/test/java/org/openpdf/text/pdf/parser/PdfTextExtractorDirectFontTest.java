package org.openpdf.text.pdf.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

/**
 * The /Font dictionary of the resources maps a font name to a font dictionary, which is usually an indirect object
 * but may also be a direct object. Text is extracted with a direct font dictionary as with an indirect one.
 */
class PdfTextExtractorDirectFontTest {

    /** A one-page document whose font dictionaries are written directly in the resources of the page. */
    private static PdfReader readerWithDirectFonts(String text) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph(text));
        document.close();

        PdfReader reader = new PdfReader(out.toByteArray());
        PdfDictionary fonts = reader.getPageN(1).getAsDict(PdfName.RESOURCES).getAsDict(PdfName.FONT);
        for (PdfName name : fonts.getKeys()) {
            fonts.put(name, fonts.getAsDict(name));
        }
        return reader;
    }

    @Test
    void extractTextWithADirectFontDictionary() throws Exception {
        try (PdfReader reader = readerWithDirectFonts("Hello direct font")) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEqualTo("Hello direct font");
        }
    }

    @Test
    void locateTextWithADirectFontDictionary() throws Exception {
        try (PdfReader reader = readerWithDirectFonts("Hello direct font")) {
            assertThat(new PdfTextLocator(reader).searchPage(1, "direct")).hasSize(1);
        }
    }
}
