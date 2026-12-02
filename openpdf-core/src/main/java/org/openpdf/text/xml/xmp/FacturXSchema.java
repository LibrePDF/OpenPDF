package org.openpdf.text.xml.xmp;

import java.util.List;

/**
 * The XMP properties of a ZUGFeRD or Factur-X electronic invoice ({@code fx} prefix). A ZUGFeRD 2.1 or later and
 * Factur-X invoice is a PDF/A-3 document with the invoice XML as an associated file. The XMP metadata names that file
 * and the profile of the invoice with these properties, and describes them in a PDF/A extension schema, see
 * {@link #getPdfAExtensionSchema()}.
 * <pre>{@code
 * FacturXSchema fx = new FacturXSchema();
 * fx.setDocumentFileName(FacturXSchema.FACTUR_X_FILE_NAME);
 * fx.setConformanceLevel(FacturXSchema.EN_16931);
 * writer.addXmpSchema(fx, fx.getPdfAExtensionSchema());
 * writer.createXmpMetadata();
 * }</pre>
 */
public class FacturXSchema extends XmpSchema {

    /**
     * The namespace URI of Factur-X 1.0 and ZUGFeRD 2.1 and later.
     */
    public static final String FACTUR_X_NAMESPACE_URI = "urn:factur-x:pdfa:CrossIndustryDocument:invoice:1p0#";
    /**
     * The namespace URI of ZUGFeRD 2.0.
     */
    public static final String ZUGFERD_2P0_NAMESPACE_URI = "urn:zugferd:pdfa:CrossIndustryDocument:invoice:2p0#";
    /**
     * The namespace prefix of the properties.
     */
    public static final String PREFIX = "fx";
    /**
     * The name of the invoice XML in Factur-X and ZUGFeRD 2.1 and later.
     */
    public static final String FACTUR_X_FILE_NAME = "factur-x.xml";
    /**
     * The name of the invoice XML of an XRechnung profile in ZUGFeRD 2.1 and later.
     */
    public static final String XRECHNUNG_FILE_NAME = "xrechnung.xml";
    /**
     * The document type of an invoice.
     */
    public static final String INVOICE = "INVOICE";
    /**
     * The conformance level (profile) MINIMUM.
     */
    public static final String MINIMUM = "MINIMUM";
    /**
     * The conformance level (profile) BASIC WL.
     */
    public static final String BASIC_WL = "BASIC WL";
    /**
     * The conformance level (profile) BASIC.
     */
    public static final String BASIC = "BASIC";
    /**
     * The conformance level (profile) EN 16931, also called COMFORT.
     */
    public static final String EN_16931 = "EN 16931";
    /**
     * The conformance level (profile) EXTENDED.
     */
    public static final String EXTENDED = "EXTENDED";
    /**
     * The conformance level (profile) XRECHNUNG.
     */
    public static final String XRECHNUNG = "XRECHNUNG";

    /**
     * The property with the name of the invoice XML.
     */
    public static final String DOCUMENT_FILE_NAME = "fx:DocumentFileName";
    /**
     * The property with the document type.
     */
    public static final String DOCUMENT_TYPE = "fx:DocumentType";
    /**
     * The property with the version of the XML schema of the invoice.
     */
    public static final String VERSION = "fx:Version";
    /**
     * The property with the conformance level (profile) of the invoice.
     */
    public static final String CONFORMANCE_LEVEL = "fx:ConformanceLevel";

    private static final long serialVersionUID = -4520412961417532094L;

    private final String namespaceUri;

    /**
     * Creates the properties of a Factur-X or ZUGFeRD 2.1 or later invoice, with the document type
     * {@link #INVOICE} and the version {@code 1.0}.
     */
    public FacturXSchema() {
        this(FACTUR_X_NAMESPACE_URI);
    }

    /**
     * Creates the properties of an invoice with the document type {@link #INVOICE} and the version {@code 1.0}.
     *
     * @param namespaceUri the namespace URI, {@link #FACTUR_X_NAMESPACE_URI} or {@link #ZUGFERD_2P0_NAMESPACE_URI}
     */
    public FacturXSchema(String namespaceUri) {
        super("xmlns:" + PREFIX + "=\"" + namespaceUri + "\"");
        this.namespaceUri = namespaceUri;
        setDocumentType(INVOICE);
        setVersion("1.0");
    }

    /**
     * Sets the name of the invoice XML, which is the name of the associated file.
     *
     * @param fileName the file name, for example {@link #FACTUR_X_FILE_NAME}
     */
    public void setDocumentFileName(String fileName) {
        setProperty(DOCUMENT_FILE_NAME, fileName);
    }

    /**
     * Sets the document type.
     *
     * @param documentType the document type, usually {@link #INVOICE}
     */
    public void setDocumentType(String documentType) {
        setProperty(DOCUMENT_TYPE, documentType);
    }

    /**
     * Sets the version of the XML schema of the invoice.
     *
     * @param version the version, for example {@code 1.0}
     */
    public void setVersion(String version) {
        setProperty(VERSION, version);
    }

    /**
     * Sets the conformance level (profile) of the invoice.
     *
     * @param conformanceLevel the conformance level, for example {@link #EN_16931}
     */
    public void setConformanceLevel(String conformanceLevel) {
        setProperty(CONFORMANCE_LEVEL, conformanceLevel);
    }

    /**
     * Gets the namespace URI of the properties.
     *
     * @return the namespace URI
     */
    public String getNamespaceUri() {
        return namespaceUri;
    }

    /**
     * Gets the PDF/A extension schema that describes these properties. PDF/A requires it in the XMP metadata.
     *
     * @return the description of the schema
     */
    public PdfAExtensionSchema.Schema getPdfAExtensionSchema() {
        String external = PdfAExtensionSchema.Property.EXTERNAL;
        return new PdfAExtensionSchema.Schema("Factur-X PDFA Extension Schema", namespaceUri, PREFIX, List.of(
                new PdfAExtensionSchema.Property("DocumentFileName", "Text", external,
                        "The name of the embedded XML document"),
                new PdfAExtensionSchema.Property("DocumentType", "Text", external,
                        "The type of the hybrid document in capital letters, e.g. INVOICE or ORDER"),
                new PdfAExtensionSchema.Property("Version", "Text", external,
                        "The actual version of the standard applying to the embedded XML document"),
                new PdfAExtensionSchema.Property("ConformanceLevel", "Text", external,
                        "The conformance level of the embedded XML document")));
    }

    @Override
    public synchronized boolean equals(Object o) {
        return super.equals(o) && o instanceof FacturXSchema other && namespaceUri.equals(other.namespaceUri);
    }

    @Override
    public synchronized int hashCode() {
        return 31 * super.hashCode() + namespaceUri.hashCode();
    }
}
