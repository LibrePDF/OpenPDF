package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;

/**
 * The interactive form may be a direct object in the document catalog, as LibreOffice writes it.
 */
class PdfCopyDirectAcroFormTest {

    @Test
    void pdfCopyKeepsDirectForm() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        assertFormIsCopied(document, new PdfCopy(document, out), out);
    }

    @Test
    void pdfSmartCopyKeepsDirectForm() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        assertFormIsCopied(document, new PdfSmartCopy(document, out), out);
    }

    private static void assertFormIsCopied(Document document, PdfCopy copy, ByteArrayOutputStream out)
            throws Exception {
        // this file was exported from LibreOffice
        try (InputStream input = PdfCopyDirectAcroFormTest.class.getResourceAsStream("/test_flattening_form.pdf");
                PdfReader source = new PdfReader(input)) {
            assertThat(source.getCatalog().get(PdfName.ACROFORM).isDictionary()).isTrue();

            document.open();
            for (int page = 1; page <= source.getNumberOfPages(); page++) {
                copy.addPage(copy.getImportedPage(source, page));
            }
            copy.copyAcroForm(source);
            document.close();

            try (PdfReader result = new PdfReader(out.toByteArray())) {
                assertThat(source.getAcroFields().getAllFields()).isNotEmpty();
                assertThat(result.getAcroFields().getAllFields().keySet())
                        .isEqualTo(source.getAcroFields().getAllFields().keySet());

                PdfArray fields = result.getCatalog().getAsDict(PdfName.ACROFORM).getAsArray(PdfName.FIELDS);
                assertThat(fields.size())
                        .isEqualTo(source.getCatalog().getAsDict(PdfName.ACROFORM).getAsArray(PdfName.FIELDS).size());
                PdfArray annotations = result.getPageN(1).getAsArray(PdfName.ANNOTS);
                assertThat(annotations.getElements())
                        .as("the form and the page share the first field")
                        .extracting(PdfObject::toString)
                        .contains(fields.getAsIndirectObject(0).toString());
            }
        }
    }
}
