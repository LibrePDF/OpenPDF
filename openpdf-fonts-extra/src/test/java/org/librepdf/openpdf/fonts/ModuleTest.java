package org.librepdf.openpdf.fonts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.lang.module.Configuration;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;

/**
 * Loads the fonts as a named module, the way an application on the module path or a jlink image sees them. The other
 * tests run on the class path.
 */
class ModuleTest {

    private static final String MODULE_NAME = "com.github.librepdf.pdfFontsExtra";

    @Test
    void fontsAreLoadedInTheModule() throws Exception {
        ModuleLayer layer = moduleLayer();
        ClassLoader loader = layer.findLoader(MODULE_NAME);
        Class<?> liberationClass = loader.loadClass("org.librepdf.openpdf.fonts.Liberation");
        assertEquals(MODULE_NAME, liberationClass.getModule().getName());
        // jlink refuses automatic modules
        ModuleDescriptor descriptor = liberationClass.getModule().getDescriptor();
        assertFalse(descriptor.isAutomatic());
        // Liberation.create() returns an OpenPDF Font, so users of the fonts must be able to read OpenPDF
        assertTrue(descriptor.requires().stream()
                .anyMatch(requires -> requires.name().equals("com.github.librepdf.openpdf")
                        && requires.modifiers().contains(ModuleDescriptor.Requires.Modifier.TRANSITIVE)));

        Thread thread = Thread.currentThread();
        ClassLoader contextLoader = thread.getContextClassLoader();
        // Without this the class path, which holds the fonts too, would find them
        thread.setContextClassLoader(loader);
        try {
            Class<?> documentClass = loader.loadClass("org.openpdf.text.Document");
            Class<?> elementClass = loader.loadClass("org.openpdf.text.Element");
            Class<?> fontClass = loader.loadClass("org.openpdf.text.Font");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Object document = documentClass.getConstructor().newInstance();
            loader.loadClass("org.openpdf.text.pdf.PdfWriter")
                    .getMethod("getInstance", documentClass, OutputStream.class)
                    .invoke(null, document, out);
            documentClass.getMethod("open").invoke(document);
            for (Object liberation : liberationClass.getEnumConstants()) {
                Object font = liberationClass.getMethod("create").invoke(liberation);
                Object paragraph = loader.loadClass("org.openpdf.text.Paragraph")
                        .getConstructor(String.class, fontClass)
                        .newInstance("Liberation " + liberation, font);
                documentClass.getMethod("add", elementClass).invoke(document, paragraph);
            }
            documentClass.getMethod("close").invoke(document);

            assertEquals("%PDF-", new String(out.toByteArray(), 0, 5, StandardCharsets.US_ASCII));
        } finally {
            thread.setContextClassLoader(contextLoader);
        }
    }

    private static ModuleLayer moduleLayer() throws Exception {
        Path fontClasses = Path.of(Liberation.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path openPdfClasses = Path.of(Document.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        ModuleLayer boot = ModuleLayer.boot();
        Configuration configuration = boot.configuration()
                .resolve(ModuleFinder.of(fontClasses, openPdfClasses), ModuleFinder.of(), Set.of(MODULE_NAME));
        return boot.defineModulesWithOneLoader(configuration, ClassLoader.getPlatformClassLoader());
    }
}
