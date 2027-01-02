package org.openpdf.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.module.Configuration;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Loads the toolbox as a named module, the way an application on the module path or a jlink image sees it. The other
 * tests run on the class path.
 */
class ModuleTest {

    private static final String MODULE_NAME = "com.github.librepdf.pdfToolbox";

    @TempDir
    Path tempDir;

    @Test
    void toolsAreFoundInTheModule() throws Exception {
        ClassLoader loader = moduleLayer().findLoader(MODULE_NAME);
        Module module = loader.loadClass("org.openpdf.toolbox.Toolbox").getModule();
        assertThat(module.getName()).isEqualTo(MODULE_NAME);
        // jlink refuses automatic modules
        assertThat(module.getDescriptor().isAutomatic()).isFalse();
        // The tools take and return OpenPDF types, so users of the toolbox must be able to read OpenPDF
        assertThat(module.getDescriptor().requires())
                .filteredOn(requires -> requires.name().equals("com.github.librepdf.openpdf"))
                .singleElement()
                .satisfies(requires -> assertThat(requires.modifiers())
                        .contains(ModuleDescriptor.Requires.Modifier.TRANSITIVE));
        // As an automatic module, the toolbox exported all its packages
        assertThat(module.getDescriptor().exports())
                .extracting(ModuleDescriptor.Exports::source)
                .containsExactlyInAnyOrderElementsOf(module.getPackages());

        // The menu of the toolbox reads tools.txt with its class loader and loads each plugin by its name
        Properties tools = new Properties();
        try (InputStream in = loader.getResourceAsStream("tools.txt")) {
            assertThat(in).isNotNull();
            tools.load(in);
        }
        assertThat(tools).isNotEmpty();
        for (Object plugin : tools.values()) {
            // tools.txt still lists the TIFF plugins, which were removed; the toolbox skips them
            if (getClass().getClassLoader().getResource(((String) plugin).replace('.', '/') + ".class") != null) {
                assertThat(Class.forName((String) plugin, false, loader).getModule()).isEqualTo(module);
            }
        }

        File first = onePagePdf("first.pdf");
        File second = onePagePdf("second.pdf");
        File target = tempDir.resolve("concat.pdf").toFile();
        loader.loadClass("org.openpdf.tools.ConcatPdf")
                .getMethod("concat", List.class, File.class)
                .invoke(null, List.of(first, second), target);
        try (PdfReader reader = new PdfReader(target.getPath())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
        }
    }

    private File onePagePdf(String name) throws IOException {
        File file = tempDir.resolve(name).toFile();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, new FileOutputStream(file));
            document.open();
            document.add(new Paragraph(name));
        }
        return file;
    }

    private static ModuleLayer moduleLayer() throws Exception {
        Path toolboxClasses = Path.of(ConcatPdf.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path openPdfClasses = Path.of(Document.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        ModuleLayer boot = ModuleLayer.boot();
        Configuration configuration = boot.configuration()
                .resolve(ModuleFinder.of(toolboxClasses, openPdfClasses), ModuleFinder.of(), Set.of(MODULE_NAME));
        return boot.defineModulesWithOneLoader(configuration, ClassLoader.getPlatformClassLoader());
    }
}
