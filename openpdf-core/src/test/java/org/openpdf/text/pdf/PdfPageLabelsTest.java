package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;

class PdfPageLabelsTest {

    @Test
    void rangeWithoutNumberStyleHasOnlyThePrefix() throws IOException {
        PdfPageLabels labels = new PdfPageLabels();
        labels.addPageLabel(1, PdfPageLabels.EMPTY, "Cover");
        labels.addPageLabel(2, PdfPageLabels.LOWERCASE_ROMAN_NUMERALS);
        labels.addPageLabel(4, PdfPageLabels.EMPTY, "Plate");
        labels.addPageLabel(5, PdfPageLabels.EMPTY, null);
        labels.addPageLabel(6, PdfPageLabels.DECIMAL_ARABIC_NUMERALS, "A-", 8);

        assertThat(readPageLabels(labels, 7)).containsExactly("Cover", "i", "ii", "Plate", "", "A-8", "A-9");
    }

    private static String[] readPageLabels(PdfPageLabels labels, int pages) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageLabels(labels);
            document.open();
            for (int page = 1; page <= pages; page++) {
                document.newPage();
                document.add(new Paragraph("Page " + page));
            }
        }
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            return PdfPageLabels.getPageLabels(reader);
        }
    }
}
