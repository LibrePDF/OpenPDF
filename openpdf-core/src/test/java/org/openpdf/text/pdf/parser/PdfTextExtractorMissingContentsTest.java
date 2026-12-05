package org.openpdf.text.pdf.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PRIndirectReference;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNull;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

/**
 * A page without content is empty. The /Contents entry is optional, and a reference to an object that does not exist
 * is the null object. Text is extracted from such a page, and from content of the wrong type, as from an empty page.
 */
class PdfTextExtractorMissingContentsTest {

    /** A one-page document whose /Contents entry is replaced by the given object, or removed if it is null. */
    private static PdfReader readerWithContents(PdfObject contents) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("Placeholder"));
        document.close();

        PdfReader reader = new PdfReader(out.toByteArray());
        PdfDictionary page = reader.getPageN(1);
        if (contents == null) {
            page.remove(PdfName.CONTENTS);
        } else {
            page.put(PdfName.CONTENTS, contents);
        }
        return reader;
    }

    @Test
    void pageWithoutContents() throws Exception {
        try (PdfReader reader = readerWithContents(null)) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEmpty();
            assertThat(new PdfTextLocator(reader).searchPage(1, "Placeholder")).isEmpty();
        }
    }

    @Test
    void contentsReferringToAMissingObject() throws Exception {
        try (PdfReader reader = readerWithContents(null)) {
            reader.getPageN(1).put(PdfName.CONTENTS, new PRIndirectReference(reader, reader.getXrefSize() + 10));
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEmpty();
            assertThat(new PdfTextLocator(reader).searchPage(1, "Placeholder")).isEmpty();
        }
    }

    @Test
    void contentsReferringToTheNullObject() throws Exception {
        try (PdfReader reader = readerWithContents(null)) {
            reader.getPageN(1).put(PdfName.CONTENTS, reader.addPdfObject(PdfNull.PDFNULL));
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEmpty();
            assertThat(new PdfTextLocator(reader).searchPage(1, "Placeholder")).isEmpty();
        }
    }

    @Test
    void contentsOfTheWrongType() throws Exception {
        try (PdfReader reader = readerWithContents(new PdfNumber(42))) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEmpty();
            assertThat(new PdfTextLocator(reader).searchPage(1, "Placeholder")).isEmpty();
        }
    }

    @Test
    void contentsArrayWithANullElement() throws Exception {
        try (PdfReader reader = readerWithContents(null)) {
            PdfArray contents = new PdfArray();
            contents.add(PdfNull.PDFNULL);
            reader.getPageN(1).put(PdfName.CONTENTS, contents);
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isBlank();
            assertThat(new PdfTextLocator(reader).searchPage(1, "Placeholder")).isEmpty();
        }
    }
}
