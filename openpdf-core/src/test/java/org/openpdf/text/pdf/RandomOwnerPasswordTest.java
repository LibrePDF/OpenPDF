package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.exceptions.BadPasswordException;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * A document that is encrypted with a user password and without an owner password gets a random owner password.
 */
class RandomOwnerPasswordTest {

    private static final String TEXT = "Read only for the user.";
    private static final byte[] USER_PASSWORD = "user".getBytes(StandardCharsets.UTF_8);

    private static byte[] encrypt(byte[] ownerPassword, int encryptionType) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setEncryption(USER_PASSWORD, ownerPassword, PdfWriter.ALLOW_PRINTING, encryptionType);
        document.open();
        document.add(new Paragraph(TEXT));
        document.close();
        return out.toByteArray();
    }

    @Test
    void theOwnerPasswordIs32RandomBytes() {
        byte[] first = PdfEncryption.createRandomOwnerPassword();
        byte[] second = PdfEncryption.createRandomOwnerPassword();

        assertThat(first).hasSize(32);
        assertThat(second).hasSize(32);
        assertThat(first).isNotEqualTo(second);
    }

    @ParameterizedTest
    @ValueSource(ints = {PdfWriter.STANDARD_ENCRYPTION_40, PdfWriter.STANDARD_ENCRYPTION_128,
            PdfWriter.ENCRYPTION_AES_128, PdfWriter.ENCRYPTION_AES_256_V3})
    void theUserCanReadTheDocumentWithoutFullPermissions(int encryptionType) throws Exception {
        byte[] pdf = encrypt(null, encryptionType);

        try (PdfReader reader = new PdfReader(pdf, USER_PASSWORD)) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains(TEXT);
            reader.setModificationAllowedWithoutOwnerPassword(false);
            assertThat(reader.isOpenedWithFullPermissions()).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {PdfWriter.STANDARD_ENCRYPTION_128, PdfWriter.ENCRYPTION_AES_128,
            PdfWriter.ENCRYPTION_AES_256_V3})
    void anEmptyOwnerPasswordIsReplacedToo(int encryptionType) throws Exception {
        byte[] pdf = encrypt(new byte[0], encryptionType);

        try (PdfReader reader = new PdfReader(pdf, USER_PASSWORD)) {
            reader.setModificationAllowedWithoutOwnerPassword(false);
            assertThat(reader.isOpenedWithFullPermissions()).isFalse();
        }
        assertThatThrownBy(() -> new PdfReader(pdf, new byte[0])).isInstanceOf(BadPasswordException.class);
    }

    @Test
    void anOwnerPasswordThatIsGivenStillOpensTheDocumentWithFullPermissions() throws Exception {
        byte[] owner = "owner".getBytes(StandardCharsets.UTF_8);
        byte[] pdf = encrypt(owner, PdfWriter.ENCRYPTION_AES_256_V3);

        try (PdfReader reader = new PdfReader(pdf, owner)) {
            reader.setModificationAllowedWithoutOwnerPassword(false);
            assertThat(reader.isOpenedWithFullPermissions()).isTrue();
        }
    }
}
