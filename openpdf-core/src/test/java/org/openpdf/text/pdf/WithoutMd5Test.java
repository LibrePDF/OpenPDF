package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigestSpi;
import java.security.Provider;
import java.security.Security;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * On a JVM in FIPS mode MD5 may not be usable. Documents without encryption, documents encrypted with AES-256 and
 * {@link PdfSmartCopy} must not need it. Only the RC4 and AES-128 security handlers do, because the PDF specification
 * defines them with MD5.
 */
@Isolated
class WithoutMd5Test {

    private static final String PROVIDER = "OpenPdfTestNoMd5";
    private static final byte[] USER = "user".getBytes(StandardCharsets.US_ASCII);

    @BeforeEach
    void disableMd5() {
        Provider provider = new Provider(PROVIDER, "1.0", "MD5 that fails on use") {
        };
        provider.put("MessageDigest.MD5", DisabledMd5.class.getName());
        Security.insertProviderAt(provider, 1);
    }

    @AfterEach
    void enableMd5() {
        Security.removeProvider(PROVIDER);
    }

    @Test
    void theDisabledMd5IsUsedFirst() {
        assertThat(Security.getProviders("MessageDigest.MD5")[0].getName()).isEqualTo(PROVIDER);
    }

    @Test
    void documentWithoutEncryptionIsCreatedAndRead() throws Exception {
        byte[] pdf = document(null);

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("Text");
        }
    }

    @Test
    void aes256DocumentWithoutOwnerPasswordIsCreatedAndRead() throws Exception {
        byte[] pdf = document(PdfWriter.ENCRYPTION_AES_256_V3);

        try (PdfReader reader = new PdfReader(pdf, USER)) {
            assertThat(reader.isEncrypted()).isTrue();
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("Text");
        }
    }

    @Test
    void smartCopyWorks() throws Exception {
        byte[] pdf = document(null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(); PdfReader reader = new PdfReader(pdf)) {
            PdfSmartCopy copy = new PdfSmartCopy(document, out);
            document.open();
            copy.addPage(copy.getImportedPage(reader, 1));
            copy.addPage(copy.getImportedPage(reader, 1));
        }

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
        }
    }

    private static byte[] document(Integer encryption) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            if (encryption != null) {
                writer.setEncryption(USER, null, PdfWriter.ALLOW_PRINTING, encryption);
            }
            document.open();
            document.add(new Paragraph("Text"));
        }
        return out.toByteArray();
    }

    /**
     * An MD5 implementation that fails on every use, like MD5 on a JVM in FIPS mode.
     */
    public static final class DisabledMd5 extends MessageDigestSpi {

        @Override
        protected void engineUpdate(byte input) {
            throw new IllegalStateException("MD5 is disabled");
        }

        @Override
        protected void engineUpdate(byte[] input, int offset, int len) {
            throw new IllegalStateException("MD5 is disabled");
        }

        @Override
        protected byte[] engineDigest() {
            throw new IllegalStateException("MD5 is disabled");
        }

        @Override
        protected void engineReset() {
            // nothing to reset
        }
    }
}
