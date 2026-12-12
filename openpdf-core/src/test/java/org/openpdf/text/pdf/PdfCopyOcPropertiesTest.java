package org.openpdf.text.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;

/**
 * PdfCopy must preserve the /OCProperties catalog dictionary of the source document, so optional
 * content groups ("layers") keep their initial visibility after a copy. Before the fix, a copied
 * document lost /OCProperties entirely and hidden layers became visible.
 */
class PdfCopyOcPropertiesTest {

    private static final String HIDDEN_LAYER_NAME = "hidden";

    @Test
    void copyPreservesOcPropertiesAndHiddenLayerState()
            throws IOException, DocumentException, BadPdfFormatException {
        byte[] sourceBytes = createDocumentWithHiddenLayer();

        PdfReader source = new PdfReader(sourceBytes);
        try {
            assertSourceHasHiddenLayer(source);

            ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
            Document outDocument = new Document();
            PdfCopy copy = new PdfCopy(outDocument, outBytes);
            outDocument.open();
            copy.addPage(copy.getImportedPage(source, 1));
            outDocument.close();

            PdfReader output = new PdfReader(outBytes.toByteArray());
            try {
                assertCopiedDocumentPreservesOcProperties(output);
            } finally {
                output.close();
            }
        } finally {
            source.close();
        }
    }

    /**
     * Creates a one-page document with two optional content groups, one of them initially hidden.
     */
    private byte[] createDocumentWithHiddenLayer() throws IOException, DocumentException {
        Document document = new Document();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, bytes);
        document.open();
        PdfLayer hidden = new PdfLayer(HIDDEN_LAYER_NAME, writer);
        hidden.setOn(false);
        new PdfLayer("visible", writer);

        PdfContentByte cb = writer.getDirectContent();
        cb.beginText();
        cb.setFontAndSize(BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED), 12);
        cb.setTextMatrix(36, 750);
        cb.showText("Always visible");
        cb.endText();
        cb.beginLayer(hidden);
        cb.beginText();
        cb.setTextMatrix(36, 700);
        cb.showText("Only visible when the layer is on");
        cb.endText();
        cb.endLayer();
        document.close();
        return bytes.toByteArray();
    }

    private void assertSourceHasHiddenLayer(PdfReader source) {
        PdfDictionary ocProperties = source.getCatalog().getAsDict(PdfName.OCPROPERTIES);
        assertNotNull(ocProperties, "The source document must carry /OCProperties");
        assertEquals(2, ocProperties.getAsArray(PdfName.OCGS).size());
        PdfArray off = ocProperties.getAsDict(PdfName.D).getAsArray(PdfName.OFF);
        assertEquals(1, off.size());
        assertEquals(HIDDEN_LAYER_NAME, getOcgName(off.getAsIndirectObject(0)));
    }

    private void assertCopiedDocumentPreservesOcProperties(PdfReader output) {
        PdfDictionary ocProperties = output.getCatalog().getAsDict(PdfName.OCPROPERTIES);
        assertNotNull(ocProperties, "PdfCopy must preserve the /OCProperties dictionary of the source catalog");

        PdfArray ocgs = ocProperties.getAsArray(PdfName.OCGS);
        assertNotNull(ocgs);
        assertEquals(2, ocgs.size(), "Both optional content groups must survive the copy");

        PdfDictionary config = ocProperties.getAsDict(PdfName.D);
        assertNotNull(config);
        PdfArray off = config.getAsArray(PdfName.OFF);
        assertNotNull(off, "The initially hidden layer must stay in the /OFF list of the copied document");
        assertEquals(1, off.size());
        assertEquals(HIDDEN_LAYER_NAME, getOcgName(off.getAsIndirectObject(0)),
                "The hidden layer of the copied document must be the same group the source had hidden");

        // The copied page's layer membership must reference the same output object as /OCProperties /OFF,
        // otherwise viewers would see two different groups and could show the hidden content.
        PdfIndirectReference offRef = off.getAsIndirectObject(0);
        PdfDictionary page = output.getPageN(1);
        PdfDictionary resources = page.getAsDict(PdfName.RESOURCES);
        assertNotNull(resources);
        PdfDictionary properties = resources.getAsDict(PdfName.PROPERTIES);
        assertNotNull(properties, "The copied page must keep the /Properties entries of its marked content");
        assertEquals(1, properties.size());
        for (PdfName name : properties.getKeys()) {
            PdfIndirectReference propertyRef = (PdfIndirectReference) properties.get(name);
            assertEquals(offRef.getNumber(), propertyRef.getNumber(),
                    "The page layer membership must point to the same copied OCG object as /OCProperties /OFF");
        }
    }

    private String getOcgName(PdfIndirectReference ref) {
        PdfDictionary ocg = (PdfDictionary) PdfReader.getPdfObject(ref);
        PdfString name = ocg.getAsString(PdfName.NAME);
        return name == null ? null : name.toUnicodeString();
    }
}
