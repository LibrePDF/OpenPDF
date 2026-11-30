package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Date;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;

/**
 * Signs a document with ML-DSA (NIST FIPS 204), the post-quantum signature algorithm that is part of the Java runtime
 * since Java 24. The keys and the signatures come from the default provider of the Java runtime, no provider of
 * BouncyCastle is registered.
 */
class PdfPKCS7MlDsaTest {

    @ParameterizedTest
    @CsvSource({
            "ML-DSA-44, 2.16.840.1.101.3.4.3.17",
            "ML-DSA-65, 2.16.840.1.101.3.4.3.18",
            "ML-DSA-87, 2.16.840.1.101.3.4.3.19"})
    void signsAndVerifiesWithTheJavaRuntime(String parameterSet, String oid) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance(parameterSet);
        assertThat(generator.getProvider().getName()).isEqualTo("SUN");
        KeyPair keys = generator.generateKeyPair();

        X500Name name = new X500Name("CN=Test Signer");
        Date from = new Date(System.currentTimeMillis() - 86_400_000L);
        Date to = new Date(System.currentTimeMillis() + 86_400_000L);
        X509Certificate certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(name, BigInteger.ONE, from, to, name, keys.getPublic())
                        .build(new JcaContentSignerBuilder(parameterSet).build(keys.getPrivate())));

        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, plain);
        document.open();
        document.add(new Paragraph("The signed text."));
        document.close();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfStamper stamper = PdfStamper.createSignature(new PdfReader(plain.toByteArray()), out, (String) null);
        stamper.getSignatureAppearance().setCrypto(keys.getPrivate(), new Certificate[]{certificate}, null,
                PdfSignatureAppearance.VERISIGN_SIGNED);
        stamper.close();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            AcroFields fields = reader.getAcroFields();
            String field = fields.getSignedFieldNames().get(0);
            assertThat(fields.signatureCoversWholeDocument(field)).isTrue();
            PdfPKCS7 pkcs7 = fields.verifySignature(field);
            assertThat(pkcs7.verify()).isTrue();
            assertThat(pkcs7.getDigestAlgorithm()).isEqualTo(parameterSet);

            byte[] contents = fields.getSignatureDictionary(field).getAsString(PdfName.CONTENTS).getOriginalBytes();
            // the contents are padded with zeros, so only the first object is read
            byte[] signedData;
            try (ASN1InputStream asn1 = new ASN1InputStream(contents)) {
                signedData = asn1.readObject().getEncoded();
            }
            SignerInformation signer = new CMSSignedData(signedData).getSignerInfos().getSigners().iterator().next();
            assertThat(signer.getEncryptionAlgOID()).isEqualTo(oid);
        }
    }
}
