package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * BouncyCastle is an optional dependency. Encryption with a password must work without it, so the documents are
 * created and read in a class loader that only sees the classes of OpenPDF, its tests and the JDK.
 */
class WithoutBouncyCastleTest {

    @Test
    void bouncyCastleIsHidden() throws Exception {
        try (URLClassLoader loader = loaderWithoutBouncyCastle()) {
            assertThatThrownBy(() -> loader.loadClass("org.bouncycastle.crypto.engines.AESEngine"))
                    .isInstanceOf(ClassNotFoundException.class);
        }
    }

    @Test
    void passwordEncryptionWithAesWorks() throws Exception {
        try (URLClassLoader loader = loaderWithoutBouncyCastle()) {
            Class<?> run = loader.loadClass(Run.class.getName());
            for (int encryption : new int[] {PdfWriter.ENCRYPTION_AES_128, PdfWriter.ENCRYPTION_AES_256_V3}) {
                String text = (String) run.getMethod("encryptAndRead", int.class).invoke(null, encryption);
                assertThat(text).contains("Encrypted without BouncyCastle");
            }
        }
    }

    private static URLClassLoader loaderWithoutBouncyCastle() {
        URL mainClasses = PdfWriter.class.getProtectionDomain().getCodeSource().getLocation();
        URL testClasses = Run.class.getProtectionDomain().getCodeSource().getLocation();
        return new URLClassLoader(new URL[] {mainClasses, testClasses}, ClassLoader.getPlatformClassLoader());
    }

    /**
     * Runs in the class loader without BouncyCastle.
     */
    public static final class Run {

        private Run() {
        }

        /**
         * Creates a document encrypted with a password and returns the text of its first page.
         */
        public static String encryptAndRead(int encryption) throws Exception {
            byte[] user = "user".getBytes(StandardCharsets.US_ASCII);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (Document document = new Document()) {
                PdfWriter writer = PdfWriter.getInstance(document, out);
                writer.setEncryption(user, "owner".getBytes(StandardCharsets.US_ASCII), PdfWriter.ALLOW_PRINTING,
                        encryption);
                document.open();
                document.add(new Paragraph("Encrypted without BouncyCastle"));
            }
            try (PdfReader reader = new PdfReader(out.toByteArray(), user)) {
                return new PdfTextExtractor(reader).getTextFromPage(1);
            }
        }
    }
}
