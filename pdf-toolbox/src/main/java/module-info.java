/**
 * The OpenPDF toolbox, a Swing application and command line tools built on OpenPDF.
 */
module com.github.librepdf.pdfToolbox {
    requires transitive com.github.librepdf.openpdf;
    requires transitive java.desktop;
    requires java.datatransfer;
    requires java.logging;
    requires java.xml;

    exports org.openpdf.examples.fonts.languages;
    exports org.openpdf.toolbox;
    exports org.openpdf.toolbox.arguments;
    exports org.openpdf.toolbox.arguments.filters;
    exports org.openpdf.toolbox.plugins;
    exports org.openpdf.toolbox.plugins.watermarker;
    exports org.openpdf.toolbox.swing;
    exports org.openpdf.tools;
}
