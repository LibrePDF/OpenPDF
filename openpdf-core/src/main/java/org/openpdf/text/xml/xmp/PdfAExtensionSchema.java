package org.openpdf.text.xml.xmp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The PDF/A extension schema container ({@code pdfaExtension:schemas}) of the XMP metadata. PDF/A (ISO 19005-1, 6.7.8,
 * and ISO 19005-2 and -3, 6.6.2.3) allows XMP properties of a namespace that is not predefined only if the metadata
 * describes that namespace in an extension schema. Examples are the {@code fx} properties of ZUGFeRD and Factur-X
 * electronic invoices, see {@link FacturXSchema}.
 * <p>
 * Add the descriptions with {@link #addSchema(Schema)} and write the container with
 * {@link XmpWriter#addRdfDescription(XmpSchema)}, or let {@link org.openpdf.text.pdf.PdfWriter#createXmpMetadata()}
 * write it for the schemas added with
 * {@link org.openpdf.text.pdf.PdfWriter#addXmpSchema(XmpSchema, PdfAExtensionSchema.Schema)}.
 */
public class PdfAExtensionSchema extends XmpSchema {

    /**
     * The namespace URI of the extension schema container.
     */
    public static final String NAMESPACE_URI = "http://www.aiim.org/pdfa/ns/extension/";
    /**
     * The namespace URI of the schema descriptions.
     */
    public static final String SCHEMA_NAMESPACE_URI = "http://www.aiim.org/pdfa/ns/schema#";
    /**
     * The namespace URI of the property descriptions.
     */
    public static final String PROPERTY_NAMESPACE_URI = "http://www.aiim.org/pdfa/ns/property#";

    private static final long serialVersionUID = 2862174325482734528L;

    private final List<Schema> schemas = new ArrayList<>();

    /**
     * Creates an empty extension schema container.
     */
    public PdfAExtensionSchema() {
        super("xmlns:pdfaExtension=\"" + NAMESPACE_URI + "\" xmlns:pdfaSchema=\"" + SCHEMA_NAMESPACE_URI
                + "\" xmlns:pdfaProperty=\"" + PROPERTY_NAMESPACE_URI + "\"");
    }

    /**
     * Adds the description of a schema. A description with the same namespace URI as one that was added before is
     * ignored.
     *
     * @param schema the description of the schema
     */
    public void addSchema(Schema schema) {
        Objects.requireNonNull(schema, "schema");
        boolean known = schemas.stream().anyMatch(s -> s.namespaceUri().equals(schema.namespaceUri()));
        if (!known) {
            schemas.add(schema);
        }
    }

    /**
     * Gets the descriptions of the schemas.
     *
     * @return the descriptions, in the order they were added
     */
    public List<Schema> getSchemas() {
        return Collections.unmodifiableList(schemas);
    }

    /**
     * Tells if the container has no schema descriptions.
     *
     * @return {@code true} if no schema was added
     */
    @Override
    public synchronized boolean isEmpty() {
        return schemas.isEmpty();
    }

    @Override
    public synchronized String toString() {
        StringBuilder buf = new StringBuilder("<pdfaExtension:schemas><rdf:Bag>");
        for (Schema schema : schemas) {
            buf.append("<rdf:li rdf:parseType=\"Resource\">");
            element(buf, "pdfaSchema:schema", schema.description());
            element(buf, "pdfaSchema:namespaceURI", schema.namespaceUri());
            element(buf, "pdfaSchema:prefix", schema.prefix());
            buf.append("<pdfaSchema:property><rdf:Seq>");
            for (Property property : schema.properties()) {
                buf.append("<rdf:li rdf:parseType=\"Resource\">");
                element(buf, "pdfaProperty:name", property.name());
                element(buf, "pdfaProperty:valueType", property.valueType());
                element(buf, "pdfaProperty:category", property.category());
                element(buf, "pdfaProperty:description", property.description());
                buf.append("</rdf:li>");
            }
            buf.append("</rdf:Seq></pdfaSchema:property>");
            buf.append("</rdf:li>");
        }
        buf.append("</rdf:Bag></pdfaExtension:schemas>");
        return buf.toString();
    }

    @Override
    public synchronized boolean equals(Object o) {
        return o instanceof PdfAExtensionSchema other && schemas.equals(other.schemas);
    }

    @Override
    public synchronized int hashCode() {
        return schemas.hashCode();
    }

    private static void element(StringBuilder buf, String name, String value) {
        buf.append('<').append(name).append('>').append(escape(value)).append("</").append(name).append('>');
    }

    /**
     * The description of an XMP schema ({@code pdfaSchema}).
     *
     * @param description  a description of the schema, for example "Factur-X PDFA Extension Schema"
     * @param namespaceUri the namespace URI of the schema
     * @param prefix       the preferred namespace prefix of the schema
     * @param properties   the descriptions of the properties of the schema
     */
    public record Schema(String description, String namespaceUri, String prefix, List<Property> properties) {

        /**
         * Creates the description of an XMP schema.
         */
        public Schema {
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(namespaceUri, "namespaceUri");
            Objects.requireNonNull(prefix, "prefix");
            properties = List.copyOf(properties);
        }
    }

    /**
     * The description of an XMP property ({@code pdfaProperty}).
     *
     * @param name        the name of the property, without the namespace prefix
     * @param valueType   the value type, for example {@code Text}, {@code Date} or {@code Integer}
     * @param category    {@link #EXTERNAL} if the value is set by the user, {@link #INTERNAL} if it is computed from the
     *                    document
     * @param description a description of the property
     */
    public record Property(String name, String valueType, String category, String description) {

        /**
         * The category of a property whose value is set by the user.
         */
        public static final String EXTERNAL = "external";
        /**
         * The category of a property whose value is computed from the document.
         */
        public static final String INTERNAL = "internal";

        /**
         * Creates the description of an XMP property.
         */
        public Property {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(valueType, "valueType");
            Objects.requireNonNull(category, "category");
            Objects.requireNonNull(description, "description");
        }
    }
}
