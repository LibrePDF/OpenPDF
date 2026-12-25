package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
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

    @Test
    void lettersAreRepeatedAfterZ() throws IOException {
        PdfPageLabels labels = new PdfPageLabels();
        labels.addPageLabel(1, PdfPageLabels.UPPERCASE_LETTERS, null, 25);
        labels.addPageLabel(5, PdfPageLabels.LOWERCASE_LETTERS, "x-", 52);

        assertThat(readPageLabels(labels, 6)).containsExactly("Y", "Z", "AA", "BB", "x-zz", "x-aaa");
    }

    @Test
    void lettersOfHugeNumberAreLimited() {
        PdfPageLabels labels = new PdfPageLabels();
        labels.addPageLabel(1, PdfPageLabels.UPPERCASE_LETTERS, null, Integer.MAX_VALUE);

        String[] pageLabels = assertTimeoutPreemptively(Duration.ofSeconds(30), () -> readPageLabels(labels, 1));

        assertThat(pageLabels).containsExactly("W".repeat(1000));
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
