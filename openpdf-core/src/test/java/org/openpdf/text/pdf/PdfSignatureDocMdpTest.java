package org.openpdf.text.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import org.openpdf.text.DocumentException;
import org.junit.jupiter.api.Test;

/**
 * The DocMDP signature reference dictionary of a certification signature must not contain the
 * object digest entries DigestValue, DigestLocation and DigestMethod. The object digests they
 * carried were removed from the PDF specification in ISO 32000-1 and no conforming reader uses
 * them; ISO 32000-2 marks DigestMethod as deprecated (see the errata
 * pdf-association/pdf-issues#117).
 */
public class PdfSignatureDocMdpTest {

    private static byte[] certifiedDocument(int certificationLevel) throws IOException, DocumentException {
        try (InputStream is = PdfSignatureDocMdpTest.class.getResourceAsStream("/EmptyPage.pdf");
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                PdfReader reader = new PdfReader(is)) {
            PdfStamper stp = PdfStamper.createSignature(reader, baos, null, null, true);
            PdfSignatureAppearance sap = stp.getSignatureAppearance();

            PdfDictionary dic = new PdfDictionary();
            dic.put(PdfName.FILTER, PdfName.ADOBE_PPKLITE);
            Calendar signDate = Calendar.getInstance();
            dic.put(PdfName.M, new PdfDate(signDate));

            sap.setCryptoDictionary(dic);
            sap.setSignDate(signDate);
            sap.setCertificationLevel(certificationLevel);

            Map<PdfName, Integer> exc = new HashMap<>();
            exc.put(PdfName.CONTENTS, 10);
            sap.preClose(exc);

            PdfDictionary update = new PdfDictionary();
            update.put(PdfName.CONTENTS, new PdfString("aaaa").setHexWriting(true));
            sap.close(update);
            return baos.toByteArray();
        }
    }

    private static PdfDictionary readSignatureReference(byte[] document) throws IOException {
        try (PdfReader reader = new PdfReader(new ByteArrayInputStream(document))) {
            PdfDictionary perms = reader.getCatalog().getAsDict(PdfName.PERMS);
            assertNotNull(perms, "The catalog of a certified document has /Perms");
            PdfDictionary docMdp = perms.getAsDict(new PdfName("DocMDP"));
            assertNotNull(docMdp, "/Perms has the /DocMDP signature dictionary");
            PdfArray references = docMdp.getAsArray(PdfName.REFERENCE);
            assertNotNull(references, "The /DocMDP signature dictionary has /Reference");
            assertEquals(1, references.size());
            return references.getAsDict(0);
        }
    }

    @Test
    void signatureReferenceHasNoObjectDigestEntries() throws IOException, DocumentException {
        PdfDictionary reference = readSignatureReference(certifiedDocument(2));
        assertNull(reference.get(new PdfName("DigestValue")));
        assertNull(reference.get(new PdfName("DigestLocation")));
        assertNull(reference.get(new PdfName("DigestMethod")));
    }

    @Test
    void signatureReferenceKeepsItsStandardEntries() throws IOException, DocumentException {
        PdfDictionary reference = readSignatureReference(certifiedDocument(2));
        assertEquals(PdfName.SIGREF, reference.getAsName(PdfName.TYPE));
        assertEquals(PdfName.DOCMDP, reference.getAsName(PdfName.TRANSFORMMETHOD));
        assertNotNull(reference.get(PdfName.DATA), "The SigRef dictionary has /Data");

        PdfDictionary transformParams = reference.getAsDict(PdfName.TRANSFORMPARAMS);
        assertNotNull(transformParams);
        assertEquals(PdfName.TRANSFORMPARAMS, transformParams.getAsName(PdfName.TYPE));
        assertEquals(new PdfNumber(2), transformParams.get(PdfName.P));
        assertEquals(new PdfName("1.2"), transformParams.getAsName(PdfName.V));
    }

    @Test
    void signatureOfANonCertifiedDocumentHasNoReference() throws IOException, DocumentException {
        try (PdfReader reader = new PdfReader(new ByteArrayInputStream(certifiedDocument(
                PdfSignatureAppearance.NOT_CERTIFIED)))) {
            PdfDictionary perms = reader.getCatalog().getAsDict(PdfName.PERMS);
            if (perms != null) {
                assertFalse(perms.contains(new PdfName("DocMDP")),
                        "A non-certified signature writes no /DocMDP entry");
            }
        }
    }

    @Test
    void dataOfTheSignatureReferenceIsTheCatalog() throws IOException, DocumentException {
        byte[] document = certifiedDocument(2);
        try (PdfReader reader = new PdfReader(new ByteArrayInputStream(document))) {
            PdfDictionary reference = readSignatureReference(document);
            PdfObject data = reference.get(PdfName.DATA);
            assertNotNull(data);
            assertEquals(PdfObject.INDIRECT, data.type(), "/Data references the catalog");
            PdfObject dataObject = reader.getPdfObjectRelease((PdfIndirectReference) data);
            assertEquals(PdfName.CATALOG, ((PdfDictionary) dataObject).getAsName(PdfName.TYPE));
        }
    }
}
