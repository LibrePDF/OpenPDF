package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class BarcodeInter25Test {

    /**
     * The bars encode the digits of the code only, so the printed checksum has to be the one of these digits.
     */
    @ParameterizedTest
    @CsvSource({
            "1540014128876, 15400141288763",
            "1-54-00141-28876, 1-54-00141-288763",
            "1 54 00141 28876, 1 54 00141 288763",
            "15400141-28876, 15400141-288763",
    })
    void printedChecksumIsTheChecksumOfTheDigits(String code, String expectedText) throws IOException {
        BarcodeInter25 barcode = new BarcodeInter25();
        barcode.setGenerateChecksum(true);
        barcode.setChecksumText(true);
        barcode.setCode(code);

        assertThat(printedText(barcode)).isEqualTo(expectedText);
    }

    private static String printedText(Barcode barcode) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            document.add(barcode.createImageWithBarcode(writer.getDirectContent(), Color.BLACK, Color.BLACK));
        }
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            return new PdfTextExtractor(reader).getTextFromPage(1).trim();
        }
    }
}
