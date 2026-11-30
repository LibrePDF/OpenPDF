package org.openpdf.text.pdf.encryption;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Writes a document with every kind of password encryption and reads it again. {@link EncryptWithoutBouncyCastleTest}
 * loads this class with a class loader that cannot see BouncyCastle, so it must only use classes of OpenPDF and of
 * the Java runtime.
 */
public class EncryptionScenario implements Callable<List<String>> {

    static final String TEXT = "Encrypted without BouncyCastle";

    @Override
    public List<String> call() throws Exception {
        List<String> texts = new ArrayList<>();
        int[] modes = {PdfWriter.STANDARD_ENCRYPTION_40, PdfWriter.STANDARD_ENCRYPTION_128,
                PdfWriter.ENCRYPTION_AES_128, PdfWriter.ENCRYPTION_AES_256_V3};
        for (int mode : modes) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document document = new Document();
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setEncryption("user".getBytes(UTF_8), "owner".getBytes(UTF_8), PdfWriter.ALLOW_PRINTING, mode);
            document.open();
            document.add(new Paragraph(TEXT));
            document.close();
            try (PdfReader reader = new PdfReader(out.toByteArray(), "user".getBytes(UTF_8))) {
                texts.add(new PdfTextExtractor(reader).getTextFromPage(1).trim());
            }
        }
        return texts;
    }
}
