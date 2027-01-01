package org.openpdf.rups;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.lang.module.Configuration;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Loads RUPS as a named module, the way an application on the module path or a jlink image sees it. The other tests
 * run on the class path.
 */
class ModuleTest {

    private static final String MODULE_NAME = "com.github.librepdf.pdfSwing";

    @Test
    void pdfFileIsReadInTheModule() throws Exception {
        ClassLoader loader = moduleLayer().findLoader(MODULE_NAME);
        Class<?> pdfFileClass = loader.loadClass("org.openpdf.rups.model.PdfFile");
        Module module = pdfFileClass.getModule();
        assertThat(module.getName()).isEqualTo(MODULE_NAME);
        // jlink refuses automatic modules
        assertThat(module.getDescriptor().isAutomatic()).isFalse();
        // PdfFile.getPdfReader() returns an OpenPDF PdfReader, so users of RUPS must be able to read OpenPDF
        assertThat(module.getDescriptor().requires())
                .filteredOn(requires -> requires.name().equals("com.github.librepdf.openpdf"))
                .singleElement()
                .satisfies(requires -> assertThat(requires.modifiers())
                        .contains(ModuleDescriptor.Requires.Modifier.TRANSITIVE));

        Object pdfFile = pdfFileClass.getConstructor(byte[].class).newInstance((Object) onePagePdf());
        Object reader = pdfFileClass.getMethod("getPdfReader").invoke(pdfFile);
        assertThat(reader.getClass().getModule().getName()).isEqualTo("com.github.librepdf.openpdf");
        assertThat(reader.getClass().getMethod("getNumberOfPages").invoke(reader)).isEqualTo(1);
    }

    private static byte[] onePagePdf() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph("Hello from the module"));
        }
        return out.toByteArray();
    }

    private static ModuleLayer moduleLayer() throws Exception {
        Path rupsClasses = Path.of(Rups.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path openPdfClasses = Path.of(Document.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        ModuleLayer boot = ModuleLayer.boot();
        Configuration configuration = boot.configuration()
                .resolve(ModuleFinder.of(rupsClasses, openPdfClasses), ModuleFinder.of(), Set.of(MODULE_NAME));
        return boot.defineModulesWithOneLoader(configuration, ClassLoader.getPlatformClassLoader());
    }
}
