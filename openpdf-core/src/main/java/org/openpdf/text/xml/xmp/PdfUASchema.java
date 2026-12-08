package org.openpdf.text.xml.xmp;

import java.util.List;

/**
 * The PDF/UA identification schema ({@code pdfuaid} prefix) of ISO 14289. The XMP metadata of a PDF/UA document names
 * the part of ISO 14289 it conforms to with the {@code pdfuaid:part} property, and a PDF/UA-2 document also the
 * revision of the part with the {@code pdfuaid:rev} property.
 * <p>
 * {@link org.openpdf.text.pdf.PdfWriter#createXmpMetadata()} adds this schema to the metadata of a document with
 * {@link org.openpdf.text.pdf.PdfWriter#setPDFUAConformance(int)}.
 */
public class PdfUASchema extends XmpSchema {

    /**
     * The prefix of the PDF/UA identification schema.
     */
    public static final String PREFIX = "pdfuaid";
    /**
     * The namespace URI of the PDF/UA identification schema.
     */
    public static final String NAMESPACE_URI = "http://www.aiim.org/pdfua/ns/id/";
    /**
     * The part of ISO 14289 the document conforms to, for example 1 for PDF/UA-1.
     */
    public static final String PART = PREFIX + ":part";
    /**
     * The revision of the part of ISO 14289, the year of its publication, for example 2024 for PDF/UA-2.
     */
    public static final String REV = PREFIX + ":rev";
    /**
     * The revision of ISO 14289-2 that PDF/UA-2 documents identify with {@link #REV}.
     */
    public static final String PDFUA2_REVISION = "2024";

    private static final long serialVersionUID = -2393582817465011926L;

    /**
     * Creates a PDF/UA identification schema. For part 2 the schema has the revision {@value #PDFUA2_REVISION}.
     *
     * @param part the part of ISO 14289 the document conforms to, 1 for PDF/UA-1 or 2 for PDF/UA-2
     */
    public PdfUASchema(int part) {
        super("xmlns:" + PREFIX + "=\"" + NAMESPACE_URI + "\"");
        setProperty(PART, String.valueOf(part));
        if (part == 2) {
            setProperty(REV, PDFUA2_REVISION);
        }
    }

    /**
     * Gets the PDF/A extension schema that describes the PDF/UA identification schema. PDF/A requires it in the XMP
     * metadata of a document that conforms to both PDF/A and PDF/UA, as the {@code pdfuaid} namespace is not one of
     * the predefined namespaces of PDF/A.
     *
     * @return the description of the schema
     */
    public static PdfAExtensionSchema.Schema getPdfAExtensionSchema() {
        return new PdfAExtensionSchema.Schema("PDF/UA Universal Accessibility Schema", NAMESPACE_URI, PREFIX,
                List.of(new PdfAExtensionSchema.Property("part", "Integer", PdfAExtensionSchema.Property.INTERNAL,
                        "Indicates, which part of ISO 14289 standard is followed")));
    }
}
