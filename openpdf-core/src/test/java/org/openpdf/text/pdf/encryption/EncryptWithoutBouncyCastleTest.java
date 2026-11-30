package org.openpdf.text.pdf.encryption;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfWriter;

/**
 * BouncyCastle is an optional dependency. Encrypting a document with a password, and reading it, must work without
 * it. Only certificate encryption and signatures need BouncyCastle.
 */
class EncryptWithoutBouncyCastleTest {

    @Test
    @SuppressWarnings("unchecked")
    void encryptsAndDecryptsWithPasswordWithoutBouncyCastle() throws Exception {
        URL[] classPath = {
                PdfWriter.class.getProtectionDomain().getCodeSource().getLocation(),
                EncryptionScenario.class.getProtectionDomain().getCodeSource().getLocation()};

        // the parent only knows the classes of the Java runtime, so that the libraries of the test class path are
        // not visible
        try (URLClassLoader loader = new URLClassLoader(classPath, ClassLoader.getPlatformClassLoader())) {
            assertThatThrownBy(() -> loader.loadClass("org.bouncycastle.cms.CMSException"))
                    .isInstanceOf(ClassNotFoundException.class);

            Callable<List<String>> scenario = (Callable<List<String>>) loader
                    .loadClass(EncryptionScenario.class.getName()).getDeclaredConstructor().newInstance();
            assertThat(scenario.getClass().getClassLoader()).isSameAs(loader);

            assertThat(scenario.call()).hasSize(4).containsOnly(EncryptionScenario.TEXT);
        }
    }
}
