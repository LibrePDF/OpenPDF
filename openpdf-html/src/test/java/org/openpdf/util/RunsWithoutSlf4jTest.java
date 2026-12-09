package org.openpdf.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.net.URLClassLoader;
import org.htmlunit.cyberneko.parsers.DOMParser;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.layout.BoxBuilder;
import org.openpdf.pdf.CJKFontResolver;
import org.openpdf.pdf.ITextFontResolver;
import org.openpdf.resource.FSEntityResolver;
import org.openpdf.swing.DelegatingUserAgent;
import org.openpdf.swing.SwingReplacedElementFactory;
import org.openpdf.text.Document;

/**
 * openpdf-html does not depend on SLF4J: its classes must load without SLF4J on the class path.
 */
class RunsWithoutSlf4jTest {

    @ParameterizedTest
    @ValueSource(classes = {
            XRLog.class,
            Configuration.class,
            BoxBuilder.class,
            ITextFontResolver.class,
            CJKFontResolver.class,
            FSEntityResolver.class,
            DelegatingUserAgent.class,
            SwingReplacedElementFactory.class})
    void classLoadsWithoutSlf4j(Class<?> type) throws Exception {
        URL[] classPath = {location(XRLog.class), location(Document.class), location(DOMParser.class)};
        try (URLClassLoader loader = new URLClassLoader(classPath, ClassLoader.getPlatformClassLoader())) {
            assertThatCode(() -> loader.loadClass("org.slf4j.LoggerFactory"))
                    .isInstanceOf(ClassNotFoundException.class);

            Class<?> loaded = loader.loadClass(type.getName());
            MethodHandles.lookup().ensureInitialized(loaded);

            assertThat(loaded.getClassLoader()).isSameAs(loader);
        }
    }

    private static URL location(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation();
    }
}
