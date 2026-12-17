package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;

/**
 * Tests the structure destinations of PDF 2.0 that {@link PdfWriter} writes for the named destinations of tagged
 * content in a PDF/UA-2 document.
 */
class PdfStructureDestinationTest {

    @Test
    void pdfUA2WritesAStructureDestinationForTheDestinationOfATaggedChunk() throws Exception {
        byte[] pdf = createPdf(PdfWriter.PDFUA2, (document, writer, cb, root) -> {
            PdfStructureElement paragraph = element(root, "Target paragraph");
            cb.beginMarkedContentSequence(paragraph);
            ColumnText column = new ColumnText(cb);
            column.setSimpleColumn(new Phrase(new Chunk("The target").setLocalDestination("target")), 72, 400, 500,
                    500, 14, Element.ALIGN_LEFT);
            column.go();
            cb.endMarkedContentSequence();
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary destination = (PdfDictionary) namedDestination(reader, "target");
            PdfArray pageDestination = destination.getAsArray(PdfName.D);
            PdfArray structureDestination = destination.getAsArray(PdfName.SD);

            assertThat(pageDestination.getAsIndirectObject(0).getNumber())
                    .isEqualTo(reader.getPageOrigRef(1).getNumber());
            assertThat(parameters(pageDestination)).hasSize(4).first().isEqualTo("/XYZ");
            assertThat(structureDestination.getPdfObject(0).isIndirect()).isTrue();
            assertThat(title(structureDestination.getAsDict(0))).isEqualTo("Target paragraph");
            assertThat(structureDestination.getAsDict(0).getAsName(PdfName.TYPE)).isEqualTo(new PdfName("StructElem"));
            assertThat(parameters(structureDestination)).isEqualTo(parameters(pageDestination));
        }
    }

    @Test
    void pdfUA2UsesTheInnermostStructureElementThatIsOpen() throws Exception {
        byte[] pdf = createPdf(PdfWriter.PDFUA2, (document, writer, cb, root) -> {
            cb.beginMarkedContentSequence(element(root, "Outer"));
            cb.localDestination("outer", new PdfDestination(PdfDestination.FITH, 700));
            cb.beginMarkedContentSequence(element(root, "Inner"));
            cb.localDestination("inner", new PdfDestination(PdfDestination.FIT));
            // a marked content sequence without a structure element
            cb.beginMarkedContentSequence(PdfName.SPAN);
            cb.localDestination("span", new PdfDestination(PdfDestination.FITR, 10, 20, 30, 40));
            cb.endMarkedContentSequence();
            cb.endMarkedContentSequence();
            cb.localDestination("outerAgain", new PdfDestination(PdfDestination.XYZ, -1, 500, 0));
            cb.endMarkedContentSequence();
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(structureDestination(reader, "outer")).containsExactly("Outer", "/FitH", "700");
            assertThat(structureDestination(reader, "inner")).containsExactly("Inner", "/Fit");
            assertThat(structureDestination(reader, "span")).containsExactly("Inner", "/FitR", "10", "20", "30", "40");
            assertThat(structureDestination(reader, "outerAgain")).containsExactly("Outer", "/XYZ", "null", "500", "0");
        }
    }

    @Test
    void pdfUA2KeepsThePageDestinationOfContentThatIsNotTagged() throws Exception {
        byte[] pdf = createPdf(PdfWriter.PDFUA2, (document, writer, cb, root) -> {
            cb.beginMarkedContentSequence(element(root, "Paragraph"));
            cb.endMarkedContentSequence();
            cb.localDestination("afterTheSequence", new PdfDestination(PdfDestination.FIT));
            writer.addNamedDestination("addedToTheWriter", 1, new PdfDestination(PdfDestination.FIT));
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(parameters((PdfArray) namedDestination(reader, "afterTheSequence"))).containsExactly("/Fit");
            assertThat(parameters((PdfArray) namedDestination(reader, "addedToTheWriter"))).containsExactly("/Fit");
        }
    }

    @Test
    void pdfUA2LocalGotoAndOpenActionGoToTheDestinationByName() throws Exception {
        byte[] pdf = createPdf(PdfWriter.PDFUA2, (document, writer, cb, root) -> {
            writer.setOpenAction("target");
            // the link is written before the destination is known
            cb.localGoto("target", 72, 700, 200, 720);
            document.newPage();
            cb.beginMarkedContentSequence(element(root, "Target paragraph"));
            cb.localDestination("target", new PdfDestination(PdfDestination.FIT));
            cb.endMarkedContentSequence();
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary link = reader.getPageN(1).getAsArray(PdfName.ANNOTS).getAsDict(0).getAsDict(PdfName.A);
            PdfDictionary openAction = reader.getCatalog().getAsDict(PdfName.OPENACTION);

            assertThat(link.getAsName(PdfName.S)).isEqualTo(PdfName.GOTO);
            assertThat(link.getAsString(PdfName.D)).hasToString("target");
            assertThat(openAction.getAsName(PdfName.S)).isEqualTo(PdfName.GOTO);
            assertThat(openAction.getAsString(PdfName.D)).hasToString("target");
            assertThat(structureDestination(reader, "target")).containsExactly("Target paragraph", "/Fit");
        }
    }

    @Test
    void pdfUA2NamedDestinationWithStructureDestinationIsReadAsPageDestination() throws Exception {
        byte[] pdf = createPdf(PdfWriter.PDFUA2, (document, writer, cb, root) -> {
            cb.beginMarkedContentSequence(element(root, "Target paragraph"));
            cb.localDestination("target", new PdfDestination(PdfDestination.FITH, 700));
            cb.endMarkedContentSequence();
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            Map<Object, Object> destinations = SimpleNamedDestination.getNamedDestination(reader, false);

            assertThat(destinations).containsEntry("target", "1 FitH 700");
        }
    }

    @Test
    void pdfUA1KeepsPageDestinations() throws Exception {
        assertPageDestinations(createTaggedDestinationAndLocalGoto(PdfWriter.PDFUA1));
    }

    @Test
    void taggedPdf20WithoutPdfUAKeepsPageDestinations() throws Exception {
        assertPageDestinations(createTaggedDestinationAndLocalGoto(PdfWriter.PDFUANONE));
    }

    private static byte[] createTaggedDestinationAndLocalGoto(int pdfUAConformance) throws Exception {
        return createPdf(pdfUAConformance, (document, writer, cb, root) -> {
            writer.setOpenAction("target");
            cb.localGoto("target", 72, 700, 200, 720);
            cb.beginMarkedContentSequence(element(root, "Target paragraph"));
            cb.localDestination("target", new PdfDestination(PdfDestination.FIT));
            cb.endMarkedContentSequence();
        });
    }

    private static void assertPageDestinations(byte[] pdf) throws Exception {
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfDictionary link = reader.getPageN(1).getAsArray(PdfName.ANNOTS).getAsDict(0).getAsDict(PdfName.A);
            PdfDictionary openAction = reader.getCatalog().getAsDict(PdfName.OPENACTION);

            assertThat(parameters((PdfArray) namedDestination(reader, "target"))).containsExactly("/Fit");
            assertThat(parameters(link.getAsArray(PdfName.D))).containsExactly("/Fit");
            assertThat(link.get(PdfName.SD)).isNull();
            assertThat(parameters(openAction.getAsArray(PdfName.D))).containsExactly("/Fit");
        }
    }

    private static PdfStructureElement element(PdfStructureElement parent, String title) {
        PdfStructureElement element = new PdfStructureElement(parent, PdfName.P);
        element.put(PdfName.T, new PdfString(title));
        return element;
    }

    private static String title(PdfDictionary structureElement) {
        return structureElement.getAsString(PdfName.T).toUnicodeString();
    }

    /**
     * Gets the title of the structure element and the parameters of the structure destination of a named destination.
     */
    private static List<String> structureDestination(PdfReader reader, String name) {
        PdfArray structureDestination = ((PdfDictionary) namedDestination(reader, name)).getAsArray(PdfName.SD);
        List<String> result = parameters(structureDestination);
        result.addFirst(title(structureDestination.getAsDict(0)));
        return result;
    }

    /**
     * Gets the elements of a destination after its page or structure element.
     */
    private static List<String> parameters(PdfArray destination) {
        List<String> parameters = new ArrayList<>();
        for (int k = 1; k < destination.size(); ++k) {
            parameters.add(destination.getPdfObject(k).toString());
        }
        return parameters;
    }

    /**
     * Gets the value of a named destination in the name tree of the catalog.
     */
    private static PdfObject namedDestination(PdfReader reader, String name) {
        PdfArray names = reader.getCatalog().getAsDict(PdfName.NAMES).getAsDict(PdfName.DESTS)
                .getAsArray(PdfName.NAMES);
        for (int k = 0; k < names.size(); k += 2) {
            if (name.equals(names.getAsString(k).toString())) {
                return names.getDirectObject(k + 1);
            }
        }
        throw new AssertionError("No named destination " + name);
    }

    private static byte[] createPdf(int pdfUAConformance, Content content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            if (pdfUAConformance == PdfWriter.PDFUANONE) {
                writer.setPdfVersion(PdfWriter.VERSION_2_0);
                writer.setTagged();
            } else {
                writer.setPDFUAConformance(pdfUAConformance);
                writer.setLanguage("en");
            }
            document.addTitle("Structure destinations");
            document.open();
            PdfContentByte cb = writer.getDirectContent();
            cb.rectangle(10, 10, 10, 10);
            cb.stroke();
            PdfStructureElement root = new PdfStructureElement(writer.getStructureTreeRoot(), PdfName.DOCUMENT);
            content.write(document, writer, cb, root);
        }
        return out.toByteArray();
    }

    @FunctionalInterface
    private interface Content {

        void write(Document document, PdfWriter writer, PdfContentByte cb, PdfStructureElement root)
                throws Exception;
    }
}
