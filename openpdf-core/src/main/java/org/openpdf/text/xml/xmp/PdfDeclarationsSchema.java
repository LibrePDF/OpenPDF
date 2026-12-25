package org.openpdf.text.xml.xmp;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The PDF Declarations schema ({@code pdfd} prefix) of the PDF Association. A PDF Declaration states in the XMP
 * metadata that the document conforms to a standard or a profile, which is identified by a URI in the
 * {@code pdfd:conformsTo} property. Well-Tagged PDF (WTPDF) is identified by the declarations
 * {@link #WTPDF_ACCESSIBILITY_1_0} and {@link #WTPDF_REUSE_1_0}.
 * <p>
 * Add the schema with {@link org.openpdf.text.pdf.PdfWriter#addXmpSchema(XmpSchema)} before the XMP metadata is
 * created. A declaration is a claim of the application: OpenPDF does not check that the document conforms to what is
 * declared. A document that is created with {@link org.openpdf.text.pdf.PdfWriter#PDFUA2} and conforms to PDF/UA-2
 * meets the requirements of both conformance levels of WTPDF 1.0.
 */
public class PdfDeclarationsSchema extends XmpSchema {

    /**
     * The prefix of the PDF Declarations schema.
     */
    public static final String PREFIX = "pdfd";
    /**
     * The namespace URI of the PDF Declarations schema.
     */
    public static final String NAMESPACE_URI = "http://pdfa.org/declarations/";
    /**
     * The bag of declarations.
     */
    public static final String DECLARATIONS = PREFIX + ":declarations";
    /**
     * The URI of the standard or profile a declaration is about.
     */
    public static final String CONFORMS_TO = PREFIX + ":conformsTo";
    /**
     * The declaration of the conformance level for accessibility of Well-Tagged PDF 1.0.
     */
    public static final String WTPDF_ACCESSIBILITY_1_0 = "http://pdfa.org/declarations/wtpdf#accessibility1.0";
    /**
     * The declaration of the conformance level for reuse of Well-Tagged PDF 1.0.
     */
    public static final String WTPDF_REUSE_1_0 = "http://pdfa.org/declarations/wtpdf#reuse1.0";

    private static final long serialVersionUID = 4689126077290310471L;

    private final List<String> declarations = new ArrayList<>();

    /**
     * Creates a PDF Declarations schema with the given declarations.
     *
     * @param conformsTo the URIs of the standards or profiles the document conforms to
     */
    public PdfDeclarationsSchema(String... conformsTo) {
        super("xmlns:" + PREFIX + "=\"" + NAMESPACE_URI + "\"");
        for (String uri : conformsTo) {
            addDeclaration(uri);
        }
    }

    /**
     * Adds a declaration. A URI that was added before is not added again.
     *
     * @param conformsTo the URI of the standard or profile the document conforms to
     */
    public final void addDeclaration(String conformsTo) {
        Objects.requireNonNull(conformsTo, "conformsTo");
        if (declarations.contains(conformsTo)) {
            return;
        }
        declarations.add(conformsTo);
        StringBuilder bag = new StringBuilder("<rdf:Bag>");
        for (String uri : declarations) {
            bag.append("<rdf:li rdf:parseType=\"Resource\"><").append(CONFORMS_TO).append('>')
                    .append(escape(uri))
                    .append("</").append(CONFORMS_TO).append("></rdf:li>");
        }
        bag.append("</rdf:Bag>");
        put(DECLARATIONS, bag.toString());
    }

    /**
     * Gets the declarations of this schema.
     *
     * @return the URIs of the standards or profiles the document conforms to
     */
    public List<String> getDeclarations() {
        return List.copyOf(declarations);
    }
}
