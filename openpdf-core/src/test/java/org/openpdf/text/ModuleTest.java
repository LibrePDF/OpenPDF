package org.openpdf.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.lang.module.Configuration;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Loads OpenPDF as a named module, the way an application on the module path or a jlink image sees it. The other
 * tests run on the class path.
 */
class ModuleTest {

    private static final String MODULE_NAME = "com.github.librepdf.openpdf";

    @Test
    void optionalDependenciesAreNotRequiredAtRunTime() throws Exception {
        ModuleDescriptor descriptor = finder().find(MODULE_NAME).orElseThrow().descriptor();

        assertThat(descriptor.requires())
                .filteredOn(requires -> requires.name().startsWith("org.bouncycastle")
                        || requires.name().startsWith("com.aayushatharva.brotli4j"))
                .hasSize(4)
                .allSatisfy(requires -> assertThat(requires.modifiers())
                        .contains(ModuleDescriptor.Requires.Modifier.STATIC));
    }

    @Test
    void documentIsCreatedInTheModule() throws Exception {
        ClassLoader loader = moduleLayer().findLoader(MODULE_NAME);
        Class<?> documentClass = loader.loadClass("org.openpdf.text.Document");
        Class<?> elementClass = loader.loadClass("org.openpdf.text.Element");
        assertThat(documentClass.getModule().getName()).isEqualTo(MODULE_NAME);

        String version = (String) documentClass.getMethod("getVersion").invoke(null);
        assertThat(version).matches("^OpenPDF \\d+\\.\\d+\\.\\d+(-SNAPSHOT)?$");

        // The default font of a paragraph is Helvetica, whose metrics are a resource of the module
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object document = documentClass.getConstructor().newInstance();
        loader.loadClass("org.openpdf.text.pdf.PdfWriter")
                .getMethod("getInstance", documentClass, OutputStream.class)
                .invoke(null, document, out);
        documentClass.getMethod("open").invoke(document);
        Object paragraph = loader.loadClass("org.openpdf.text.Paragraph")
                .getConstructor(String.class)
                .newInstance("Hello from the module");
        documentClass.getMethod("add", elementClass).invoke(document, paragraph);
        documentClass.getMethod("close").invoke(document);

        assertThat(new String(out.toByteArray(), 0, 5, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");
    }

    private static ModuleFinder finder() throws Exception {
        Path mainClasses = Path.of(Document.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return ModuleFinder.of(mainClasses);
    }

    private static ModuleLayer moduleLayer() throws Exception {
        ModuleLayer boot = ModuleLayer.boot();
        Configuration configuration = boot.configuration()
                .resolve(finder(), ModuleFinder.of(), Set.of(MODULE_NAME));
        return boot.defineModulesWithOneLoader(configuration, ClassLoader.getPlatformClassLoader());
    }
}
