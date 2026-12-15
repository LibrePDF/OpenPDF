/*
 * Copyright 2003 Paulo Soares
 *
 * The contents of this file are subject to the Mozilla Public License Version 1.1
 * (the "License"); you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.mozilla.org/MPL/
 *
 * Software distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTY OF ANY KIND, either express or implied. See the License
 * for the specific language governing rights and limitations under the License.
 *
 * The Original Code is 'iText, a free JAVA-PDF library'.
 *
 * The Initial Developer of the Original Code is Bruno Lowagie. Portions created by
 * the Initial Developer are Copyright (C) 1999, 2000, 2001, 2002 by Bruno Lowagie.
 * All Rights Reserved.
 * Co-Developer of the code is Paulo Soares. Portions created by the Co-Developer
 * are Copyright (C) 2000, 2001, 2002 by Paulo Soares. All Rights Reserved.
 *
 * Contributor(s): all the names of the contributors are added in the source code
 * where applicable.
 *
 * Alternatively, the contents of this file may be used under the terms of the
 * LGPL license (the "GNU LIBRARY GENERAL PUBLIC LICENSE"), in which case the
 * provisions of LGPL are applicable instead of those above.  If you wish to
 * allow use of your version of this file only under the terms of the LGPL
 * License and not to allow others to use your version of this file under
 * the MPL, indicate your decision by deleting the provisions above and
 * replace them with the notice and other provisions required by the LGPL.
 * If you do not delete the provisions above, a recipient may use your version
 * of this file under either the MPL or the GNU LIBRARY GENERAL PUBLIC LICENSE.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the MPL as stated above or under the terms of the GNU
 * Library General Public License as published by the Free Software Foundation;
 * either version 2 of the License, or any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Library general Public License for more
 * details.
 *
 * If you didn't download this code from the following link, you should check if
 * you aren't using an obsolete version:
 * https://github.com/LibrePDF/OpenPDF
 */

package org.openpdf.text.pdf;

import org.openpdf.text.error_messages.MessageLocalization;
import org.openpdf.text.pdf.collection.PdfCollectionItem;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

/**
 * Specifies a file or an URL. The file can be extern or embedded.
 *
 * @author Paulo Soares (psoares@consiste.pt)
 */
public class PdfFileSpecification extends PdfDictionary {

    protected PdfWriter writer;
    protected PdfIndirectReference ref;

    /**
     * Creates a new instance of PdfFileSpecification. The static methods are preferred.
     */
    public PdfFileSpecification() {
        super(PdfName.FILESPEC);
    }

    /**
     * Creates a file specification of type URL.
     *
     * @param writer the <CODE>PdfWriter</CODE>
     * @param url    the URL
     * @return the file specification
     */
    public static PdfFileSpecification url(PdfWriter writer, String url) {
        PdfFileSpecification fs = new PdfFileSpecification();
        fs.writer = writer;
        fs.put(PdfName.FS, PdfName.URL);
        fs.put(PdfName.F, new PdfString(url));
        return fs;
    }

    /**
     * Creates a file specification with the file embedded. The file may come from the file system or from a byte array.
     * The data is flate compressed.
     *
     * @param writer      the <CODE>PdfWriter</CODE>
     * @param filePath    the file path
     * @param fileDisplay the file information that is presented to the user
     * @param fileStore   the byte array with the file. If it is not <CODE>null</CODE> it takes precedence over
     *                    <CODE>filePath</CODE>
     * @return the file specification
     * @throws IOException on error
     */
    public static PdfFileSpecification fileEmbedded(PdfWriter writer, String filePath, String fileDisplay,
            byte[] fileStore) throws IOException {
        return fileEmbedded(writer, filePath, fileDisplay, fileStore, PdfStream.BEST_COMPRESSION);
    }

    /**
     * Creates a file specification with the file embedded. The file may come from the file system or from a byte array.
     * The data is flate compressed.
     *
     * @param writer           the <CODE>PdfWriter</CODE>
     * @param filePath         the file path
     * @param fileDisplay      the file information that is presented to the user
     * @param fileStore        the byte array with the file. If it is not <CODE>null</CODE> it takes precedence over
     *                         <CODE>filePath</CODE>
     * @param compressionLevel the compression level to be used for compressing the file it takes precedence over
     *                         <CODE>filePath</CODE>
     * @return the file specification
     * @throws IOException on error
     * @since 2.1.3
     */
    public static PdfFileSpecification fileEmbedded(PdfWriter writer, String filePath, String fileDisplay,
            byte[] fileStore, int compressionLevel) throws IOException {
        return fileEmbedded(writer, filePath, fileDisplay, fileStore, null, null, compressionLevel);
    }


    /**
     * Creates a file specification with the file embedded. The file may come from the file system or from a byte
     * array.
     *
     * @param writer      the <CODE>PdfWriter</CODE>
     * @param filePath    the file path
     * @param fileDisplay the file information that is presented to the user
     * @param fileStore   the byte array with the file. If it is not <CODE>null</CODE> it takes precedence over
     *                    <CODE>filePath</CODE>
     * @param compress    sets the compression on the data. Multimedia content will benefit little from compression
     * @return the file specification
     * @throws IOException on error
     */
    public static PdfFileSpecification fileEmbedded(PdfWriter writer, String filePath, String fileDisplay,
            byte[] fileStore, boolean compress) throws IOException {
        return fileEmbedded(writer, filePath, fileDisplay, fileStore, null, null,
                compress ? PdfStream.BEST_COMPRESSION : PdfStream.NO_COMPRESSION);
    }

    /**
     * Creates a file specification with the file embedded. The file may come from the file system or from a byte
     * array.
     *
     * @param writer        the <CODE>PdfWriter</CODE>
     * @param filePath      the file path
     * @param fileDisplay   the file information that is presented to the user
     * @param fileStore     the byte array with the file. If it is not <CODE>null</CODE> it takes precedence over
     *                      <CODE>filePath</CODE>
     * @param compress      sets the compression on the data. Multimedia content will benefit little from compression
     * @param mimeType      the optional mimeType
     * @param fileParameter the optional extra file parameters such as the creation or modification date
     * @return the file specification
     * @throws IOException on error
     */
    public static PdfFileSpecification fileEmbedded(PdfWriter writer, String filePath, String fileDisplay,
            byte[] fileStore, boolean compress, String mimeType, PdfDictionary fileParameter) throws IOException {
        return fileEmbedded(writer, filePath, fileDisplay, fileStore, mimeType, fileParameter,
                compress ? PdfStream.BEST_COMPRESSION : PdfStream.NO_COMPRESSION);
    }

    /**
     * PDF/A-1 does not allow embedded files.
     */
    private static void checkEmbeddedFilesAreAllowed(PdfWriter writer) {
        if (writer != null && writer.isPdfA1()) {
            throw new PdfXConformanceException("Embedded files are not allowed in PDF/A-1.");
        }
    }

    /**
     * Creates a file specification with the file embedded. The file may come from the file system or from a byte
     * array.
     *
     * @param writer           the <CODE>PdfWriter</CODE>
     * @param filePath         the file path
     * @param fileDisplay      the file information that is presented to the user
     * @param fileStore        the byte array with the file. If it is not <CODE>null</CODE> it takes precedence over
     *                         <CODE>filePath</CODE>
     * @param mimeType         the optional mimeType
     * @param fileParameter    the optional extra file parameters such as the creation or modification date
     * @param compressionLevel the level of compression
     * @return the file specification
     * @throws IOException on error
     * @since 2.1.3
     */
    public static PdfFileSpecification fileEmbedded(PdfWriter writer, String filePath, String fileDisplay,
            byte[] fileStore, String mimeType, PdfDictionary fileParameter, int compressionLevel) throws IOException {
        checkEmbeddedFilesAreAllowed(writer);
        PdfFileSpecification fs = new PdfFileSpecification();
        fs.writer = writer;
        fs.put(PdfName.F, new PdfString(fileDisplay));
        fs.setUnicodeFileName(fileDisplay, !PdfEncodings.isPdfDocEncoding(fileDisplay));
        PdfEFStream stream;
        InputStream in = null;
        PdfIndirectReference ref;
        PdfIndirectReference refFileLength = null;
        try {
            if (fileStore == null) {
                refFileLength = writer.getPdfIndirectReference();
                File file = new File(filePath);
                if (file.canRead()) {
                    in = new FileInputStream(filePath);
                } else {
                    if (filePath.startsWith("file:/") || filePath.startsWith("http://") || filePath.startsWith(
                            "https://") || filePath.startsWith("jar:")) {
                        in = new URL(filePath).openStream();
                    } else {
                        in = BaseFont.getResourceStream(filePath);
                        if (in == null) {
                            throw new IOException(
                                    MessageLocalization.getComposedMessage("1.not.found.as.file.or.resource",
                                            filePath));
                        }
                    }
                }
                stream = new PdfEFStream(in, writer);
            } else {
                stream = new PdfEFStream(fileStore);
            }
            stream.put(PdfName.TYPE, PdfName.EMBEDDEDFILE);
            stream.flateCompress(compressionLevel);
            PdfDictionary param = new PdfDictionary();
            if (fileParameter != null) {
                param.merge(fileParameter);
            }

            if (fileStore != null) {
                param.put(PdfName.SIZE, new PdfNumber(stream.getRawLength()));
                stream.put(PdfName.PARAMS, param);
            } else {
                stream.put(PdfName.PARAMS, refFileLength);
            }

            if (mimeType != null) {
                stream.put(PdfName.SUBTYPE, new PdfName(mimeType));
            }

            ref = writer.addToBody(stream).getIndirectReference();
            if (fileStore == null) {
                stream.writeLength();
                param.put(PdfName.SIZE, new PdfNumber(stream.getRawLength()));
                writer.addToBody(param, refFileLength);
            }
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception e) {
                }
            }
        }
        PdfDictionary f = new PdfDictionary();
        f.put(PdfName.F, ref);
        f.put(PdfName.UF, ref);
        fs.put(PdfName.EF, f);
        return fs;
    }

    /**
     * Creates a file specification for an external file.
     *
     * @param writer   the <CODE>PdfWriter</CODE>
     * @param filePath the file path
     * @return the file specification
     */
    public static PdfFileSpecification fileExtern(PdfWriter writer, String filePath) {
        PdfFileSpecification fs = new PdfFileSpecification();
        fs.writer = writer;
        fs.put(PdfName.F, new PdfString(filePath));
        fs.setUnicodeFileName(filePath, !PdfEncodings.isPdfDocEncoding(filePath));
        return fs;
    }

    /**
     * Gets the indirect reference to this file specification. Multiple invocations will retrieve the same value.
     *
     * @return the indirect reference
     * @throws IOException on error
     */
    public PdfIndirectReference getReference() throws IOException {
        if (ref != null) {
            return ref;
        }
        ref = writer.addToBody(this).getIndirectReference();
        return ref;
    }

    /**
     * Sets how this file relates to the PDF component that it is associated with (PDF 2.0, ISO 32000-2, 14.13, and
     * PDF/A-3). The value is one of {@link PdfName#SOURCE}, {@link PdfName#DATA}, {@link PdfName#ALTERNATIVE},
     * {@link PdfName#SUPPLEMENT}, {@link PdfName#ENCRYPTEDPAYLOAD}, {@link PdfName#FORMDATA}, {@link PdfName#SCHEMA}
     * or {@link PdfName#UNSPECIFIED}. A second-class name is allowed as well.
     * <p>
     * Set the relationship before this file specification is associated with a component or is written, because it
     * is written only once.
     *
     * @param relationship the relationship, for example {@link PdfName#DATA} for the XML of an electronic invoice
     * @throws IllegalStateException if this file specification has already been written
     */
    public void setAFRelationship(PdfName relationship) {
        if (ref != null) {
            throw new IllegalStateException("The file specification has already been written.");
        }
        if (relationship == null) {
            remove(PdfName.AFRELATIONSHIP);
        } else {
            put(PdfName.AFRELATIONSHIP, relationship);
        }
    }

    /**
     * Gets how this file relates to the PDF component that it is associated with.
     *
     * @return the relationship, or {@code null} if it is not set
     * @see #setAFRelationship(PdfName)
     */
    public PdfName getAFRelationship() {
        return getAsName(PdfName.AFRELATIONSHIP);
    }

    /**
     * Associates this file with a PDF component, by adding it to the {@code /AF} array of the dictionary of the
     * component (PDF 2.0, ISO 32000-2, 14.13). The component can be an annotation, a structure element, a form
     * XObject, an image or another dictionary that is written after this call. Use
     * {@link PdfWriter#addAssociatedFile(String, PdfFileSpecification)} for the document and
     * {@link PdfWriter#addPageAssociatedFile(PdfFileSpecification)} for a page.
     *
     * @param component the dictionary of the component, for example a {@link PdfAnnotation} or a
     *                  {@link PdfStructureElement}
     * @throws IOException if the file specification cannot be written
     */
    public void associateWith(PdfDictionary component) throws IOException {
        addAssociatedFile(component, getReference());
    }

    /**
     * Adds a reference to a file specification to the {@code /AF} array of a dictionary, and creates the array if
     * the dictionary does not have one.
     *
     * @param dictionary the dictionary
     * @param reference  the reference to the file specification
     */
    static void addAssociatedFile(PdfDictionary dictionary, PdfIndirectReference reference) {
        PdfArray associatedFiles = dictionary.getAsArray(PdfName.AF);
        if (associatedFiles == null) {
            associatedFiles = new PdfArray();
            dictionary.put(PdfName.AF, associatedFiles);
        }
        associatedFiles.add(reference);
    }

    /**
     * Sets the file name (the key /F) string as an hex representation to support multi byte file names. The name must
     * have the slash and backslash escaped according to the file specification rules
     *
     * @param fileName the file name as a byte array
     */
    public void setMultiByteFileName(byte[] fileName) {
        put(PdfName.F, new PdfString(fileName).setHexWriting(true));
    }

    /**
     * Adds the unicode file name (the key /UF). This entry was introduced in PDF 1.7. The filename must have the slash
     * and backslash escaped according to the file specification rules.
     *
     * @param filename the filename
     * @param unicode  if true, the filename is UTF-16BE encoded; otherwise PDFDocEncoding is used;
     */
    public void setUnicodeFileName(String filename, boolean unicode) {
        put(PdfName.UF, new PdfString(filename, unicode ? PdfObject.TEXT_UNICODE : PdfObject.TEXT_PDFDOCENCODING));
    }

    /**
     * Sets a flag that indicates whether an external file referenced by the file specification is volatile. If the
     * value is true, applications should never cache a copy of the file.
     *
     * @param volatile_file if true, the external file should not be cached
     */
    public void setVolatile(boolean volatile_file) {
        put(PdfName.V, new PdfBoolean(volatile_file));
    }

    /**
     * Adds a description for the file that is specified here.
     *
     * @param description some text
     * @param unicode     if true, the text is added as a unicode string
     */
    public void addDescription(String description, boolean unicode) {
        put(PdfName.DESC, new PdfString(description, unicode ? PdfObject.TEXT_UNICODE : PdfObject.TEXT_PDFDOCENCODING));
    }

    /**
     * Adds the Collection item dictionary.
     *
     * @param ci the PdfCollectionItem to add
     */
    public void addCollectionItem(PdfCollectionItem ci) {
        put(PdfName.CI, ci);
    }
}
