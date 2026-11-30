package org.openpdf.text.pdf.encryption;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.openpdf.text.exceptions.BadPasswordException;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Tests reading files that are encrypted with AES-256 according to Adobe Supplement to ISO 32000, ExtensionLevel 3,
 * i.e. with <code>R = 5</code>.
 * <p>
 * See <a href="https://github.com/LibrePDF/OpenPDF/issues/1199">OpenPDF issue 1199</a>.
 */
class DecryptAES256R5Test {

    /**
     * The file that is attached to the issue. Its user password and its owner password are empty.
     */
    private static final String ISSUE_FILE = "/issue1199/r-equals-5.pdf";

    /**
     * A file that was written by pypdf with the user password "user" and the owner password "owner".
     */
    private static final String USER_OWNER_FILE = "/issue1199/pypdf-AES256-R5-u=user-o=owner.pdf";

    private static byte[] load(String name) throws IOException {
        try (InputStream resource = DecryptAES256R5Test.class.getResourceAsStream(name)) {
            return resource.readAllBytes();
        }
    }

    @Test
    void readsFileOfIssueWithEmptyPassword() throws IOException {
        try (PdfReader reader = new PdfReader(load(ISSUE_FILE))) {
            assertThat(reader.isEncrypted()).isTrue();
            assertThat(reader.getCryptoMode()).isEqualTo(PdfWriter.ENCRYPTION_AES_256_V3);
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            assertThat(extractor.getTextFromPage(1)).startsWith("A Simple PDF File");
            assertThat(extractor.getTextFromPage(2)).startsWith("Simple PDF File 2");
        }
    }

    @Test
    void readsWithUserPassword() throws IOException {
        try (PdfReader reader = new PdfReader(load(USER_OWNER_FILE), "user".getBytes(UTF_8))) {
            reader.setModificationAllowedWithoutOwnerPassword(false);
            assertThat(reader.isEncrypted()).isTrue();
            assertThat(reader.isOpenedWithFullPermissions()).isFalse();
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEqualTo("AES-256 revision 5");
            assertThat(reader.getInfo()).containsEntry("Title", "R5 test");
        }
    }

    @Test
    void readsWithOwnerPassword() throws IOException {
        try (PdfReader reader = new PdfReader(load(USER_OWNER_FILE), "owner".getBytes(UTF_8))) {
            reader.setModificationAllowedWithoutOwnerPassword(false);
            assertThat(reader.isEncrypted()).isTrue();
            assertThat(reader.isOpenedWithFullPermissions()).isTrue();
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEqualTo("AES-256 revision 5");
        }
    }

    @Test
    void rejectsWrongPassword() {
        assertThatThrownBy(() -> new PdfReader(load(USER_OWNER_FILE), "wrong".getBytes(UTF_8)))
                .isInstanceOf(BadPasswordException.class);
        assertThatThrownBy(() -> new PdfReader(load(USER_OWNER_FILE)))
                .isInstanceOf(BadPasswordException.class);
    }

    @Test
    void stampedInAppendModeStaysReadable() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(load(USER_OWNER_FILE), "owner".getBytes(UTF_8))) {
            PdfStamper stamper = new PdfStamper(reader, out, null, true);
            stamper.getOverContent(1).moveTo(0, 0);
            stamper.close();
        }
        try (PdfReader reader = new PdfReader(out.toByteArray(), "user".getBytes(UTF_8))) {
            assertThat(reader.isEncrypted()).isTrue();
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEqualTo("AES-256 revision 5");
        }
    }

    @Test
    void stampedWithNewEncryptionIsWrittenAsRevision6() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(load(USER_OWNER_FILE), "owner".getBytes(UTF_8))) {
            PdfStamper stamper = new PdfStamper(reader, out);
            stamper.setEncryption("user".getBytes(UTF_8), "owner".getBytes(UTF_8), PdfWriter.ALLOW_PRINTING,
                    PdfWriter.ENCRYPTION_AES_256_V3);
            stamper.close();
        }
        assertThat(new String(out.toByteArray(), ISO_8859_1)).contains("/R 6");
        try (PdfReader reader = new PdfReader(out.toByteArray(), "user".getBytes(UTF_8))) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).isEqualTo("AES-256 revision 5");
        }
    }
}
