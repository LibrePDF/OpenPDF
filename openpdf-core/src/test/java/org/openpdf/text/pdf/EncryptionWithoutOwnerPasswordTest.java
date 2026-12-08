package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * A document that is encrypted without an owner password gets a random owner password, and can be read with the
 * user password.
 */
class EncryptionWithoutOwnerPasswordTest {

    private static final byte[] USER = "user".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @ValueSource(ints = {PdfWriter.ENCRYPTION_AES_128, PdfWriter.ENCRYPTION_AES_256_V3})
    void documentIsReadWithTheUserPassword(int encryption) throws Exception {
        byte[] first = encrypted(encryption);
        byte[] second = encrypted(encryption);

        try (PdfReader reader = new PdfReader(first, USER)) {
            assertThat(reader.isEncrypted()).isTrue();
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("Secret text");
        }
        // the owner key is derived from a random owner password, so it differs between documents
        try (PdfReader a = new PdfReader(first, USER); PdfReader b = new PdfReader(second, USER)) {
            assertThat(ownerKey(a)).isNotEqualTo(ownerKey(b));
        }
    }

    private static byte[] ownerKey(PdfReader reader) {
        return reader.getDecrypt().ownerKey.clone();
    }

    private static byte[] encrypted(int encryption) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setEncryption(USER, null, PdfWriter.ALLOW_PRINTING, encryption);
            document.open();
            document.add(new Paragraph("Secret text"));
        }
        return out.toByteArray();
    }
}
