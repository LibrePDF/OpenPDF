package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Date;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSAlgorithm;
import org.bouncycastle.cms.CMSEnvelopedData;
import org.bouncycastle.cms.KEMRecipientInformation;
import org.bouncycastle.cms.KeyTransRecipientInformation;
import org.bouncycastle.cms.RecipientInformation;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Documents that are encrypted for the holder of a certificate.
 */
class PdfPublicKeyEncryptionTest {

    private static final String TEXT = "Only for the recipient.";

    private static KeyPair recipientKeys;
    private static X509Certificate recipient;
    private static KeyPair strangerKeys;
    private static X509Certificate stranger;
    private static KeyPair kemKeys;
    private static X509Certificate kemRecipient;
    private static KeyPair kemStrangerKeys;
    private static X509Certificate kemStranger;

    @BeforeAll
    static void createCertificates() throws Exception {
        recipientKeys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        recipient = selfSigned("CN=Recipient", BigInteger.ONE, recipientKeys);
        strangerKeys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        stranger = selfSigned("CN=Stranger", BigInteger.TWO, strangerKeys);
        // an ML-KEM key cannot sign, so its certificate is issued by the RSA key of the recipient
        kemKeys = KeyPairGenerator.getInstance("ML-KEM-768").generateKeyPair();
        kemRecipient = issued("CN=Quantum Recipient", BigInteger.valueOf(3), kemKeys);
        kemStrangerKeys = KeyPairGenerator.getInstance("ML-KEM-768").generateKeyPair();
        kemStranger = issued("CN=Quantum Stranger", BigInteger.valueOf(4), kemStrangerKeys);
    }

    private static X509Certificate selfSigned(String subject, BigInteger serial, KeyPair keys) throws Exception {
        return certificate(subject, serial, keys, "CN=Recipient", keys);
    }

    private static X509Certificate issued(String subject, BigInteger serial, KeyPair keys) throws Exception {
        return certificate(subject, serial, keys, "CN=Recipient", recipientKeys);
    }

    private static X509Certificate certificate(String subject, BigInteger serial, KeyPair keys, String issuer,
            KeyPair issuerKeys) throws Exception {
        Date from = new Date(System.currentTimeMillis() - 86_400_000L);
        Date to = new Date(System.currentTimeMillis() + 86_400_000L);
        X500Name issuerName = new X500Name(keys == issuerKeys ? subject : issuer);
        return new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(issuerName, serial, from, to, new X500Name(subject), keys.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(issuerKeys.getPrivate())));
    }

    private static byte[] encryptFor(X509Certificate certificate, int encryptionType) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setEncryption(new Certificate[]{certificate}, new int[]{PdfWriter.ALLOW_PRINTING}, encryptionType);
        document.open();
        document.add(new Paragraph(TEXT));
        document.close();
        return out.toByteArray();
    }

    private static String readWith(Path file, X509Certificate certificate, KeyPair keys) throws Exception {
        try (PdfReader reader = new PdfReader(file.toString(), certificate, keys.getPrivate(), null)) {
            return new PdfTextExtractor(reader).getTextFromPage(1);
        }
    }

    @Test
    void recipientCanReadAnAes128Document(@TempDir Path directory) throws Exception {
        Path file = Files.write(directory.resolve("aes128.pdf"), encryptFor(recipient, PdfWriter.ENCRYPTION_AES_128));

        assertThat(readWith(file, recipient, recipientKeys)).contains(TEXT);
    }

    @Test
    void recipientCanReadAnRc4Document(@TempDir Path directory) throws Exception {
        Path file = Files.write(directory.resolve("rc4.pdf"),
                encryptFor(recipient, PdfWriter.STANDARD_ENCRYPTION_128));

        assertThat(readWith(file, recipient, recipientKeys)).contains(TEXT);
    }

    @Test
    void anotherCertificateCannotReadTheDocument(@TempDir Path directory) throws Exception {
        Path file = Files.write(directory.resolve("other.pdf"), encryptFor(recipient, PdfWriter.ENCRYPTION_AES_128));

        assertThatThrownBy(() -> readWith(file, stranger, strangerKeys)).isInstanceOf(Exception.class);
    }

    @Test
    void theDocumentKeyIsWrappedWithAes256() throws Exception {
        PdfPublicKeySecurityHandler handler = new PdfPublicKeySecurityHandler();
        handler.addRecipient(new PdfPublicKeyRecipient(recipient, PdfWriter.ALLOW_PRINTING));

        CMSEnvelopedData envelope = new CMSEnvelopedData(handler.getEncodedRecipient(0));

        assertThat(envelope.getContentEncryptionAlgorithm().getAlgorithm()).isEqualTo(CMSAlgorithm.AES256_CBC);
        assertThat(envelope.getRecipientInfos().size()).isEqualTo(1);
    }

    @Test
    void recipientCanReadAnAes256Document(@TempDir Path directory) throws Exception {
        byte[] pdf = encryptFor(recipient, PdfWriter.ENCRYPTION_AES_256_V3);
        Path file = Files.write(directory.resolve("aes256.pdf"), pdf);

        assertThat(readWith(file, recipient, recipientKeys)).contains(TEXT);
        assertAesV3PublicKeyEncryption(pdf);
    }

    @Test
    void anotherCertificateCannotReadAnAes256Document(@TempDir Path directory) throws Exception {
        Path file = Files.write(directory.resolve("other256.pdf"),
                encryptFor(recipient, PdfWriter.ENCRYPTION_AES_256_V3));

        assertThatThrownBy(() -> readWith(file, stranger, strangerKeys)).isInstanceOf(Exception.class);
    }

    @Test
    void mlKemRecipientCanReadAnAes256Document(@TempDir Path directory) throws Exception {
        byte[] pdf = encryptFor(kemRecipient, PdfWriter.ENCRYPTION_AES_256_V3);
        Path file = Files.write(directory.resolve("ml-kem.pdf"), pdf);

        assertThat(readWith(file, kemRecipient, kemKeys)).contains(TEXT);
        assertAesV3PublicKeyEncryption(pdf);
    }

    @Test
    void mlKemRecipientCanReadAnAes128Document(@TempDir Path directory) throws Exception {
        Path file = Files.write(directory.resolve("ml-kem-128.pdf"),
                encryptFor(kemRecipient, PdfWriter.ENCRYPTION_AES_128));

        assertThat(readWith(file, kemRecipient, kemKeys)).contains(TEXT);
    }

    @Test
    void anotherMlKemCertificateCannotReadTheDocument(@TempDir Path directory) throws Exception {
        Path file = Files.write(directory.resolve("ml-kem-other.pdf"),
                encryptFor(kemRecipient, PdfWriter.ENCRYPTION_AES_256_V3));

        assertThatThrownBy(() -> readWith(file, kemStranger, kemStrangerKeys)).isInstanceOf(Exception.class);
    }

    @Test
    void rsaAndMlKemRecipientsCanBothReadTheDocument(@TempDir Path directory) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setEncryption(new Certificate[]{recipient, kemRecipient},
                new int[]{PdfWriter.ALLOW_PRINTING, PdfWriter.ALLOW_PRINTING}, PdfWriter.ENCRYPTION_AES_256_V3);
        document.open();
        document.add(new Paragraph(TEXT));
        document.close();
        Path file = Files.write(directory.resolve("both.pdf"), out.toByteArray());

        assertThat(readWith(file, recipient, recipientKeys)).contains(TEXT);
        assertThat(readWith(file, kemRecipient, kemKeys)).contains(TEXT);
    }

    @Test
    void stamperEncryptsAnExistingDocumentForAnMlKemRecipient(@TempDir Path directory) throws Exception {
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, plain);
        document.open();
        document.add(new Paragraph(TEXT));
        document.close();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfReader reader = new PdfReader(plain.toByteArray())) {
            PdfStamper stamper = new PdfStamper(reader, out);
            stamper.setEncryption(new Certificate[]{kemRecipient}, new int[]{PdfWriter.ALLOW_PRINTING},
                    PdfWriter.ENCRYPTION_AES_256_V3);
            stamper.close();
        }
        Path file = Files.write(directory.resolve("stamped.pdf"), out.toByteArray());

        assertThat(readWith(file, kemRecipient, kemKeys)).contains(TEXT);
    }

    @Test
    void theDocumentKeyIsEncapsulatedWithMlKem() throws Exception {
        PdfPublicKeySecurityHandler handler = new PdfPublicKeySecurityHandler();
        handler.addRecipient(new PdfPublicKeyRecipient(kemRecipient, PdfWriter.ALLOW_PRINTING));

        CMSEnvelopedData envelope = new CMSEnvelopedData(handler.getEncodedRecipient(0));
        RecipientInformation info = envelope.getRecipientInfos().getRecipients().iterator().next();

        assertThat(info).isInstanceOf(KEMRecipientInformation.class);
        assertThat(envelope.getContentEncryptionAlgorithm().getAlgorithm()).isEqualTo(CMSAlgorithm.AES256_CBC);
    }

    @Test
    void theDocumentKeyOfAnRsaRecipientIsStillTransported() throws Exception {
        PdfPublicKeySecurityHandler handler = new PdfPublicKeySecurityHandler();
        handler.addRecipient(new PdfPublicKeyRecipient(recipient, PdfWriter.ALLOW_PRINTING));

        CMSEnvelopedData envelope = new CMSEnvelopedData(handler.getEncodedRecipient(0));

        assertThat(envelope.getRecipientInfos().getRecipients().iterator().next())
                .isInstanceOf(KeyTransRecipientInformation.class);
    }

    @Test
    void mlKemKeysAreRecognized() {
        assertThat(PdfPublicKeySecurityHandler.isKemKey(kemKeys.getPublic())).isTrue();
        assertThat(PdfPublicKeySecurityHandler.isKemKey(recipientKeys.getPublic())).isFalse();
    }

    /**
     * The encryption dictionary itself is not encrypted: it names the AES-256 crypt filter of ISO 32000-2.
     */
    private static void assertAesV3PublicKeyEncryption(byte[] pdf) {
        String raw = new String(pdf, StandardCharsets.ISO_8859_1);
        assertThat(raw).contains("/Filter/Adobe.PubSec").contains("/SubFilter/adbe.pkcs7.s5").contains("/V 5")
                .contains("/CFM/AESV3");
    }
}
