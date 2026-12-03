package org.openpdf.text.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

class PdfStamperImpTest {

    @SuppressWarnings("unchecked")
    @Test
    void getPdfLayers_isBackwardsCompatible() throws IOException {
        // given
        PdfReader reader = new PdfReader(DocumentProducerHelper.createHelloWorldDocumentBytes());
        PdfStamperImp testMe = new PdfStamperImp(reader, null, null, false);
        // when
        @SuppressWarnings("rawtypes")
        Map layers = testMe.getPdfLayers();
        // then
        Assertions.assertThat(layers).isEmpty();
    }

    @Test
    void getPdfLayersWithGenerics_isBackwardsCompatible() throws IOException {
        // given
        PdfReader reader = new PdfReader(DocumentProducerHelper.createHelloWorldDocumentBytes());
        PdfStamperImp testMe = new PdfStamperImp(reader, null, null, false);
        // when
        Map<String, PdfLayer> layers = testMe.getPdfLayers();
        // then
        Assertions.assertThat(layers).isEmpty();
    }

    @Test
    void flatteningFormWithRadioButtonsAndCheckboxesRemovesWidgetStructureReferences() throws Exception {
        byte[] flattenedPdf;

        try (InputStream input = getClass().getResourceAsStream("/test_flattening_form.pdf");
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            Assertions.assertThat(input).isNotNull();

            PdfReader reader = new PdfReader(input);
            PdfStamper stamper = new PdfStamper(reader, output);
            stamper.setFormFlattening(true);
            stamper.close();

            flattenedPdf = output.toByteArray();
        }

        PdfReader flattenedReader = new PdfReader(flattenedPdf);

        Assertions.assertThat(flattenedReader.getNumberOfPages()).isEqualTo(1);

        PdfArray annotations = flattenedReader.getPageN(1).getAsArray(PdfName.ANNOTS);
        if (annotations != null) {
            for (int i = 0; i < annotations.size(); i++) {
                PdfDictionary annotation = annotations.getAsDict(i);
                Assertions.assertThat(annotation.getAsName(PdfName.SUBTYPE))
                        .isNotEqualTo(PdfName.WIDGET);
            }
        }

        PdfDictionary structureTree =
                flattenedReader.getCatalog().getAsDict(PdfName.STRUCTTREEROOT);
        Assertions.assertThat(structureTree).isNotNull();

        Assertions.assertThat(countObjectReferences(structureTree.get(PdfName.K)))
                .isZero();

        PdfDictionary parentTree = structureTree.getAsDict(PdfName.PARENTTREE);
        Assertions.assertThat(parentTree).isNotNull();

        Map<Integer, PdfObject> parentTreeEntries = PdfNumberTree.readTree(parentTree);

        Assertions.assertThat(parentTreeEntries).containsKey(0);
        for (int key = 1; key <= 10; key++) {
            Assertions.assertThat(parentTreeEntries).doesNotContainKey(key);
        }

        flattenedReader.close();
    }

    private int countObjectReferences(PdfObject object) {
        PdfObject direct = PdfReader.getPdfObject(object);

        if (direct instanceof PdfArray array) {
            int count = 0;
            for (int i = 0; i < array.size(); i++) {
                count += countObjectReferences(array.getPdfObject(i));
            }
            return count;
        }

        if (direct instanceof PdfDictionary dictionary) {
            if (PdfName.OBJR.equals(dictionary.getAsName(PdfName.TYPE))) {
                return 1;
            }

            return countObjectReferences(dictionary.get(PdfName.K));
        }

        return 0;
    }
}
