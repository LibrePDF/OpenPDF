/**
 * Liberation fonts for OpenPDF.
 */
module com.github.librepdf.pdfFontsExtra {
    requires transitive com.github.librepdf.openpdf;

    exports org.librepdf.openpdf.fonts;

    opens liberation;
}
