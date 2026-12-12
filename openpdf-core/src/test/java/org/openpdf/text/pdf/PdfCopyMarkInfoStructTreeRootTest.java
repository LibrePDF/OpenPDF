package org.openpdf.text.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;

/**
 * PdfCopy must preserve the /MarkInfo dictionary and the /StructTreeRoot of a tagged source document,
 * so the output of a merge stays PDF/A compliant. Before the fix, a copied document lost both catalog
 * entries, which the PDF/A validator reports as "The key MarkInfo is required but missing" and
 * "The key StructTreeRoot is required but missing".
 */
class PdfCopyMarkInfoStructTreeRootTest {

    @Test
    void copyPreservesMarkInfoAndStructTreeRoot()
            throws IOException, DocumentException, BadPdfFormatException {
        byte[] sourceBytes = createTaggedDocument();

        PdfReader source = new PdfReader(sourceBytes);
        try {
            assertSourceIsTagged(source);

            ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
            Document outDocument = new Document();
            PdfCopy copy = new PdfCopy(outDocument, outBytes);
            outDocument.open();
            copy.addPage(copy.getImportedPage(source, 1));
            outDocument.close();

            PdfReader output = new PdfReader(outBytes.toByteArray());
            try {
                assertCopiedDocumentPreservesTagging(output);
            } finally {
                output.close();
            }
        } finally {
            source.close();
        }
    }

    @Test
    void copyOfUntaggedDocumentDoesNotGainMarkInfoOrStructTreeRoot()
            throws IOException, DocumentException, BadPdfFormatException {
        byte[] sourceBytes = createUntaggedDocument();

        PdfReader source = new PdfReader(sourceBytes);
        try {
            ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
            Document outDocument = new Document();
            PdfCopy copy = new PdfCopy(outDocument, outBytes);
            outDocument.open();
            copy.addPage(copy.getImportedPage(source, 1));
            outDocument.close();

            PdfReader output = new PdfReader(outBytes.toByteArray());
            try {
                assertNull(output.getCatalog().get(PdfName.MARKINFO),
                        "A copy of an untagged document must not gain /MarkInfo");
                assertNull(output.getCatalog().get(PdfName.STRUCTTREEROOT),
                        "A copy of an untagged document must not gain /StructTreeRoot");
            } finally {
                output.close();
            }
        } finally {
            source.close();
        }
    }

    /**
     * Creates a one-page document that is marked for tagging and carries one structure element
     * (/Span) holding the marked-content identifier of the page text.
     */
    private byte[] createTaggedDocument() throws IOException, DocumentException {
        Document document = new Document();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, bytes);
        writer.setTagged();
        document.open();
        PdfStructureElement span = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.SPAN);

        PdfContentByte cb = writer.getDirectContent();
        cb.beginMarkedContentSequence(span);
        cb.beginText();
        cb.setFontAndSize(BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED), 12);
        cb.setTextMatrix(36, 750);
        cb.showText("Tagged text");
        cb.endText();
        cb.endMarkedContentSequence();
        document.close();
        return bytes.toByteArray();
    }

    /**
     * Creates the same one-page document without tagging.
     */
    private byte[] createUntaggedDocument() throws IOException, DocumentException {
        Document document = new Document();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, bytes);
        document.open();
        PdfContentByte cb = writer.getDirectContent();
        cb.beginText();
        cb.setFontAndSize(BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED), 12);
        cb.setTextMatrix(36, 750);
        cb.showText("Untagged text");
        cb.endText();
        document.close();
        return bytes.toByteArray();
    }

    private void assertSourceIsTagged(PdfReader source) {
        PdfDictionary markInfo = source.getCatalog().getAsDict(PdfName.MARKINFO);
        assertNotNull(markInfo, "The source document must carry /MarkInfo");
        assertEquals(PdfBoolean.PDFTRUE, markInfo.get(PdfName.MARKED),
                "The source document must be marked");

        PdfIndirectReference structTreeRootRef = (PdfIndirectReference) source.getCatalog().get(PdfName.STRUCTTREEROOT);
        assertNotNull(structTreeRootRef, "The source document must carry /StructTreeRoot");
        PdfDictionary structTreeRoot = (PdfDictionary) PdfReader.getPdfObject(structTreeRootRef);
        assertEquals(1, structTreeRoot.getAsArray(PdfName.K).size(),
                "The source structure tree must hold the one structure element");
    }

    private void assertCopiedDocumentPreservesTagging(PdfReader output) {
        PdfDictionary markInfo = output.getCatalog().getAsDict(PdfName.MARKINFO);
        assertNotNull(markInfo, "PdfCopy must preserve the /MarkInfo dictionary of the source catalog");
        assertEquals(PdfBoolean.PDFTRUE, markInfo.get(PdfName.MARKED),
                "The copied document must stay marked");

        PdfIndirectReference structTreeRootRef = (PdfIndirectReference) output.getCatalog().get(PdfName.STRUCTTREEROOT);
        assertNotNull(structTreeRootRef, "PdfCopy must preserve the /StructTreeRoot of the source catalog");
        PdfDictionary structTreeRoot = (PdfDictionary) PdfReader.getPdfObject(structTreeRootRef);

        // The structure element survives the copy with its type and marked-content identifier.
        PdfArray kids = structTreeRoot.getAsArray(PdfName.K);
        assertNotNull(kids, "The copied /StructTreeRoot must keep its kids");
        assertEquals(1, kids.size(), "The copied structure tree must hold the one structure element");
        PdfIndirectReference elemRef = kids.getAsIndirectObject(0);
        PdfDictionary elem = (PdfDictionary) PdfReader.getPdfObject(elemRef);
        assertEquals(PdfName.SPAN, elem.get(PdfName.S), "The structure type must survive the copy");
        assertEquals(0, elem.getAsNumber(PdfName.K).intValue(), "The marked-content identifier must survive the copy");

        // The /P of the root element must point back to the copied /StructTreeRoot object, not to a
        // second copy of it, otherwise the tree would be torn apart in the output.
        PRIndirectReference parentRef = (PRIndirectReference) elem.get(PdfName.P);
        assertEquals(structTreeRootRef.getNumber(), parentRef.getNumber(),
                "The structure element must reference the copied /StructTreeRoot object");

        // The /Pg of the structure element must reference the page object of the output, otherwise
        // the logical structure would point at a page that is not part of the copied document.
        PRIndirectReference pgRef = (PRIndirectReference) elem.get(PdfName.PG);
        assertEquals(output.getPageOrigRef(1).getNumber(), pgRef.getNumber(),
                "The structure element must reference the copied page object of the output");
        assertEquals(PdfName.PAGE, ((PdfDictionary) PdfReader.getPdfObject(pgRef)).get(PdfName.TYPE));

        // The parent tree that maps page marked-content identifiers to structure elements survives too.
        assertNotNull(structTreeRoot.get(PdfName.PARENTTREE),
                "PdfCopy must preserve the /ParentTree of the source structure tree");
        assertNotNull(structTreeRoot.get(PdfName.PARENTTREENEXTKEY),
                "PdfCopy must preserve the /ParentTreeNextKey of the source structure tree");
        PdfArray nums = structTreeRoot.getAsDict(PdfName.PARENTTREE).getAsArray(PdfName.NUMS);
        assertNotNull(nums, "The copied /ParentTree must keep its /Nums");
        assertEquals(0, nums.getAsNumber(0).intValue(), "The parent tree must keep the page's key");
        PdfArray pageElemRefs = (PdfArray) PdfReader.getPdfObject(nums.getAsIndirectObject(1));
        assertEquals(1, pageElemRefs.size(), "The page's parent tree entry must hold the structure element");
        assertEquals(elemRef.getNumber(), pageElemRefs.getAsIndirectObject(0).getNumber(),
                "The parent tree must map the page's marked-content identifier to the copied structure element");
    }
}
