package org.openpdf.bouncycastle;

import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfObject;
import java.io.IOException;
import java.security.Key;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.util.Collection;
import java.util.List;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSEnvelopedData;
import org.bouncycastle.cms.KEMRecipientInformation;
import org.bouncycastle.cms.Recipient;
import org.bouncycastle.cms.RecipientInformation;
import org.bouncycastle.cms.jcajce.JceKEMEnvelopedRecipient;
import org.bouncycastle.cms.jcajce.JceKeyTransEnvelopedRecipient;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

public class BouncyCastleHelper {

    /**
     * The Bouncy Castle provider of the post-quantum key encapsulation, created when it is first used. It is not
     * registered with {@link java.security.Security}, so that the providers of the application stay as they are.
     */
    private static final class ProviderHolder {

        private static final Provider PROVIDER = new BouncyCastleProvider();
    }

    /**
     * Returns the Bouncy Castle provider, which implements the ML-KEM key wrapping of CMS.
     *
     * @return the Bouncy Castle provider
     */
    public static Provider getProvider() {
        return ProviderHolder.PROVIDER;
    }

    public static void checkCertificateEncodingOrThrowException(Certificate certificate) {
        // OJO...
        try {
            new X509CertificateHolder(certificate.getEncoded());
        } catch (CertificateEncodingException | IOException f) {
            throw new ExceptionConverter(f);
        }
        // ******************************************************************************
    }

    @SuppressWarnings("unchecked")
    public static byte[] getEnvelopedData(PdfArray recipients, List<PdfObject> strings, Certificate certificate,
            Key certificateKey, String certificateKeyProvider) {
        byte[] envelopedData = null;
        for (PdfObject recipient : recipients.getElements()) {
            strings.remove(recipient);
            try {
                // a recipient is identified by the issuer and serial number of a certificate holder
                X509CertificateHolder certificateHolder = new X509CertificateHolder(certificate.getEncoded());
                CMSEnvelopedData data = new CMSEnvelopedData(recipient.getBytes());

                final Collection<RecipientInformation> recipientInformations = data.getRecipientInfos().getRecipients();
                for (RecipientInformation recipientInfo : recipientInformations) {
                    if (recipientInfo.getRID().match(certificateHolder)) {
                        // OJO...
                        // https://www.bouncycastle.org/docs/pkixdocs1.5on/org/bouncycastle/cms/CMSEnvelopedData.html
                        envelopedData = recipientInfo.getContent(
                                createRecipient(recipientInfo, (PrivateKey) certificateKey, certificateKeyProvider));
                        // ******************************************************************************
                        break;
                    }

                }
            } catch (Exception f) {
                throw new ExceptionConverter(f);
            }
        }
        return envelopedData;
    }

    /**
     * Creates the recipient that decrypts the content encryption key: a KEM recipient for a post-quantum key such as
     * ML-KEM (RFC 9629 and RFC 9936), a key transport recipient for RSA.
     */
    private static Recipient createRecipient(RecipientInformation recipientInfo, PrivateKey key, String provider) {
        if (recipientInfo instanceof KEMRecipientInformation) {
            JceKEMEnvelopedRecipient recipient = new JceKEMEnvelopedRecipient(key);
            if (provider != null) {
                recipient.setProvider(provider);
            } else {
                recipient.setProvider(getProvider());
            }
            return recipient;
        }
        JceKeyTransEnvelopedRecipient recipient = new JceKeyTransEnvelopedRecipient(key);
        if (provider != null) {
            recipient.setProvider(provider);
        }
        return recipient;
    }
}
