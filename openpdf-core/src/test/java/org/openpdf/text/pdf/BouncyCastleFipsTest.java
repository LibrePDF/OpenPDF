package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Provider;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.stream.Stream;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cert.ocsp.OCSPReq;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;
import org.openpdf.bouncycastle.BouncyCastleHelper;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Signs, verifies and encrypts with BouncyCastle FIPS (bc-fips, bcpkix-fips and bcutil-fips) in place of the regular
 * BouncyCastle. Both have the same packages, so BouncyCastle FIPS is loaded in a class loader of its own, from the
 * jars that the build copies to {@code target/bc-fips}.
 */
class BouncyCastleFipsTest {

    private static final String[] FIPS_JARS = {"bc-fips.jar", "bcpkix-fips.jar", "bcutil-fips.jar"};

    @Test
    void regularBouncyCastleIsHidden() throws Exception {
        try (URLClassLoader loader = loaderWithBouncyCastleFips()) {
            assertThatThrownBy(() -> loader.loadClass("org.bouncycastle.jce.provider.BouncyCastleProvider"))
                    .isInstanceOf(ClassNotFoundException.class);
        }
    }

    @Test
    void bouncyCastleFipsProviderIsFound() throws Exception {
        assertThat(run("providerName")).isEqualTo("BCFIPS");
    }

    @Test
    void signatureIsCreatedAndVerified() throws Exception {
        assertThat(run("signAndVerify")).isEqualTo("verified CN=OpenPDF FIPS test");
    }

    @Test
    void certificateEncryptedDocumentIsRead() throws Exception {
        assertThat(run("encryptWithCertificateAndRead")).contains("Encrypted with BouncyCastle FIPS");
    }

    @Test
    void ocspRequestIsCreated() throws Exception {
        assertThat(run("ocspRequestSize")).isNotEqualTo("0");
    }

    /**
     * Every BouncyCastle class, constructor, method and field that the compiled OpenPDF uses also exists in
     * BouncyCastle FIPS. A use of an API that only regular BouncyCastle has would otherwise only fail at run time.
     */
    @Test
    void everyBouncyCastleApiThatOpenPdfUsesExistsInBouncyCastleFips() throws Exception {
        Path mainClasses = Path.of(PdfWriter.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<String> missing = new ArrayList<>();
        int references = 0;
        try (URLClassLoader fips = new URLClassLoader(fipsJars(), ClassLoader.getPlatformClassLoader());
                Stream<Path> files = Files.walk(mainClasses)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                ClassModel model = ClassFile.of().parse(file);
                for (PoolEntry entry : model.constantPool()) {
                    String user = model.thisClass().asInternalName();
                    if (entry instanceof ClassEntry type && isBouncyCastle(type.asInternalName())) {
                        references++;
                        if (load(fips, type.asInternalName()) == null) {
                            missing.add(type.asInternalName() + " in " + user);
                        }
                    } else if (entry instanceof MemberRefEntry member && isBouncyCastle(member.owner().asInternalName())) {
                        references++;
                        Class<?> owner = load(fips, member.owner().asInternalName());
                        if (owner == null || !hasMember(owner, member)) {
                            missing.add(member.owner().asInternalName() + "." + member.name().stringValue()
                                    + member.type().stringValue() + " in " + user);
                        }
                    }
                }
            }
        }
        assertThat(references).isPositive();
        assertThat(missing).isEmpty();
    }

    private static boolean isBouncyCastle(String internalName) {
        return internalName.startsWith("org/bouncycastle/");
    }

    private static Class<?> load(ClassLoader loader, String internalName) {
        try {
            return Class.forName(internalName.replace('/', '.'), false, loader);
        } catch (ClassNotFoundException | LinkageError _) {
            return null;
        }
    }

    /**
     * Tells if a class, one of its superclasses or one of their interfaces declares the member.
     */
    private static boolean hasMember(Class<?> owner, MemberRefEntry member) {
        Deque<Class<?>> types = new ArrayDeque<>(List.of(owner));
        while (!types.isEmpty()) {
            Class<?> type = types.pop();
            if (declares(type, member)) {
                return true;
            }
            if (type.getSuperclass() != null) {
                types.push(type.getSuperclass());
            }
            types.addAll(List.of(type.getInterfaces()));
        }
        return false;
    }

    private static boolean declares(Class<?> type, MemberRefEntry member) {
        String name = member.name().stringValue();
        String descriptor = member.type().stringValue();
        if (member instanceof FieldRefEntry) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getName().equals(name) && field.getType().descriptorString().equals(descriptor)) {
                    return true;
                }
            }
            return false;
        }
        if (name.equals("<init>")) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                if (descriptor(constructor.getParameterTypes(), void.class).equals(descriptor)) {
                    return true;
                }
            }
            return false;
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)
                    && descriptor(method.getParameterTypes(), method.getReturnType()).equals(descriptor)) {
                return true;
            }
        }
        return false;
    }

    private static String descriptor(Class<?>[] parameters, Class<?> returnType) {
        StringBuilder descriptor = new StringBuilder("(");
        for (Class<?> parameter : parameters) {
            descriptor.append(parameter.descriptorString());
        }
        return descriptor.append(')').append(returnType.descriptorString()).toString();
    }

    private static String run(String method) throws Exception {
        try (URLClassLoader loader = loaderWithBouncyCastleFips()) {
            Class<?> run = loader.loadClass(Run.class.getName());
            return (String) run.getMethod(method).invoke(null);
        }
    }

    private static URLClassLoader loaderWithBouncyCastleFips() throws IOException {
        URL mainClasses = PdfWriter.class.getProtectionDomain().getCodeSource().getLocation();
        URL testClasses = Run.class.getProtectionDomain().getCodeSource().getLocation();
        URL[] jars = fipsJars();
        URL[] urls = new URL[2 + jars.length];
        urls[0] = mainClasses;
        urls[1] = testClasses;
        System.arraycopy(jars, 0, urls, 2, jars.length);
        return new URLClassLoader(urls, ClassLoader.getPlatformClassLoader());
    }

    private static URL[] fipsJars() throws IOException {
        Path fipsDirectory = Path.of("target", "bc-fips");
        URL[] urls = new URL[FIPS_JARS.length];
        for (int i = 0; i < FIPS_JARS.length; i++) {
            Path jar = fipsDirectory.resolve(FIPS_JARS[i]);
            if (!Files.isRegularFile(jar)) {
                throw new IOException(jar.toAbsolutePath() + " is missing; the Maven build copies it");
            }
            urls[i] = jar.toUri().toURL();
        }
        return urls;
    }

    /**
     * Runs in the class loader with BouncyCastle FIPS. The provider is not registered with {@link Security}, so that
     * the other tests of the JVM are not affected; it is passed to the BouncyCastle builders instead.
     */
    public static final class Run {

        private static final String SUBJECT = "CN=OpenPDF FIPS test";

        private Run() {
        }

        public static String providerName() {
            return BouncyCastleHelper.getProvider().getName();
        }

        public static String signAndVerify() throws Exception {
            KeyPair keys = rsaKeys();
            X509Certificate certificate = selfSigned(keys);
            ByteArrayOutputStream plain = new ByteArrayOutputStream();
            try (Document document = new Document()) {
                PdfWriter.getInstance(document, plain);
                document.open();
                document.add(new Paragraph("Signed with BouncyCastle FIPS"));
            }
            ByteArrayOutputStream signed = new ByteArrayOutputStream();
            PdfStamper stamper = PdfStamper.createSignature(new PdfReader(plain.toByteArray()), signed, (String) null);
            stamper.getSignatureAppearance().setCrypto(keys.getPrivate(), new Certificate[] {certificate}, null,
                    PdfSignatureAppearance.WINCER_SIGNED);
            stamper.close();
            try (PdfReader reader = new PdfReader(signed.toByteArray())) {
                AcroFields fields = reader.getAcroFields();
                PdfPKCS7 pkcs7 = fields.verifySignature(fields.getSignedFieldNames().getFirst());
                if (!pkcs7.verify()) {
                    return "not verified";
                }
                return "verified " + pkcs7.getSigningCertificate().getSubjectX500Principal().getName();
            }
        }

        public static String encryptWithCertificateAndRead() throws Exception {
            KeyPair keys = rsaKeys();
            X509Certificate certificate = selfSigned(keys);
            Path file = Files.createTempFile("bc-fips", ".pdf");
            try {
                try (OutputStream out = new FileOutputStream(file.toFile());
                        Document document = new Document()) {
                    PdfWriter writer = PdfWriter.getInstance(document, out);
                    writer.setEncryption(new Certificate[] {certificate}, new int[] {PdfWriter.ALLOW_PRINTING},
                            PdfWriter.ENCRYPTION_AES_256_V3);
                    document.open();
                    document.add(new Paragraph("Encrypted with BouncyCastle FIPS"));
                }
                try (PdfReader reader = new PdfReader(file.toString(), certificate, keys.getPrivate(), null)) {
                    return new PdfTextExtractor(reader).getTextFromPage(1);
                }
            } finally {
                Files.deleteIfExists(file);
            }
        }

        public static String ocspRequestSize() throws Exception {
            KeyPair keys = rsaKeys();
            X509Certificate issuer = selfSigned(keys);
            Method generate = OcspClientBouncyCastle.class.getDeclaredMethod("generateOCSPRequest",
                    X509Certificate.class, BigInteger.class);
            generate.setAccessible(true);
            OCSPReq request = (OCSPReq) generate.invoke(null, issuer, BigInteger.valueOf(42));
            return String.valueOf(request.getEncoded().length);
        }

        private static KeyPair rsaKeys() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", provider());
            generator.initialize(2048);
            return generator.generateKeyPair();
        }

        private static X509Certificate selfSigned(KeyPair keys) throws Exception {
            Date from = new Date(System.currentTimeMillis() - 86_400_000L);
            Date to = new Date(System.currentTimeMillis() + 86_400_000L);
            JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(new X500Name(SUBJECT),
                    BigInteger.ONE, from, to, new X500Name(SUBJECT), keys.getPublic());
            return new JcaX509CertificateConverter().setProvider(provider()).getCertificate(builder.build(
                    new JcaContentSignerBuilder("SHA256withRSA").setProvider(provider()).build(keys.getPrivate())));
        }

        private static Provider provider() {
            return BouncyCastleHelper.getProvider();
        }
    }
}
