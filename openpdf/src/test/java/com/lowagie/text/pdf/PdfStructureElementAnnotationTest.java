package com.lowagie.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.lowagie.text.Document;
import com.lowagie.text.PageSize;
import com.lowagie.text.Rectangle;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Tests tagging annotations in the structure tree with {@link PdfStructureElement#addAnnotation(PdfAnnotation)}.
 */
class PdfStructureElementAnnotationTest {

    @Test
    void linkAnnotationIsReferencedFromTheStructureTree() throws Exception {
        byte[] pdf = createTaggedPdfWithLink(false);

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary page = reader.getPageN(1);
            PdfDictionary annotation = (PdfDictionary) PdfReader.getPdfObject(
                    page.getAsArray(PdfName.ANNOTS).getPdfObject(0));
            PRIndirectReference annotationRef = (PRIndirectReference) page.getAsArray(PdfName.ANNOTS).getPdfObject(0);
            int structParent = annotation.getAsNumber(PdfName.STRUCTPARENT).intValue();
            int pageStructParents = page.getAsNumber(PdfName.STRUCTPARENTS).intValue();
            assertThat(structParent).isNotEqualTo(pageStructParents);

            PdfDictionary structTreeRoot = reader.getCatalog().getAsDict(PdfName.STRUCTTREEROOT);
            Map<Integer, PdfObject> parentTree = PdfNumberTree.readTree(structTreeRoot.getAsDict(PdfName.PARENTTREE));

            // the StructParent of the annotation maps directly to the Link element, not to an array
            PdfObject linkRef = parentTree.get(structParent);
            assertThat(linkRef).isInstanceOf(PRIndirectReference.class);
            PdfDictionary link = (PdfDictionary) PdfReader.getPdfObject(linkRef);
            assertThat(link.getAsName(PdfName.S)).isEqualTo(PdfName.LINK);

            // the Link element has the marked link text and an OBJR that points to the annotation
            PdfArray kids = link.getAsArray(PdfName.K);
            assertThat(kids.getPdfObject(0).isNumber()).isTrue();
            PdfDictionary objr = kids.getAsDict(1);
            assertThat(objr.getAsName(PdfName.TYPE)).isEqualTo(PdfName.OBJR);
            assertThat(((PRIndirectReference) objr.get(PdfName.OBJ)).getNumber())
                    .isEqualTo(annotationRef.getNumber());
            assertThat(objr.get(PdfName.PG)).isNotNull();

            // the page content still maps to an array of structure elements
            assertThat(PdfReader.getPdfObject(parentTree.get(pageStructParents)).isArray()).isTrue();

            int nextKey = structTreeRoot.getAsNumber(PdfName.PARENTTREENEXTKEY).intValue();
            assertThat(parentTree.keySet()).allMatch(key -> key < nextKey);
        }
    }

    @Test
    void contentCanBeMarkedAfterTheAnnotationIsAdded() throws Exception {
        byte[] pdf = createTaggedPdfWithLink(true);

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary structTreeRoot = reader.getCatalog().getAsDict(PdfName.STRUCTTREEROOT);
            PdfDictionary document = (PdfDictionary) PdfReader.getPdfObject(
                    structTreeRoot.getAsArray(PdfName.K).getPdfObject(0));
            PdfDictionary link = (PdfDictionary) PdfReader.getPdfObject(document.getAsArray(PdfName.K).getPdfObject(0));
            PdfArray kids = link.getAsArray(PdfName.K);
            assertThat(kids.getAsDict(0).getAsName(PdfName.TYPE)).isEqualTo(PdfName.OBJR);
            assertThat(kids.getAsDict(1).getAsName(PdfName.TYPE)).isEqualTo(PdfName.MCR);
        }
    }

    private static byte[] createTaggedPdfWithLink(boolean annotationFirst) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setTagged();
            document.open();

            PdfContentByte cb = writer.getDirectContent();
            PdfStructureElement documentElement = new PdfStructureElement(writer.getStructureTreeRoot(),
                    PdfName.DOCUMENT);
            PdfStructureElement linkElement = new PdfStructureElement(documentElement, PdfName.LINK);

            PdfAnnotation link = PdfAnnotation.createLink(writer, new Rectangle(72, 738, 150, 756),
                    PdfAnnotation.HIGHLIGHT_INVERT, new PdfAction("https://example.org"));
            link.put(PdfName.CONTENTS, new PdfString("Link to example.org"));
            writer.addAnnotation(link);

            if (annotationFirst) {
                linkElement.addAnnotation(link);
            }
            BaseFont font = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            cb.beginMarkedContentSequence(linkElement);
            cb.beginText();
            cb.setFontAndSize(font, 14);
            cb.setTextMatrix(72, 740);
            cb.showText("example.org");
            cb.endText();
            cb.endMarkedContentSequence();
            if (!annotationFirst) {
                linkElement.addAnnotation(link);
            }
        }
        return out.toByteArray();
    }
}
