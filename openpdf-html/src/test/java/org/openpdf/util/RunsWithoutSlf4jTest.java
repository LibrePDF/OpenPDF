package org.openpdf.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.net.URL;
import java.net.URLClassLoader;
import org.htmlunit.cyberneko.parsers.DOMParser;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;

/**
 * openpdf-html does not depend on SLF4J: its classes must load without SLF4J on the class path.
 */
class RunsWithoutSlf4jTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "org.openpdf.util.XRLog",
            "org.openpdf.util.Configuration",
            "org.openpdf.layout.BoxBuilder",
            "org.openpdf.pdf.ITextFontResolver",
            "org.openpdf.pdf.CJKFontResolver",
            "org.openpdf.resource.FSEntityResolver",
            "org.openpdf.swing.DelegatingUserAgent",
            "org.openpdf.swing.SwingReplacedElementFactory"})
    void classLoadsWithoutSlf4j(String className) throws Exception {
        URL[] classPath = {location(XRLog.class), location(Document.class), location(DOMParser.class)};
        try (URLClassLoader loader = new URLClassLoader(classPath, ClassLoader.getPlatformClassLoader())) {
            assertThatCode(() -> loader.loadClass("org.slf4j.LoggerFactory"))
                    .isInstanceOf(ClassNotFoundException.class);

            Class<?> loaded = Class.forName(className, true, loader);

            assertThat(loaded.getClassLoader()).isSameAs(loader);
        }
    }

    private static URL location(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation();
    }
}
