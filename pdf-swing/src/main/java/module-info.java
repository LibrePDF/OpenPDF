/**
 * RUPS, a Swing application to look inside PDF files, built on OpenPDF.
 */
module com.github.librepdf.pdfSwing {
    requires transitive com.github.librepdf.openpdf;
    requires transitive java.desktop;
    requires transitive java.xml;
    requires java.logging;

    exports org.openpdf.rups;
    exports org.openpdf.rups.controller;
    exports org.openpdf.rups.io;
    exports org.openpdf.rups.io.filters;
    exports org.openpdf.rups.model;
    exports org.openpdf.rups.view;
    exports org.openpdf.rups.view.icons;
    exports org.openpdf.rups.view.itext;
    exports org.openpdf.rups.view.itext.treenodes;
    exports org.openpdf.rups.view.models;
}
