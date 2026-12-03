package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Calendar;
import java.util.Date;
import org.bouncycastle.asn1.ASN1Set;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.cms.SignedData;
import org.bouncycastle.asn1.cms.SignerInfo;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.Paragraph;

/**
 * ML-DSA signatures (FIPS 204) that are made and verified with the keys and the algorithms of the JDK, as CMS
 * signatures according to RFC 9882.
 */
class PdfPKCS7MlDsaTest {

    /**
     * The provider of the JDK that has ML-DSA. Naming it makes sure that no other provider signs or verifies.
     */
    private static final String JDK_PROVIDER = "SUN";
    private static final String SHA512_OID = "2.16.840.1.101.3.4.2.3";
    private static final byte[] CONTENT = "The signed content.".getBytes(StandardCharsets.UTF_8);

    private record Signer(PrivateKey key, Certificate[] chain) {

    }

    private static Signer signer(String parameterSet) throws Exception {
        KeyPair keys = KeyPairGenerator.getInstance(parameterSet, JDK_PROVIDER).generateKeyPair();
        X500Name name = new X500Name("CN=Test Signer " + parameterSet);
        Date from = new Date(System.currentTimeMillis() - 86_400_000L);
        Date to = new Date(System.currentTimeMillis() + 86_400_000L);
        X509Certificate certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(name, BigInteger.ONE, from, to, name, keys.getPublic())
                        .build(new JcaContentSignerBuilder(parameterSet).setProvider(JDK_PROVIDER)
                                .build(keys.getPrivate())));
        return new Signer(keys.getPrivate(), new Certificate[]{certificate});
    }

    private static SignedData signedData(byte[] cms) {
        return SignedData.getInstance(ContentInfo.getInstance(cms).getContent());
    }

    private static SignerInfo signerInfo(byte[] cms) {
        return SignerInfo.getInstance(signedData(cms).getSignerInfos().getObjectAt(0));
    }

    private static void assertAlgorithm(AlgorithmIdentifier identifier, String oid) {
        assertThat(identifier.getAlgorithm().getId()).isEqualTo(oid);
        // RFC 9882: the parameters are omitted
        assertThat(identifier.getParameters()).isNull();
    }

    private static byte[] signWithAttributes(Signer signer, String hashAlgorithm, String javaDigestName)
            throws Exception {
        Calendar signingTime = Calendar.getInstance();
        PdfPKCS7 pkcs7 = new PdfPKCS7(signer.key(), signer.chain(), null, hashAlgorithm, JDK_PROVIDER, false);
        byte[] hash = MessageDigest.getInstance(javaDigestName).digest(CONTENT);
        byte[] attributes = pkcs7.getAuthenticatedAttributeBytes(hash, signingTime, null);
        pkcs7.update(attributes, 0, attributes.length);
        return pkcs7.getEncodedPKCS7(hash, signingTime);
    }

    private static boolean verify(byte[] cms, byte[] content) throws Exception {
        PdfPKCS7 pkcs7 = new PdfPKCS7(cms, JDK_PROVIDER);
        pkcs7.update(content, 0, content.length);
        return pkcs7.verify();
    }

    @ParameterizedTest
    @CsvSource({
            "ML-DSA-44, 2.16.840.1.101.3.4.3.17, 2420",
            "ML-DSA-65, 2.16.840.1.101.3.4.3.18, 3309",
            "ML-DSA-87, 2.16.840.1.101.3.4.3.19, 4627"})
    void signsWithSignedAttributes(String parameterSet, String oid, int signatureLength) throws Exception {
        Signer signer = signer(parameterSet);
        // the keys of the JDK do not have the parameter set in their name
        assertThat(signer.key().getAlgorithm()).isEqualTo("ML-DSA");

        byte[] cms = signWithAttributes(signer, "SHA512", "SHA-512");

        SignerInfo signerInfo = signerInfo(cms);
        assertAlgorithm(signerInfo.getDigestEncryptionAlgorithm(), oid);
        assertAlgorithm(signerInfo.getDigestAlgorithm(), SHA512_OID);
        ASN1Set digestAlgorithms = signedData(cms).getDigestAlgorithms();
        assertThat(digestAlgorithms.size()).isEqualTo(1);
        assertAlgorithm(AlgorithmIdentifier.getInstance(digestAlgorithms.getObjectAt(0)), SHA512_OID);
        assertThat(signerInfo.getEncryptedDigest().getOctets()).hasSize(signatureLength);

        PdfPKCS7 verifier = new PdfPKCS7(cms, JDK_PROVIDER);
        verifier.update(CONTENT, 0, CONTENT.length);
        assertThat(verifier.verify()).isTrue();
        assertThat(verifier.getDigestAlgorithm()).isEqualTo(parameterSet);
        assertThat(verifier.getHashAlgorithm()).isEqualTo("SHA512");

        byte[] changed = CONTENT.clone();
        changed[0]++;
        assertThat(verify(cms, changed)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "SHA3-384, SHA3-384, 2.16.840.1.101.3.4.2.9",
            "SHA3-512, SHA3-512, 2.16.840.1.101.3.4.2.10",
            "SHAKE256, SHAKE256, 2.16.840.1.101.3.4.2.12"})
    void signsWithTheOtherDigestsOfRfc9882(String hashAlgorithm, String javaDigestName, String digestOid)
            throws Exception {
        byte[] cms = signWithAttributes(signer("ML-DSA-65"), hashAlgorithm, javaDigestName);

        assertAlgorithm(signerInfo(cms).getDigestAlgorithm(), digestOid);
        assertThat(PdfPKCS7.getDigestOid(hashAlgorithm)).isEqualTo(digestOid);
        assertThat(PdfPKCS7.getDigest(digestOid)).isEqualTo(hashAlgorithm);
        assertThat(verify(cms, CONTENT)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "ML-DSA-44, SHA1",
            "ML-DSA-65, SHA256",
            "ML-DSA-87, SHA384",
            "ML-DSA-87, SHA3-256"})
    void rejectsDigestsThatAreTooWeak(String parameterSet, String hashAlgorithm) throws Exception {
        Signer signer = signer(parameterSet);

        assertThatThrownBy(() -> new PdfPKCS7(signer.key(), signer.chain(), null, hashAlgorithm, JDK_PROVIDER, false))
                .isInstanceOf(NoSuchAlgorithmException.class)
                .hasMessageContaining(parameterSet);
    }

    @Test
    void weakestParameterSetAcceptsSha256() throws Exception {
        assertThat(verify(signWithAttributes(signer("ML-DSA-44"), "SHA256", "SHA-256"), CONTENT)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "ML-DSA-44, 2.16.840.1.101.3.4.3.17",
            "ML-DSA-87, 2.16.840.1.101.3.4.3.19"})
    void externalSignatureTakesTheParameterSetFromTheCertificate(String parameterSet, String oid) throws Exception {
        Signer signer = signer(parameterSet);
        Calendar signingTime = Calendar.getInstance();
        byte[] hash = MessageDigest.getInstance("SHA-512").digest(CONTENT);

        // the private key stays outside, as it does with a signing service or a hardware module
        PdfPKCS7 pkcs7 = new PdfPKCS7(null, signer.chain(), null, "SHA512", JDK_PROVIDER, false);
        Signature signature = Signature.getInstance("ML-DSA", JDK_PROVIDER);
        signature.initSign(signer.key());
        signature.update(pkcs7.getAuthenticatedAttributeBytes(hash, signingTime, null));
        pkcs7.setExternalDigest(signature.sign(), null, "ML-DSA");
        byte[] cms = pkcs7.getEncodedPKCS7(hash, signingTime);

        assertAlgorithm(signerInfo(cms).getDigestEncryptionAlgorithm(), oid);
        assertThat(verify(cms, CONTENT)).isTrue();
    }

    /**
     * A private key of the legacy CRYSTALS-Dilithium algorithm, which is not ML-DSA.
     */
    private record DilithiumKey(String algorithm) implements PrivateKey {

        @Override
        public String getAlgorithm() {
            return algorithm;
        }

        @Override
        public String getFormat() {
            return "PKCS#8";
        }

        @Override
        public byte[] getEncoded() {
            return new byte[0];
        }
    }

    @ParameterizedTest
    @CsvSource({"Dilithium2", "Dilithium3", "Dilithium5", "DILITHIUM3"})
    void rejectsDilithiumKeys(String algorithm) throws Exception {
        Signer signer = signer("ML-DSA-65");

        assertThatThrownBy(() -> new PdfPKCS7(new DilithiumKey(algorithm), signer.chain(), null, "SHA512",
                JDK_PROVIDER, false))
                .isInstanceOf(NoSuchAlgorithmException.class)
                .hasMessageContaining(algorithm);
    }

    @ParameterizedTest
    @CsvSource({"Dilithium2", "Dilithium3", "Dilithium5"})
    void rejectsExternalDilithiumSignatures(String algorithm) throws Exception {
        Signer signer = signer("ML-DSA-65");
        PdfPKCS7 pkcs7 = new PdfPKCS7(null, signer.chain(), null, "SHA512", JDK_PROVIDER, false);

        // a Dilithium signature must not be written under an ML-DSA OID, even when the certificate has an ML-DSA key
        assertThatThrownBy(() -> pkcs7.setExternalDigest(new byte[3309], null, algorithm))
                .isInstanceOf(ExceptionConverter.class)
                .hasMessageContaining(algorithm);
    }

    @ParameterizedTest
    @CsvSource({
            "ML-DSA-44, 2.16.840.1.101.3.4.3.17",
            "ML-DSA-65, 2.16.840.1.101.3.4.3.18",
            "ML-DSA-87, 2.16.840.1.101.3.4.3.19"})
    void externalSignatureNamedWithItsParameterSet(String parameterSet, String oid) throws Exception {
        Signer signer = signer(parameterSet);
        Calendar signingTime = Calendar.getInstance();
        byte[] hash = MessageDigest.getInstance("SHA-512").digest(CONTENT);

        PdfPKCS7 pkcs7 = new PdfPKCS7(null, signer.chain(), null, "SHA512", JDK_PROVIDER, false);
        Signature signature = Signature.getInstance(parameterSet, JDK_PROVIDER);
        signature.initSign(signer.key());
        signature.update(pkcs7.getAuthenticatedAttributeBytes(hash, signingTime, null));
        pkcs7.setExternalDigest(signature.sign(), null, parameterSet);
        byte[] cms = pkcs7.getEncodedPKCS7(hash, signingTime);

        assertAlgorithm(signerInfo(cms).getDigestEncryptionAlgorithm(), oid);
        assertThat(verify(cms, CONTENT)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"ML-DSA-44", "ML-DSA-65", "ML-DSA-87"})
    void signsPdfDocument(String parameterSet) throws Exception {
        Signer signer = signer(parameterSet);
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, plain);
        document.open();
        document.add(new Paragraph("The signed text."));
        document.close();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = PdfStamper.createSignature(new PdfReader(plain.toByteArray()), out, (String) null);
        PdfSignatureAppearance appearance = stamper.getSignatureAppearance();
        appearance.setProvider(JDK_PROVIDER);
        appearance.setCrypto(signer.key(), signer.chain(), null, PdfSignatureAppearance.VERISIGN_SIGNED);
        stamper.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            AcroFields fields = reader.getAcroFields();
            String name = fields.getSignedFieldNames().get(0);
            assertThat(fields.getSignatureDictionary(name).get(PdfName.SUBFILTER))
                    .isEqualTo(PdfName.ADBE_PKCS7_DETACHED);
            assertThat(fields.signatureCoversWholeDocument(name)).isTrue();
            PdfPKCS7 pkcs7 = fields.verifySignature(name, JDK_PROVIDER);
            assertThat(pkcs7.verify()).isTrue();
            assertThat(pkcs7.getDigestAlgorithm()).isEqualTo(parameterSet);
            // RFC 9882: SHA-512 is named when there are no signed attributes, whatever the filter would use
            assertThat(pkcs7.getHashAlgorithm()).isEqualTo("SHA512");
        }
    }

    @Test
    void filterThatRequiresSha1RejectsMlDsa() throws Exception {
        Signer signer = signer("ML-DSA-65");
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, plain);
        document.open();
        document.add(new Paragraph("The signed text."));
        document.close();

        PdfStamper stamper = PdfStamper.createSignature(new PdfReader(plain.toByteArray()),
                new ByteArrayOutputStream(), (String) null);
        // the sub filter adbe.pkcs7.sha1 is defined with SHA-1
        stamper.getSignatureAppearance()
                .setCrypto(signer.key(), signer.chain(), null, PdfSignatureAppearance.WINCER_SIGNED);

        assertThatThrownBy(stamper::close).hasMessageContaining("SHA1").hasMessageContaining("ML-DSA-65");
    }
}
