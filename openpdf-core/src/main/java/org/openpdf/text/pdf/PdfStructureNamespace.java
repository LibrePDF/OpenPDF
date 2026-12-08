package org.openpdf.text.pdf;

/**
 * A structure namespace of PDF 2.0 (ISO 32000-2, 14.7.4). It names the set of structure types a structure element
 * belongs to, for example the standard structure types of PDF 2.0 or MathML. Get a namespace with
 * {@link PdfStructureTreeRoot#getNamespace(String)} and set it with
 * {@link PdfStructureElement#setNamespace(PdfStructureNamespace)}.
 */
public class PdfStructureNamespace extends PdfDictionary {

    /**
     * The standard structure namespace of PDF 1.7, the namespace of an element without a namespace.
     */
    public static final String PDF_1_7 = "http://iso.org/pdf/ssn";
    /**
     * The standard structure namespace of PDF 2.0.
     */
    public static final String PDF_2_0 = "http://iso.org/pdf2/ssn";
    /**
     * The namespace of MathML 3.0.
     */
    public static final String MATHML = "http://www.w3.org/1998/Math/MathML";

    private final String namespaceUri;
    private final PdfIndirectReference reference;

    PdfStructureNamespace(PdfWriter writer, String namespaceUri) {
        super(PdfName.NAMESPACE);
        if (namespaceUri == null || namespaceUri.isBlank()) {
            throw new IllegalArgumentException("The namespace URI must not be blank.");
        }
        this.namespaceUri = namespaceUri;
        put(PdfName.NS, new PdfString(namespaceUri, PdfObject.TEXT_UNICODE));
        reference = writer.getPdfIndirectReference();
    }

    /**
     * Gets the URI of this namespace.
     *
     * @return the URI
     */
    public String getNamespaceUri() {
        return namespaceUri;
    }

    /**
     * Gets the reference this namespace is written to.
     *
     * @return the reference
     */
    public PdfIndirectReference getReference() {
        return reference;
    }
}
