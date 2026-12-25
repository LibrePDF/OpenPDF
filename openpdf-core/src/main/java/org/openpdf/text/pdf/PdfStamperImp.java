/*
 * Copyright 2003 by Paulo Soares.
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

import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.Image;
import org.openpdf.text.Rectangle;
import org.openpdf.text.error_messages.MessageLocalization;
import org.openpdf.text.exceptions.BadPasswordException;
import org.openpdf.text.pdf.AcroFields.Item;
import org.openpdf.text.pdf.collection.PdfCollection;
import org.openpdf.text.pdf.interfaces.PdfViewerPreferences;
import org.openpdf.text.pdf.internal.PdfViewerPreferencesImp;
import org.openpdf.text.xml.xmp.XmpReader;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.xml.sax.SAXException;


class PdfStamperImp extends PdfWriter {

    protected AcroFields acroFields;
    protected boolean flat = false;
    protected boolean flatFreeText = false;
    protected int[] namePtr = {0};
    protected Set<String> partialFlattening = new HashSet<>();
    protected boolean useVp = false;
    protected PdfViewerPreferencesImp viewerPreferences = new PdfViewerPreferencesImp();
    protected Map<PdfTemplate, Object> fieldTemplates = new HashMap<>();
    protected boolean fieldsAdded = false;
    protected int sigFlags = 0;
    protected boolean append;
    protected IntHashtable marked;
    protected int initialXrefSize;
    protected PdfAction openAction;
    HashMap<PdfReader, IntHashtable> readers2intrefs = new HashMap<>();
    HashMap<PdfReader, RandomAccessFileOrArray> readers2file = new HashMap<>();
    RandomAccessFileOrArray file;
    PdfReader reader;
    IntHashtable myXref = new IntHashtable();
    /**
     * Integer(page number) -> PageStamp
     */
    HashMap<PdfDictionary, PageStamp> pagesToContent = new HashMap<>();
    boolean closed = false;
    /**
     * Holds value of property rotateContents.
     */
    private boolean rotateContents = true;
    private boolean includeFileID = true;
    private PdfObject overrideFileId = null;
    private Calendar modificationDate = null;
    private static final Pattern PDFA_PART_4 = Pattern.compile("pdfaid:part\\s*(>|=\\s*[\"'])\\s*4\\b");
    private boolean updateMetadata = true;
    private boolean updateDocInfo = true;

    /**
     * Creates new PdfStamperImp.
     *
     * @param reader     the read PDF
     * @param os         the output destination
     * @param pdfVersion the new pdf version or '\0' to keep the same version as the original document
     * @param append     if <CODE>true</CODE> the document changes are appended as a new revision: the original bytes
     *                   of the document are copied unchanged and only the new and modified objects are written, which
     *                   is considerably faster than rewriting the whole document. If <CODE>false</CODE> the whole
     *                   document is rewritten as a new revision
     * @throws DocumentException on error
     * @throws IOException
     */
    PdfStamperImp(PdfReader reader, OutputStream os, String pdfVersion, boolean append)
            throws DocumentException, IOException {
        super(new PdfDocument(), os);
        if (!reader.isOpenedWithFullPermissions()) {
            throw new BadPasswordException(
                    MessageLocalization.getComposedMessage("pdfreader.not.opened.with.owner.password"));
        }
        if (reader.isTampered()) {
            throw new DocumentException(
                    MessageLocalization.getComposedMessage("the.original.document.was.reused.read.it.again.from.file"));
        }
        reader.setTampered(true);
        this.reader = reader;
        file = reader.getSafeFile();
        this.append = append;
        if (append) {
            if (reader.isRebuilt()) {
                throw new DocumentException(MessageLocalization.getComposedMessage(
                        "append.mode.requires.a.document.without.errors.even.if.recovery.was.possible"));
            }
            if (reader.isEncrypted()) {
                crypto = new PdfEncryption(reader.getDecrypt());
            }
            pdf_version.setAppendmode(true);
            file.reOpen();
            byte[] buf = new byte[8192];
            int n;
            while ((n = file.read(buf)) > 0) {
                this.os.write(buf, 0, n);
            }
            file.close();
            prevxref = reader.getLastXref();
            reader.setAppendable(true);
        } else {
            if (pdfVersion == null || pdfVersion.isEmpty()) {
                super.setPdfVersion(reader.getPdfVersion());
            } else {
                super.setPdfVersion(pdfVersion);
            }
        }
        super.open();
        pdf.addWriter(this);
        if (append) {
            body.setRefnum(reader.getXrefSize());
            marked = new IntHashtable();
            if (reader.isNewXrefType()) {
                fullCompression = true;
            }
            if (reader.isHybridXref()) {
                fullCompression = false;
            }
        }
        initialXrefSize = reader.getXrefSize();
    }

    static void findAllObjects(PdfReader reader, PdfObject obj, IntHashtable hits) {
        if (obj == null) {
            return;
        }
        switch (obj.type()) {
            case PdfObject.INDIRECT:
                PRIndirectReference iref = (PRIndirectReference) obj;
                if (reader != iref.getReader()) {
                    return;
                }
                if (hits.containsKey(iref.getNumber())) {
                    return;
                }
                hits.put(iref.getNumber(), 1);
                findAllObjects(reader, PdfReader.getPdfObject(obj), hits);
                return;
            case PdfObject.ARRAY:
                PdfArray a = (PdfArray) obj;
                for (int k = 0; k < a.size(); ++k) {
                    findAllObjects(reader, a.getPdfObject(k), hits);
                }
                return;
            case PdfObject.DICTIONARY:
            case PdfObject.STREAM:
                PdfDictionary dic = (PdfDictionary) obj;
                for (PdfName name : dic.getKeys()) {
                    findAllObjects(reader, dic.get(name), hits);
                }
        }
    }

    private static void moveRectangle(PdfDictionary dic2, PdfReader r, int pageImported, PdfName key, String name) {
        Rectangle m = r.getBoxSize(pageImported, name);
        if (m == null) {
            dic2.remove(key);
        } else {
            dic2.put(key, new PdfRectangle(m));
        }
    }

    void close(Map<String, String> moreInfo) throws IOException {
        if (closed) {
            return;
        }
        if (useVp) {
            reader.setViewerPreferences(viewerPreferences);
            markUsed(reader.getTrailer().get(PdfName.ROOT));
        }
        if (flat) {
            flatFields();
        }
        if (flatFreeText) {
            flatFreeTextFields();
        }
        addFieldResources();
        PdfDictionary catalog = reader.getCatalog();
        PdfDictionary pages = (PdfDictionary) PdfReader.getPdfObject(catalog.get(PdfName.PAGES));
        markUsed(pages);
        PdfObject acroFormObject = PdfReader.getPdfObject(catalog.get(PdfName.ACROFORM), reader.getCatalog());
        if (acroFormObject instanceof PdfDictionary) {
            PdfDictionary acroForm = (PdfDictionary) acroFormObject;
            if (acroFields != null && acroFields.getXfa().isChanged()) {
                markUsed(acroForm);
                if (!flat) {
                    acroFields.getXfa().setXfa(this);
                }
            }
            if (sigFlags != 0) {
                acroForm.put(PdfName.SIGFLAGS, new PdfNumber(sigFlags));
                markUsed(acroForm);
                markUsed(catalog);
            }
        }
        closed = true;
        addSharedObjectsToBody();
        setOutlines();
        setJavaScript();
        addFileAttachments();
        if (openAction != null) {
            catalog.put(PdfName.OPENACTION, openAction);
        }
        if (pdf.pageLabels != null) {
            catalog.put(PdfName.PAGELABELS, pdf.pageLabels.getDictionary(this));
        }
        // OCG
        if (!documentOCG.isEmpty()) {
            fillOCProperties(false);
            PdfDictionary ocdict = catalog.getAsDict(PdfName.OCPROPERTIES);
            if (ocdict == null) {
                reader.getCatalog().put(PdfName.OCPROPERTIES, OCProperties);
            } else {
                ocdict.put(PdfName.OCGS, OCProperties.get(PdfName.OCGS));
                PdfDictionary ddict = ocdict.getAsDict(PdfName.D);
                if (ddict == null) {
                    ddict = new PdfDictionary();
                    ocdict.put(PdfName.D, ddict);
                }
                ddict.put(PdfName.ORDER, OCProperties.getAsDict(PdfName.D).get(PdfName.ORDER));
                ddict.put(PdfName.RBGROUPS, OCProperties.getAsDict(PdfName.D).get(PdfName.RBGROUPS));
                ddict.put(PdfName.OFF, OCProperties.getAsDict(PdfName.D).get(PdfName.OFF));
                ddict.put(PdfName.AS, OCProperties.getAsDict(PdfName.D).get(PdfName.AS));
            }
        }
        // metadata
        int skipInfo = -1;
        PRIndirectReference iInfo = (PRIndirectReference) reader.getTrailer().get(PdfName.INFO);

        PdfDictionary oldInfo = (PdfDictionary) PdfReader.getPdfObject(iInfo);
        String producer = null;
        if (iInfo != null) {
            skipInfo = iInfo.getNumber();
        }
        if (oldInfo != null && oldInfo.get(PdfName.PRODUCER) != null) {
            producer = oldInfo.getAsString(PdfName.PRODUCER).toUnicodeString();
        }
        if (producer == null) {
            producer = Document.getVersion();
        } else if (!producer.contains(Document.getProduct())) {
            producer = producer + "; modified using " + Document.getVersion();
        }

        // if we explicitly set Producer key
        if (moreInfo != null && moreInfo.containsKey("Producer")) {
            producer = moreInfo.get("Producer");
        }

        // XMP
        byte[] altMetadata = null;
        PdfObject xmpo = PdfReader.getPdfObject(catalog.get(PdfName.METADATA));
        boolean pdfA4 = false;
        if (xmpo != null && xmpo.isStream()) {
            pdfA4 = isPdfA4(PdfReader.getStreamBytes((PRStream) xmpo));
            altMetadata = PdfReader.getStreamBytesRaw((PRStream) xmpo);
            PdfReader.killIndirect(catalog.get(PdfName.METADATA));
        }
        if (xmpMetadata != null) {
            altMetadata = xmpMetadata;
        }
        PdfDate date;
        if (modificationDate == null) {
            date = new PdfDate();
        } else {
            date = new PdfDate(modificationDate);
        }

        // if there is XMP data to add: add it
        if (altMetadata != null && (!append || updateMetadata)) {
            PdfStream xmp;
            try {
                XmpReader xmpr = new XmpReader(altMetadata);
                String producerXMP = producer;
                if (producerXMP == null) {
                    producerXMP = "";
                }
                if (!xmpr.replace("http://ns.adobe.com/pdf/1.3/", "Producer", producerXMP)) {
                    if (!"".equals(producerXMP)) {
                        xmpr.add("rdf:Description", "http://ns.adobe.com/pdf/1.3/", "pdf:Producer", producerXMP);
                    }
                }

                if (!xmpr.replace("http://ns.adobe.com/xap/1.0/", "ModifyDate", date.getW3CDate())) {
                    xmpr.add("rdf:Description", "http://ns.adobe.com/xap/1.0/", "xmp:ModifyDate", date.getW3CDate());
                }
                xmpr.replace("http://ns.adobe.com/xap/1.0/", "MetadataDate", date.getW3CDate());
                xmp = new PdfStream(xmpr.serializeDoc());
            } catch (SAXException | IOException _) {
                xmp = new PdfStream(altMetadata);
            }
            xmp.put(PdfName.TYPE, PdfName.METADATA);
            xmp.put(PdfName.SUBTYPE, PdfName.XML);
            if (crypto != null && !crypto.isMetadataEncrypted()) {
                PdfArray ar = new PdfArray();
                ar.add(PdfName.CRYPT);
                xmp.put(PdfName.FILTER, ar);
            }
            if (append && xmpo != null) {
                body.add(xmp, xmpo.getIndRef());
            } else {
                catalog.put(PdfName.METADATA, body.add(xmp).getIndirectReference());
                markUsed(catalog);
            }
        }
        try {
            file.reOpen();
            alterContents();
            int rootN = ((PRIndirectReference) reader.trailer.get(PdfName.ROOT)).getNumber();
            if (append) {
                int[] keys = marked.getKeys();
                for (int j : keys) {
                    PdfObject obj = reader.getPdfObjectRelease(j);
                    if (obj != null && skipInfo != j && j < initialXrefSize) {
                        addToBody(obj, j, j != rootN);
                    }
                }
                for (int k = initialXrefSize; k < reader.getXrefSize(); ++k) {
                    PdfObject obj = reader.getPdfObject(k);
                    if (obj != null) {
                        addToBody(obj, getNewObjectNumber(reader, k, 0));
                    }
                }
            } else {
                for (int k = 1; k < reader.getXrefSize(); ++k) {
                    PdfObject obj = reader.getPdfObjectRelease(k);
                    if (obj != null && skipInfo != k) {
                        addToBody(obj, getNewObjectNumber(reader, k, 0), k != rootN);
                    }
                }
            }
        } finally {
            try {
                file.close();
            } catch (Exception e) {
                // empty on purpose
            }
        }

        PdfIndirectReference encryption = null;
        PdfObject fileID = null;
        if (crypto != null) {
            if (append) {
                encryption = reader.getCryptoRef();
            } else {
                PdfIndirectObject encryptionObject = addToBody(crypto.getEncryptionDictionary(), false);
                encryption = encryptionObject.getIndirectReference();
            }
            if (includeFileID) {
                byte[] fileIDPartTwo = overrideFileId != null ?
                        PdfEncryption.getFileIdChangingPart(overrideFileId) : PdfEncryption.createDocumentId();
                fileID = PdfEncryption.createInfoId(crypto.documentID, fileIDPartTwo);
            }
        } else if (includeFileID) {
            byte[] documentId = reader.getDocumentId();
            if (overrideFileId != null) {
                if (documentId != null) {
                    fileID = PdfEncryption.createInfoId(documentId,
                            PdfEncryption.getFileIdChangingPart(overrideFileId));
                } else {
                    fileID = overrideFileId;
                }
            } else if (documentId != null) {
                fileID = PdfEncryption.createInfoId(documentId);
            } else {
                byte[] fileIDPart = PdfEncryption.createDocumentId();
                fileID = PdfEncryption.createInfoId(fileIDPart, fileIDPart);
            }
        }

        PRIndirectReference iRoot = (PRIndirectReference) reader.trailer.get(PdfName.ROOT);
        PdfIndirectReference root = new PdfIndirectReference(0, getNewObjectNumber(reader, iRoot.getNumber(), 0));

        PdfDictionary info = getInfoDictionary(oldInfo, date, producer, moreInfo);
        // PDF/A-4 has its metadata in the XMP metadata and does not allow a document information dictionary
        PdfIndirectReference infoRef = iInfo == null && pdfA4 ? null : addInfoDictionary(info, iInfo);
        // write the cross-reference table of the body
        body.writeCrossReferenceTable(os, root, infoRef, encryption, fileID, prevxref);
        os.write(getISOBytes("startxref\n"));
        os.write(getISOBytes(String.valueOf(body.offset())));
        os.write(getISOBytes("\n%%EOF\n"));
        os.flush();
        if (isCloseStream()) {
            os.close();
        }
        reader.close();
    }

    /**
     * Adds the document information dictionary to the body.
     *
     * @param info  the dictionary
     * @param iInfo the reference to the dictionary of the document that is read, or {@code null} if it has none
     * @return the reference to the dictionary, or {@code null} if it is not written
     */
    private PdfIndirectReference addInfoDictionary(PdfDictionary info, PRIndirectReference iInfo)
            throws IOException {
        if (!append) {
            return addToBody(info, false).getIndirectReference();
        }
        if (!updateDocInfo) {
            return null;
        }
        if (iInfo == null) {
            return addToBody(info, false).getIndirectReference();
        }
        return addToBody(info, iInfo.getNumber(), false).getIndirectReference();
    }

    private static boolean isPdfA4(byte[] xmp) {
        if (xmp == null) {
            return false;
        }
        return PDFA_PART_4.matcher(new String(xmp, StandardCharsets.UTF_8)).find();
    }

    PdfDictionary getInfoDictionary(PdfDictionary oldInfo, PdfDate modificationDate, String producer,
            Map<String, String> moreInfo) {
        PdfDictionary newInfo = new PdfDictionary();
        if (oldInfo != null) {
            for (PdfName key : oldInfo.getKeys()) {
                PdfObject value = PdfReader.getPdfObject(oldInfo.get(key));
                newInfo.put(key, value);
            }
        }

        newInfo.put(PdfName.MODDATE, modificationDate);
        if (producer != null) {
            newInfo.put(PdfName.PRODUCER, new PdfString(producer));
        }

        if (moreInfo != null) {
            for (Map.Entry<String, String> entry : moreInfo.entrySet()) {
                String key = entry.getKey();
                PdfName keyName = new PdfName(key);
                String value = entry.getValue();
                if (value == null) {
                    newInfo.remove(keyName);
                } else {
                    newInfo.put(keyName, new PdfString(value, PdfObject.TEXT_UNICODE));
                }
            }
        }
        return newInfo;
    }

    void applyRotation(PdfDictionary pageN, ByteBuffer out) {
        if (!rotateContents) {
            return;
        }
        Rectangle page = reader.getPageSizeWithRotation(pageN);
        if (page == null) {
            return;
        }
        int rotation = page.getRotation();
        switch (rotation) {
            case 90:
                out.append(PdfContents.ROTATE90);
                out.append(page.getTop());
                out.append(' ').append('0').append(PdfContents.ROTATEFINAL);
                break;
            case 180:
                out.append(PdfContents.ROTATE180);
                out.append(page.getRight());
                out.append(' ');
                out.append(page.getTop());
                out.append(PdfContents.ROTATEFINAL);
                break;
            case 270:
                out.append(PdfContents.ROTATE270);
                out.append('0').append(' ');
                out.append(page.getRight());
                out.append(PdfContents.ROTATEFINAL);
                break;
        }
    }

    void alterContents() throws IOException {
        for (PageStamp ps : pagesToContent.values()) {
            PdfDictionary pageN = ps.pageN;
            markUsed(pageN);
            PdfArray ar;
            PdfObject content = PdfReader.getPdfObject(pageN.get(PdfName.CONTENTS), pageN);
            if (content == null) {
                ar = new PdfArray();
                pageN.put(PdfName.CONTENTS, ar);
            } else if (content.isArray()) {
                ar = (PdfArray) content;
                markUsed(ar);
            } else if (content.isStream()) {
                ar = new PdfArray();
                ar.add(pageN.get(PdfName.CONTENTS));
                pageN.put(PdfName.CONTENTS, ar);
            } else {
                ar = new PdfArray();
                pageN.put(PdfName.CONTENTS, ar);
            }
            ByteBuffer out = new ByteBuffer();
            if (ps.under != null) {
                out.append(PdfContents.SAVESTATE);
                applyRotation(pageN, out);
                out.append(ps.under.getInternalBuffer());
                out.append(PdfContents.RESTORESTATE);
            }
            if (ps.over != null) {
                out.append(PdfContents.SAVESTATE);
            }
            PdfStream stream = new PdfStream(out.toByteArray());
            stream.flateCompress(compressionLevel);
            ar.addFirst(addToBody(stream).getIndirectReference());
            out.reset();
            if (ps.over != null) {
                out.append(' ');
                out.append(PdfContents.RESTORESTATE);
                ByteBuffer buf = ps.over.getInternalBuffer();
                out.append(buf.getBuffer(), 0, ps.replacePoint);
                out.append(PdfContents.SAVESTATE);
                applyRotation(pageN, out);
                out.append(buf.getBuffer(), ps.replacePoint, buf.size() - ps.replacePoint);
                out.append(PdfContents.RESTORESTATE);
                stream = new PdfStream(out.toByteArray());
                stream.flateCompress(compressionLevel);
                ar.add(addToBody(stream).getIndirectReference());
            }
            alterResources(ps);
        }
    }

    void alterResources(PageStamp ps) {
        ps.pageN.put(PdfName.RESOURCES, ps.pageResources.getResources());
    }

    protected int getNewObjectNumber(PdfReader reader, int number, int generation) {
        IntHashtable ref = readers2intrefs.get(reader);
        if (ref != null) {
            int n = ref.get(number);
            if (n == 0) {
                n = getIndirectReferenceNumber();
                ref.put(number, n);
            }
            return n;
        }
        if (currentPdfReaderInstance == null) {
            if (append && number < initialXrefSize) {
                return number;
            }
            int n = myXref.get(number);
            if (n == 0) {
                n = getIndirectReferenceNumber();
                myXref.put(number, n);
            }
            return n;
        } else {
            return currentPdfReaderInstance.getNewObjectNumber(number, generation);
        }
    }

    RandomAccessFileOrArray getReaderFile(PdfReader reader) {
        if (readers2intrefs.containsKey(reader)) {
            RandomAccessFileOrArray raf = readers2file.get(reader);
            if (raf != null) {
                return raf;
            }
            return reader.getSafeFile();
        }
        if (currentPdfReaderInstance == null) {
            return file;
        } else {
            return currentPdfReaderInstance.getReaderFile();
        }
    }

    /**
     * Removes the encryption from the document (and also inherently the permissions)
     *
     * @throws DocumentException
     */
    public void removeEncryption() throws DocumentException {
        super.setEncryption(null, null, 0, ENCRYPTION_NONE);
        this.reader.setPermissions(0);
    }

    /**
     * @param reader
     * @param openFile
     * @throws IOException
     */
    public void registerReader(PdfReader reader, boolean openFile) throws IOException {
        if (readers2intrefs.containsKey(reader)) {
            return;
        }
        readers2intrefs.put(reader, new IntHashtable());
        if (openFile) {
            RandomAccessFileOrArray raf = reader.getSafeFile();
            readers2file.put(reader, raf);
            raf.reOpen();
        }
    }

    /**
     * @param reader
     */
    public void unRegisterReader(PdfReader reader) {
        if (!readers2intrefs.containsKey(reader)) {
            return;
        }
        readers2intrefs.remove(reader);
        RandomAccessFileOrArray raf = readers2file.get(reader);
        if (raf == null) {
            return;
        }
        readers2file.remove(reader);
        try {
            raf.close();
        } catch (Exception ignored) {
        }
    }

    /**
     * @param fdf
     * @throws IOException
     */
    public void addComments(FdfReader fdf) throws IOException {
        if (readers2intrefs.containsKey(fdf)) {
            return;
        }
        PdfDictionary catalog = fdf.getCatalog();
        catalog = catalog.getAsDict(PdfName.FDF);
        if (catalog == null) {
            return;
        }
        PdfArray annots = catalog.getAsArray(PdfName.ANNOTS);
        if (annots == null || annots.size() == 0) {
            return;
        }
        registerReader(fdf, false);
        IntHashtable hits = new IntHashtable();
        Map<String, PdfObject> irt = new HashMap<>();
        List<PdfObject> an = new ArrayList<>();
        for (int k = 0; k < annots.size(); ++k) {
            PdfObject obj = annots.getPdfObject(k);
            PdfDictionary annot = (PdfDictionary) PdfReader.getPdfObject(obj);
            PdfNumber page = annot.getAsNumber(PdfName.PAGE);
            if (page == null || page.intValue() >= reader.getNumberOfPages()) {
                continue;
            }
            findAllObjects(fdf, obj, hits);
            an.add(obj);
            if (obj.type() == PdfObject.INDIRECT) {
                PdfObject nm = PdfReader.getPdfObject(annot.get(PdfName.NM));
                if (nm != null && nm.type() == PdfObject.STRING) {
                    irt.put(nm.toString(), obj);
                }
            }
        }
        int[] arhits = hits.getKeys();
        for (int n : arhits) {
            PdfObject obj = fdf.getPdfObject(n);
            if (obj.type() == PdfObject.DICTIONARY) {
                PdfObject str = PdfReader.getPdfObject(((PdfDictionary) obj).get(PdfName.IRT));
                if (str != null && str.type() == PdfObject.STRING) {
                    PdfObject i = irt.get(str.toString());
                    if (i != null) {
                        PdfDictionary dic2 = new PdfDictionary();
                        dic2.merge((PdfDictionary) obj);
                        dic2.put(PdfName.IRT, i);
                        obj = dic2;
                    }
                }
            }
            addToBody(obj, getNewObjectNumber(fdf, n, 0));
        }
        for (PdfObject obj : an) {
            PdfDictionary annot = (PdfDictionary) PdfReader.getPdfObject(obj);
            PdfNumber page = annot.getAsNumber(PdfName.PAGE);
            PdfDictionary dic = reader.getPageN(page.intValue() + 1);
            PdfArray annotsp = (PdfArray) PdfReader.getPdfObject(dic.get(PdfName.ANNOTS), dic);
            if (annotsp == null) {
                annotsp = new PdfArray();
                dic.put(PdfName.ANNOTS, annotsp);
                markUsed(dic);
            }
            markUsed(annotsp);
            annotsp.add(obj);
        }
    }

    PageStamp getPageStamp(int pageNum) {
        PdfDictionary pageN = reader.getPageN(pageNum);
        PageStamp ps = pagesToContent.get(pageN);
        if (ps == null) {
            ps = new PageStamp(this, pageN);
            pagesToContent.put(pageN, ps);
        }
        return ps;
    }

    PdfContentByte getUnderContent(int pageNum) {
        if (pageNum < 1 || pageNum > reader.getNumberOfPages()) {
            return null;
        }
        PageStamp ps = getPageStamp(pageNum);
        if (ps.under == null) {
            ps.under = new StampContent(this, ps);
        }
        return ps.under;
    }

    PdfContentByte getOverContent(int pageNum) {
        if (pageNum < 1 || pageNum > reader.getNumberOfPages()) {
            return null;
        }
        PageStamp ps = getPageStamp(pageNum);
        if (ps.over == null) {
            ps.over = new StampContent(this, ps);
        }
        return ps.over;
    }

    void correctAcroFieldPages(int page) {
        if (acroFields == null) {
            return;
        }
        if (page > reader.getNumberOfPages()) {
            return;
        }
        Map<String, Item> fields = acroFields.getAllFields();
        for (Item item : fields.values()) {
            for (int k = 0; k < item.size(); ++k) {
                int p = item.getPage(k);
                if (p >= page) {
                    item.forcePage(k, p + 1);
                }
            }
        }
    }

    void replacePage(PdfReader r, int pageImported, int pageReplaced) {
        PdfDictionary pageN = reader.getPageN(pageReplaced);
        if (pagesToContent.containsKey(pageN)) {
            throw new IllegalStateException(MessageLocalization.getComposedMessage(
                    "this.page.cannot.be.replaced.new.content.was.already.added"));
        }
        PdfImportedPage p = getImportedPage(r, pageImported);
        PdfDictionary dic2 = reader.getPageNRelease(pageReplaced);
        dic2.remove(PdfName.RESOURCES);
        dic2.remove(PdfName.CONTENTS);
        moveRectangle(dic2, r, pageImported, PdfName.MEDIABOX, "media");
        moveRectangle(dic2, r, pageImported, PdfName.CROPBOX, "crop");
        moveRectangle(dic2, r, pageImported, PdfName.TRIMBOX, "trim");
        moveRectangle(dic2, r, pageImported, PdfName.ARTBOX, "art");
        moveRectangle(dic2, r, pageImported, PdfName.BLEEDBOX, "bleed");
        dic2.put(PdfName.ROTATE, new PdfNumber(r.getPageRotation(pageImported)));
        PdfContentByte cb = getOverContent(pageReplaced);
        cb.addTemplate(p, 0, 0);
        PageStamp ps = pagesToContent.get(pageN);
        ps.replacePoint = ps.over.getInternalBuffer().size();
    }

    void insertPage(int pageNumber, Rectangle mediabox) {
        Rectangle media = new Rectangle(mediabox);
        int rotation = media.getRotation() % 360;
        PdfDictionary page = new PdfDictionary(PdfName.PAGE);
        PdfDictionary resources = new PdfDictionary();
        PdfArray procset = new PdfArray();
        procset.add(PdfName.PDF);
        procset.add(PdfName.TEXT);
        procset.add(PdfName.IMAGEB);
        procset.add(PdfName.IMAGEC);
        procset.add(PdfName.IMAGEI);
        resources.put(PdfName.PROCSET, procset);
        page.put(PdfName.RESOURCES, resources);
        page.put(PdfName.ROTATE, new PdfNumber(rotation));
        page.put(PdfName.MEDIABOX, new PdfRectangle(media, rotation));
        PRIndirectReference pref = reader.addPdfObject(page);
        PdfDictionary parent;
        PRIndirectReference parentRef;
        if (pageNumber > reader.getNumberOfPages()) {
            PdfDictionary lastPage = reader.getPageNRelease(reader.getNumberOfPages());
            parentRef = (PRIndirectReference) lastPage.get(PdfName.PARENT);
            parentRef = new PRIndirectReference(reader, parentRef.getNumber());
            parent = (PdfDictionary) PdfReader.getPdfObject(parentRef);
            PdfArray kids = (PdfArray) PdfReader.getPdfObject(parent.get(PdfName.KIDS), parent);
            kids.add(pref);
            markUsed(kids);
            reader.pageRefs.insertPage(pageNumber, pref);
        } else {
            if (pageNumber < 1) {
                pageNumber = 1;
            }
            PdfDictionary firstPage = reader.getPageN(pageNumber);
            PRIndirectReference firstPageRef = reader.getPageOrigRef(pageNumber);
            reader.releasePage(pageNumber);
            parentRef = (PRIndirectReference) firstPage.get(PdfName.PARENT);
            parentRef = new PRIndirectReference(reader, parentRef.getNumber());
            parent = (PdfDictionary) PdfReader.getPdfObject(parentRef);
            PdfArray kids = (PdfArray) PdfReader.getPdfObject(parent.get(PdfName.KIDS), parent);
            int len = kids.size();
            int num = firstPageRef.getNumber();
            for (int k = 0; k < len; ++k) {
                PRIndirectReference cur = (PRIndirectReference) kids.getPdfObject(k);
                if (num == cur.getNumber()) {
                    kids.add(k, pref);
                    break;
                }
            }
            if (len == kids.size()) {
                throw new RuntimeException(MessageLocalization.getComposedMessage("internal.inconsistence"));
            }
            markUsed(kids);
            reader.pageRefs.insertPage(pageNumber, pref);
            correctAcroFieldPages(pageNumber);
        }
        page.put(PdfName.PARENT, parentRef);
        PdfTraversalGuard ancestors = new PdfTraversalGuard();
        while (parent != null && ancestors.visit(parent)) {
            markUsed(parent);
            PdfNumber count = (PdfNumber) PdfReader.getPdfObjectRelease(parent.get(PdfName.COUNT));
            parent.put(PdfName.COUNT, new PdfNumber(count.intValue() + 1));
            parent = parent.getAsDict(PdfName.PARENT);
        }
    }

    /**
     * Getter for property rotateContents.
     *
     * @return Value of property rotateContents.
     */
    boolean isRotateContents() {
        return this.rotateContents;
    }

    /**
     * Setter for property rotateContents.
     *
     * @param rotateContents New value of property rotateContents.
     */
    void setRotateContents(boolean rotateContents) {
        this.rotateContents = rotateContents;
    }

    boolean isContentWritten() {
        return body.size() > 1;
    }

    AcroFields getAcroFields() {
        if (acroFields == null) {
            acroFields = new AcroFields(reader, this);
        }
        return acroFields;
    }

    void setFormFlattening(boolean flat) {
        this.flat = flat;
    }

    void setFreeTextFlattening(boolean flat) {
        this.flatFreeText = flat;
    }

    boolean partialFormFlattening(String name) {
        getAcroFields();
        if (acroFields.getXfa().isXfaPresent()) {
            throw new UnsupportedOperationException(
                    MessageLocalization.getComposedMessage("partial.form.flattening.is.not.supported.with.xfa.forms"));
        }
        if (!acroFields.getAllFields().containsKey(name)) {
            return false;
        }
        partialFlattening.add(name);
        return true;
    }

    void flatFields() {
        if (append) {
            throw new IllegalArgumentException(
                    MessageLocalization.getComposedMessage("field.flattening.is.not.supported.in.append.mode"));
        }
        getAcroFields();
        Map<String, Item> fields = acroFields.getAllFields();
        Set<Integer> flattenedWidgetRefs = new HashSet<>();
        Set<Integer> flattenedStructParentKeys = new HashSet<>();
        if (fieldsAdded && partialFlattening.isEmpty()) {
            partialFlattening.addAll(fields.keySet());
        }
        PdfDictionary acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
        PdfArray acroFds = null;
        PdfBoolean needAppearance = null;
        if (acroForm != null) {
            acroFds = (PdfArray) PdfReader.getPdfObject(acroForm.get(PdfName.FIELDS), acroForm);
            needAppearance = (PdfBoolean) acroForm.get(PdfName.NEEDAPPEARANCES);
        }
        for (Map.Entry<String, Item> entry : fields.entrySet()) {
            String name = entry.getKey();
            if (!partialFlattening.isEmpty() && !partialFlattening.contains(name)) {
                continue;
            }
            Item item = entry.getValue();
            for (int k = 0; k < item.size(); ++k) {
                PdfDictionary merged = item.getMerged(k);
                PdfNumber ff = merged.getAsNumber(PdfName.F);
                int flags = 0;
                if (ff != null) {
                    flags = ff.intValue();
                }
                int page = item.getPage(k);
                if (page == -1) {
                    continue;
                }
                PdfIndirectReference widgetRef = item.getWidgetRef(k);
                if (widgetRef instanceof PRIndirectReference prRef) {
                    flattenedWidgetRefs.add(prRef.getNumber());
                }

                PdfNumber structParent = item.getWidget(k).getAsNumber(PdfName.STRUCTPARENT);
                if (structParent != null) {
                    flattenedStructParentKeys.add(structParent.intValue());
                }
                PdfDictionary appDic = merged.getAsDict(PdfName.AP);
                PdfStream appStream = null;

                if (appDic != null) {
                    appStream = appDic.getAsStream(PdfName.N);
                }

                //Lonzak (fix) if NeedAppearances flag is true then regenerate appearance before flattening
                if (needAppearance != null && needAppearance.booleanValue()) {

                    boolean regenerate = false;
                    int type = this.acroFields.getFieldType(name);

                    if (type != AcroFields.FIELD_TYPE_SIGNATURE) {
                        if (appDic != null && appDic.getDirectObject(PdfName.N) instanceof PdfIndirectReference) {
                            //since newly added
                            regenerate = false;
                        } else {
                            regenerate = true;
                        }
                    }

                    if (regenerate) {
                        try {
                            this.acroFields.regenerateField(name);
                            appDic = this.acroFields.getFieldItem(name).getMerged(k).getAsDict(PdfName.AP);
                        } catch (Exception e) {
                            //ignore any exception
                        }
                    }
                }

                boolean transformNeeded = false;
                // matrix that fits the appearance box into the annotation rectangle
                float[] fitMatrix = null;
                if (this.acroFields.isGenerateAppearances() && appStream != null) {

                    PdfArray bboxRaw = appStream.getAsArray(PdfName.BBOX);
                    PdfArray rectRaw = merged.getAsArray(PdfName.RECT);

                    if (bboxRaw != null && rectRaw != null) {
                        transformNeeded = true;
                        fitMatrix = getAppearanceFitMatrix(bboxRaw, rectRaw, appStream.getAsArray(PdfName.MATRIX));
                    }
                }

                if (appDic != null && (flags & PdfFormField.FLAGS_PRINT) != 0
                        && (flags & PdfFormField.FLAGS_HIDDEN) == 0) {
                    PdfObject normalAppearanceObj = appDic.get(PdfName.N);
                    PdfAppearance app = null;
                    PdfObject objReal = PdfReader.getPdfObject(normalAppearanceObj);
                    if (normalAppearanceObj != null) {
                        if (normalAppearanceObj instanceof PdfIndirectReference && !normalAppearanceObj.isIndirect()) {
                            app = new PdfAppearance((PdfIndirectReference) normalAppearanceObj);
                        } else if (objReal instanceof PdfStream) {
                            ((PdfDictionary) objReal).put(PdfName.SUBTYPE, PdfName.FORM);
                            app = new PdfAppearance((PdfIndirectReference) normalAppearanceObj);
                        } else {
                            if (objReal != null && objReal.isDictionary()) {
                                PdfName as = merged.getAsName(PdfName.AS);
                                if (as != null) {
                                    PdfIndirectReference iref = (PdfIndirectReference) ((PdfDictionary) objReal).get(
                                            as);
                                    if (iref != null) {
                                        app = new PdfAppearance(iref);
                                        if (iref.isIndirect()) {
                                            objReal = PdfReader.getPdfObject(iref);
                                            ((PdfDictionary) objReal).put(PdfName.SUBTYPE, PdfName.FORM);
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (app != null && objReal != null) {
                        Rectangle box = PdfReader.getNormalizedRectangle(merged.getAsArray(PdfName.RECT));
                        PdfContentByte cb = getOverContent(page);
                        cb.setLiteral("Q ");

                        if (transformNeeded) {
                            // The /Matrix of the appearance stays in the appearance and is applied after the fit
                            // matrix, so a rotation of the appearance is neither lost nor applied twice.
                            cb.addTemplate(app, fitMatrix[0], fitMatrix[1], fitMatrix[2], fitMatrix[3],
                                    fitMatrix[4], fitMatrix[5]);
                        } else {
                            //when objReal is an PdfIndirectReference then it was just created (thus it doesn't need to be corrected
                            if (!(objReal instanceof PdfIndirectReference)) {

                                // Lonzak: npe bugfix
                                PdfArray bBoxCoordinates = ((PdfDictionary) objReal).getAsArray(PdfName.BBOX);
                                if (bBoxCoordinates != null && bBoxCoordinates.size() >= 4) {
                                    // DEVSIX-1741 - Bugfix backported as Jonthan of iText suggested
                                    Rectangle bBox = PdfReader.getNormalizedRectangle(bBoxCoordinates);
                                    cb.addTemplate(app, (box.getWidth() / bBox.getWidth()), 0, 0,
                                            (box.getHeight() / bBox.getHeight()), box.getLeft(), box.getBottom());
                                } else {
                                    throw new DocumentException("The required BBox attribute of the field " + name
                                            + " is missing. The PDF is not PDF spec compliant!");
                                }
                            } else {
                                cb.addTemplate(app, box.getLeft(), box.getBottom());
                            }
                        }

                        cb.setLiteral("q ");
                    }
                }
                if (partialFlattening.isEmpty()) {
                    continue;
                }
                PdfDictionary pageDic = reader.getPageN(page);
                PdfArray annots = pageDic.getAsArray(PdfName.ANNOTS);
                if (annots == null) {
                    continue;
                }
                for (int idx = 0; idx < annots.size(); ++idx) {
                    PdfObject ran = annots.getPdfObject(idx);
                    if (!ran.isIndirect()) {
                        continue;
                    }
                    PdfObject ran2 = item.getWidgetRef(k);
                    if (!ran2.isIndirect()) {
                        continue;
                    }
                    if (((PRIndirectReference) ran).getNumber() == ((PRIndirectReference) ran2).getNumber()) {
                        annots.remove(idx--);
                        PRIndirectReference wdref = (PRIndirectReference) ran2;
                        while (true) {
                            PdfDictionary wd = (PdfDictionary) PdfReader.getPdfObject(wdref);
                            PRIndirectReference parentRef = (PRIndirectReference) wd.get(PdfName.PARENT);
                            PdfReader.killIndirect(wdref);
                            if (parentRef == null) { // reached AcroForm
                                for (int fr = 0; fr < acroFds.size(); ++fr) {
                                    PdfObject h = acroFds.getPdfObject(fr);
                                    if (h.isIndirect() && ((PRIndirectReference) h).getNumber() == wdref.getNumber()) {
                                        acroFds.remove(fr);
                                        --fr;
                                    }
                                }
                                break;
                            }
                            PdfDictionary parent = (PdfDictionary) PdfReader.getPdfObject(parentRef);
                            PdfArray kids = parent.getAsArray(PdfName.KIDS);
                            for (int fr = 0; fr < kids.size(); ++fr) {
                                PdfObject h = kids.getPdfObject(fr);
                                if (h.isIndirect() && ((PRIndirectReference) h).getNumber() == wdref.getNumber()) {
                                    kids.remove(fr);
                                    --fr;
                                }
                            }
                            if (!kids.isEmpty()) {
                                break;
                            }
                            wdref = parentRef;
                        }
                    }
                }
                if (annots.isEmpty()) {
                    PdfReader.killIndirect(pageDic.get(PdfName.ANNOTS));
                    pageDic.remove(PdfName.ANNOTS);
                }
            }
        }
        removeFlattenedWidgetsFromStructureTree(
                flattenedWidgetRefs,
                flattenedStructParentKeys
        );
        if (!fieldsAdded && partialFlattening.isEmpty()) {
            for (int page = 1; page <= reader.getNumberOfPages(); ++page) {
                PdfDictionary pageDic = reader.getPageN(page);
                PdfArray annots = pageDic.getAsArray(PdfName.ANNOTS);
                if (annots == null) {
                    continue;
                }
                for (int idx = 0; idx < annots.size(); ++idx) {
                    PdfObject annoto = annots.getDirectObject(idx);
                    if ((annoto instanceof PdfIndirectReference) && !annoto.isIndirect()) {
                        continue;
                    }
                    if (!annoto.isDictionary() || PdfName.WIDGET.equals(
                            ((PdfDictionary) annoto).get(PdfName.SUBTYPE))) {
                        annots.remove(idx);
                        --idx;
                    }
                }
                if (annots.isEmpty()) {
                    PdfReader.killIndirect(pageDic.get(PdfName.ANNOTS));
                    pageDic.remove(PdfName.ANNOTS);
                }
            }
            eliminateAcroformObjects();
        }
    }

    /**
     * Returns the matrix A of the algorithm "Appearance streams" of ISO 32000-2, 2020, section 12.5.5. The bounding
     * box of an appearance is transformed with the matrix of the appearance, and the smallest upright rectangle
     * around the result, the appearance box, is scaled and translated to the edges of the rectangle of the
     * annotation. The matrix of the appearance itself is not part of the result.
     *
     * @param bbox   the /BBox of the appearance
     * @param rect   the /Rect of the annotation
     * @param matrix the /Matrix of the appearance, or null when it has none
     * @return the matrix that maps the appearance box onto the rectangle of the annotation
     */
    private static float[] getAppearanceFitMatrix(PdfArray bbox, PdfArray rect, PdfArray matrix) {
        float[] identity = {1, 0, 0, 1, 0, 0};
        float[] appearanceMatrix = new float[6];
        for (int i = 0; i < 6; i++) {
            float value = identity[i];
            if (matrix != null) {
                PdfObject entry = PdfReader.getPdfObjectRelease(matrix.getPdfObject(i));
                if (entry instanceof PdfNumber number) {
                    value = number.floatValue();
                }
            }
            appearanceMatrix[i] = Float.isFinite(value) ? value : identity[i];
        }
        float a = appearanceMatrix[0];
        float b = appearanceMatrix[1];
        float c = appearanceMatrix[2];
        float d = appearanceMatrix[3];
        float e = appearanceMatrix[4];
        float f = appearanceMatrix[5];

        Rectangle appearanceBBox = PdfReader.getNormalizedRectangle(bbox);
        Rectangle box = PdfReader.getNormalizedRectangle(rect);
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int corner = 0; corner < 4; corner++) {
            float x = (corner == 1 || corner == 2) ? appearanceBBox.getRight() : appearanceBBox.getLeft();
            float y = corner >= 2 ? appearanceBBox.getTop() : appearanceBBox.getBottom();
            float transformedX = a * x + c * y + e;
            float transformedY = b * x + d * y + f;
            minX = Math.min(minX, transformedX);
            minY = Math.min(minY, transformedY);
            maxX = Math.max(maxX, transformedX);
            maxY = Math.max(maxY, transformedY);
        }
        float width = maxX - minX;
        float height = maxY - minY;
        float scaleX = width != 0 ? box.getWidth() / width : 1;
        float scaleY = height != 0 ? box.getHeight() / height : 1;
        return new float[]{scaleX, 0, 0, scaleY, box.getLeft() - minX * scaleX, box.getBottom() - minY * scaleY};
    }

    private void removeFlattenedWidgetsFromStructureTree(
            Set<Integer> widgetRefs,
            Set<Integer> structParentKeys) {

        if (widgetRefs.isEmpty()) {
            return;
        }

        PdfDictionary catalog = reader.getCatalog();
        PdfDictionary structureTreeRoot = catalog.getAsDict(PdfName.STRUCTTREEROOT);

        if (structureTreeRoot == null) {
            return;
        }

        removeWidgetObjectReferences(structureTreeRoot, widgetRefs);

        PdfDictionary parentTree = structureTreeRoot.getAsDict(PdfName.PARENTTREE);
        if (parentTree == null || structParentKeys.isEmpty()) {
            return;
        }

        try {
            Map<Integer, PdfObject> parentTreeEntries = PdfNumberTree.readTree(parentTree);

            for (Integer key : structParentKeys) {
                parentTreeEntries.remove(key);
            }

            PdfDictionary updatedParentTree = PdfNumberTree.writeTree(parentTreeEntries, this);

            if (updatedParentTree != null) {
                PdfIndirectReference parentTreeRef = addToBody(updatedParentTree).getIndirectReference();
                structureTreeRoot.put(PdfName.PARENTTREE, parentTreeRef);
            } else {
                structureTreeRoot.remove(PdfName.PARENTTREE);
            }
        } catch (IOException e) {
            throw new ExceptionConverter(e);
        }
    }

    private void removeWidgetObjectReferences(PdfObject object, Set<Integer> widgetRefs) {
        PdfObject directObject = PdfReader.getPdfObject(object);

        if (directObject instanceof PdfArray array) {
            removeFromArray(array, widgetRefs);
        } else if (directObject instanceof PdfDictionary dictionary) {
            removeFromDictionary(dictionary, widgetRefs);
        }
    }

    private void removeFromArray(PdfArray array, Set<Integer> widgetRefs) {
        for (int i = array.size() - 1; i >= 0; i--) {
            PdfObject child = array.getPdfObject(i);
            PdfObject directChild = PdfReader.getPdfObject(child);

            if (isFlattenedWidgetObjectReference(directChild, widgetRefs)) {
                array.remove(i);
            } else {
                removeWidgetObjectReferences(child, widgetRefs);
            }
        }
    }

    private void removeFromDictionary(PdfDictionary dictionary, Set<Integer> widgetRefs) {
        if (PdfName.OBJR.equals(dictionary.getAsName(PdfName.TYPE))) {
            return;
        }

        PdfObject kids = dictionary.get(PdfName.K);
        if (kids == null) {
            return;
        }

        PdfObject directKids = PdfReader.getPdfObject(kids);

        if (isFlattenedWidgetObjectReference(directKids, widgetRefs)) {
            dictionary.remove(PdfName.K);
            return;
        }

        removeWidgetObjectReferences(directKids, widgetRefs);

        if (directKids instanceof PdfArray kidsArray && kidsArray.isEmpty()) {
            dictionary.remove(PdfName.K);
        }
    }

    private boolean isFlattenedWidgetObjectReference(PdfObject object, Set<Integer> widgetRefs) {
        if (!(object instanceof PdfDictionary dictionary)
                || !PdfName.OBJR.equals(dictionary.getAsName(PdfName.TYPE))) {
            return false;
        }

        PdfObject referencedObject = dictionary.get(PdfName.OBJ);
        return referencedObject instanceof PRIndirectReference ref
                && widgetRefs.contains(ref.getNumber());
    }

    void eliminateAcroformObjects() {
        PdfObject acro = reader.getCatalog().get(PdfName.ACROFORM);
        if (acro == null) {
            return;
        }
        PdfDictionary acrodic = (PdfDictionary) PdfReader.getPdfObject(acro);
        if (acrodic == null) {
            return;
        }
        reader.killXref(acrodic.get(PdfName.XFA));
        acrodic.remove(PdfName.XFA);
        PdfObject iFields = acrodic.get(PdfName.FIELDS);
        if (iFields != null) {
            PdfDictionary kids = new PdfDictionary();
            kids.put(PdfName.KIDS, iFields);
            sweepKids(kids);
            PdfReader.killIndirect(iFields);
            acrodic.put(PdfName.FIELDS, new PdfArray());
        }
        acrodic.remove(PdfName.SIGFLAGS);
//        PdfReader.killIndirect(acro);
//        reader.getCatalog().remove(PdfName.ACROFORM);
    }

    void sweepKids(PdfObject obj) {
        PdfObject oo = PdfReader.killIndirect(obj);
        if (oo == null || !oo.isDictionary()) {
            return;
        }
        PdfDictionary dic = (PdfDictionary) oo;
        PdfArray kids = (PdfArray) PdfReader.killIndirect(dic.get(PdfName.KIDS));
        if (kids == null) {
            return;
        }
        for (int k = 0; k < kids.size(); ++k) {
            sweepKids(kids.getPdfObject(k));
        }
    }

    private void flatFreeTextFields() {
        if (append) {
            throw new IllegalArgumentException(
                    MessageLocalization.getComposedMessage("freetext.flattening.is.not.supported.in.append.mode"));
        }

        for (int page = 1; page <= reader.getNumberOfPages(); ++page) {
            PdfDictionary pageDic = reader.getPageN(page);
            PdfArray annots = pageDic.getAsArray(PdfName.ANNOTS);
            if (annots == null) {
                continue;
            }
            for (int idx = 0; idx < annots.size(); ++idx) {
                PdfObject annoto = annots.getDirectObject(idx);
                if ((annoto instanceof PdfIndirectReference) && !annoto.isIndirect()) {
                    continue;
                }

                //Lonzak Fix: java.lang.ClassCastException: org.openpdf.text.pdf.PdfNull cannot be cast to org.openpdf.text.pdf.PdfDictionary
                if (!(annoto instanceof PdfDictionary annDic)) {
                    continue;
                }

                if (!annDic.get(PdfName.SUBTYPE).equals(PdfName.FREETEXT)) {
                    continue;
                }
                PdfNumber ff = annDic.getAsNumber(PdfName.F);
                int flags = (ff != null) ? ff.intValue() : 0;

                if ((flags & PdfFormField.FLAGS_PRINT) != 0 && (flags & PdfFormField.FLAGS_HIDDEN) == 0) {
                    PdfObject obj1 = annDic.get(PdfName.AP);
                    if (obj1 == null) {
                        continue;
                    }
                    PdfDictionary appDic = (obj1 instanceof PdfIndirectReference) ?
                            (PdfDictionary) PdfReader.getPdfObject(obj1) : (PdfDictionary) obj1;
                    PdfObject obj = appDic.get(PdfName.N);
                    PdfAppearance app = null;
                    PdfObject objReal = PdfReader.getPdfObject(obj);

                    if (obj instanceof PdfIndirectReference && !obj.isIndirect()) {
                        app = new PdfAppearance((PdfIndirectReference) obj);
                    } else if (objReal instanceof PdfStream) {
                        ((PdfDictionary) objReal).put(PdfName.SUBTYPE, PdfName.FORM);
                        app = new PdfAppearance((PdfIndirectReference) obj);
                    } else {
                        //Lonzak: NPE Fix since objReal or obj can be null
                        if (objReal != null && objReal.isDictionary()) {
                            PdfName as_p = appDic.getAsName(PdfName.AS);
                            if (as_p != null) {
                                PdfIndirectReference iref = (PdfIndirectReference) ((PdfDictionary) objReal).get(as_p);
                                if (iref != null) {
                                    app = new PdfAppearance(iref);
                                    if (iref.isIndirect()) {
                                        objReal = PdfReader.getPdfObject(iref);
                                        ((PdfDictionary) objReal).put(PdfName.SUBTYPE, PdfName.FORM);
                                    }
                                }
                            }
                        }
                    }
                    if (app != null) {
                        Rectangle box = PdfReader.getNormalizedRectangle(annDic.getAsArray(PdfName.RECT));
                        PdfContentByte cb = getOverContent(page);
                        cb.setLiteral("Q ");
                        cb.addTemplate(app, box.getLeft(), box.getBottom());
                        cb.setLiteral("q ");
                    }
                }
            }
            for (int idx = 0; idx < annots.size(); ++idx) {
                PdfDictionary annot = annots.getAsDict(idx);
                if (annot != null) {
                    if (PdfName.FREETEXT.equals(annot.get(PdfName.SUBTYPE))) {
                        annots.remove(idx);
                        --idx;
                    }
                }
            }
            if (annots.isEmpty()) {
                PdfReader.killIndirect(pageDic.get(PdfName.ANNOTS));
                pageDic.remove(PdfName.ANNOTS);
            }
        }
    }

    /**
     * @see org.openpdf.text.pdf.PdfWriter#getPageReference(int)
     */
    public PdfIndirectReference getPageReference(int page) {
        PdfIndirectReference ref = reader.getPageOrigRef(page);
        if (ref == null) {
            throw new IllegalArgumentException(MessageLocalization.getComposedMessage("invalid.page.number.1", page));
        }
        return ref;
    }

    void addDocumentField(PdfIndirectReference ref) {
        PdfDictionary catalog = reader.getCatalog();
        PdfDictionary acroForm = (PdfDictionary) PdfReader.getPdfObjectNullConverting(catalog.get(PdfName.ACROFORM),
                catalog);
        if (acroForm == null) {
            acroForm = new PdfDictionary();
            catalog.put(PdfName.ACROFORM, acroForm);
            markUsed(catalog);
        }
        PdfArray fields = (PdfArray) PdfReader.getPdfObjectNullConverting(acroForm.get(PdfName.FIELDS), acroForm);
        if (fields == null) {
            fields = new PdfArray();
            acroForm.put(PdfName.FIELDS, fields);
            markUsed(acroForm);
        }
        if (!acroForm.contains(PdfName.DA)) {
            acroForm.put(PdfName.DA, new PdfString("/Helv 0 Tf 0 g "));
            markUsed(acroForm);
        }
        fields.add(ref);
        markUsed(fields);
    }

    void addFieldResources() throws IOException {
        if (fieldTemplates.isEmpty()) {
            return;
        }
        PdfDictionary catalog = reader.getCatalog();
        PdfDictionary acroForm = (PdfDictionary) PdfReader.getPdfObject(catalog.get(PdfName.ACROFORM), catalog);
        if (acroForm == null) {
            acroForm = new PdfDictionary();
            catalog.put(PdfName.ACROFORM, acroForm);
            markUsed(catalog);
        }
        PdfDictionary dr = (PdfDictionary) PdfReader.getPdfObject(acroForm.get(PdfName.DR), acroForm);
        if (dr == null) {
            dr = new PdfDictionary();
            acroForm.put(PdfName.DR, dr);
            markUsed(acroForm);
        }
        markUsed(dr);
        for (PdfTemplate template : fieldTemplates.keySet()) {
            PdfFormField.mergeResources(dr, (PdfDictionary) template.getResources(), this);
        }
        // if (dr.get(PdfName.ENCODING) == null) dr.put(PdfName.ENCODING, PdfName.WIN_ANSI_ENCODING);
        PdfDictionary fonts = dr.getAsDict(PdfName.FONT);
        if (fonts == null) {
            fonts = new PdfDictionary();
            dr.put(PdfName.FONT, fonts);
        }
        if (!fonts.contains(PdfName.HELV)) {
            PdfDictionary dic = new PdfDictionary(PdfName.FONT);
            dic.put(PdfName.BASEFONT, PdfName.HELVETICA);
            dic.put(PdfName.ENCODING, PdfName.WIN_ANSI_ENCODING);
            dic.put(PdfName.NAME, PdfName.HELV);
            dic.put(PdfName.SUBTYPE, PdfName.TYPE1);
            fonts.put(PdfName.HELV, addToBody(dic).getIndirectReference());
        }
        if (!fonts.contains(PdfName.ZADB)) {
            PdfDictionary dic = new PdfDictionary(PdfName.FONT);
            dic.put(PdfName.BASEFONT, PdfName.ZAPFDINGBATS);
            dic.put(PdfName.NAME, PdfName.ZADB);
            dic.put(PdfName.SUBTYPE, PdfName.TYPE1);
            fonts.put(PdfName.ZADB, addToBody(dic).getIndirectReference());
        }
        if (acroForm.get(PdfName.DA) == null) {
            acroForm.put(PdfName.DA, new PdfString("/Helv 0 Tf 0 g "));
            markUsed(acroForm);
        }
    }

    void expandFields(PdfFormField field, List<PdfAnnotation> annotations) {
        annotations.add(field);
        List<PdfFormField> kids = field.getKidFields();
        if (kids != null) {
            for (PdfFormField kid : kids) {
                expandFields(kid, annotations);
            }
        }
    }

    void addAnnotation(PdfAnnotation annotation, PdfDictionary pageN) {
        try {
            List<PdfAnnotation> annotations = new ArrayList<>();
            if (annotation.isForm()) {
                fieldsAdded = true;
                getAcroFields();
                PdfFormField field = (PdfFormField) annotation;
                if (field.getParent() != null) {
                    return;
                }
                expandFields(field, annotations);
            } else {
                annotations.add(annotation);
            }
            for (PdfAnnotation pdfAnnotation : annotations) {
                annotation = pdfAnnotation;
                if (annotation.getPlaceInPage() > 0) {
                    pageN = reader.getPageN(annotation.getPlaceInPage());
                }
                if (annotation.isForm()) {
                    if (!annotation.isUsed()) {
                        Map<PdfTemplate, Object> templates = annotation.getTemplates();
                        if (templates != null) {
                            fieldTemplates.putAll(templates);
                        }
                    }
                    PdfFormField field = (PdfFormField) annotation;
                    if (field.getParent() == null) {
                        addDocumentField(field.getIndirectReference());
                    }
                }
                if (annotation.isAnnotation()) {
                    PdfObject pdfobj = PdfReader.getPdfObject(pageN.get(PdfName.ANNOTS), pageN);
                    PdfArray annots;
                    if (pdfobj == null || !pdfobj.isArray()) {
                        annots = new PdfArray();
                        pageN.put(PdfName.ANNOTS, annots);
                        markUsed(pageN);
                    } else {
                        annots = (PdfArray) pdfobj;
                    }
                    annots.add(annotation.getIndirectReference());
                    markUsed(annots);
                    if (!annotation.isUsed()) {
                        PdfRectangle rect = (PdfRectangle) annotation.get(PdfName.RECT);
                        if (rect != null && (rect.left() != 0 || rect.right() != 0 || rect.top() != 0
                                || rect.bottom() != 0)) {
                            int rotation = reader.getPageRotation(pageN);
                            Rectangle pageSize = reader.getPageSizeWithRotation(pageN);
                            switch (rotation) {
                                case 90:
                                    annotation.put(PdfName.RECT, new PdfRectangle(
                                            pageSize.getTop() - rect.top(),
                                            rect.right(),
                                            pageSize.getTop() - rect.bottom(),
                                            rect.left()));
                                    break;
                                case 180:
                                    annotation.put(PdfName.RECT, new PdfRectangle(
                                            pageSize.getRight() - rect.left(),
                                            pageSize.getTop() - rect.bottom(),
                                            pageSize.getRight() - rect.right(),
                                            pageSize.getTop() - rect.top()));
                                    break;
                                case 270:
                                    annotation.put(PdfName.RECT, new PdfRectangle(
                                            rect.bottom(),
                                            pageSize.getRight() - rect.left(),
                                            rect.top(),
                                            pageSize.getRight() - rect.right()));
                                    break;
                            }
                        }
                    }
                }
                if (!annotation.isUsed()) {
                    annotation.setUsed();
                    addToBody(annotation, annotation.getIndirectReference());
                }
            }
        } catch (IOException e) {
            throw new ExceptionConverter(e);
        }
    }

    /**
     * Allows to add e.g. a Radiogroup without specifying a page for the data field parent. The parent (data) form field
     * isn't located on a page thus it doesn't make sense to specify one.
     *
     * @param annot annotation to be added
     */
    private void addAnnotationToDocument(PdfAnnotation annot) {
        try {
            ArrayList<PdfAnnotation> allAnnots = new ArrayList<>();
            if (annot.isForm()) {
                fieldsAdded = true;
                getAcroFields();
                PdfFormField field = (PdfFormField) annot;
                if (field.getParent() != null) {
                    return;
                }
                expandFields(field, allAnnots);
            } else {
                allAnnots.add(annot);
            }

            PdfDictionary pageN = null;

            for (int k = 0; k < allAnnots.size(); ++k) {
                annot = (PdfAnnotation) allAnnots.get(k);
                if (annot.getPlaceInPage() > 0) {
                    pageN = reader.getPageN(annot.getPlaceInPage());
                }
                if (annot.isForm()) {
                    if (!annot.isUsed()) {
                        HashMap<PdfTemplate, Object> templates = annot.getTemplates();
                        if (templates != null) {
                            fieldTemplates.putAll(templates);
                        }
                    }
                    PdfFormField field = (PdfFormField) annot;
                    if (field.getParent() == null) {
                        addDocumentField(field.getIndirectReference());
                    }
                }
                if (annot.isAnnotation()) {
                    //ensure that a page has been set for the annotations (=kids of the parent)
                    if (annot.isForm() && pageN != null) {
                        PdfObject pdfobj = PdfReader.getPdfObject(pageN.get(PdfName.ANNOTS), pageN);
                        PdfArray annots = null;
                        if (pdfobj == null || !pdfobj.isArray()) {
                            annots = new PdfArray();
                            pageN.put(PdfName.ANNOTS, annots);
                            markUsed(pageN);
                        } else {
                            annots = (PdfArray) pdfobj;
                        }
                        annots.add(annot.getIndirectReference());
                        markUsed(annots);
                        if (!annot.isUsed()) {
                            PdfRectangle rect = (PdfRectangle) annot.get(PdfName.RECT);
                            if (rect != null && (rect.left() != 0 || rect.right() != 0 || rect.top() != 0
                                    || rect.bottom() != 0)) {
                                int rotation = reader.getPageRotation(pageN);
                                Rectangle pageSize = reader.getPageSizeWithRotation(pageN);
                                switch (rotation) {
                                    case 90:
                                        annot.put(PdfName.RECT, new PdfRectangle(
                                                pageSize.getTop() - rect.top(),
                                                rect.right(),
                                                pageSize.getTop() - rect.bottom(),
                                                rect.left()));
                                        break;
                                    case 180:
                                        annot.put(PdfName.RECT, new PdfRectangle(
                                                pageSize.getRight() - rect.left(),
                                                pageSize.getTop() - rect.bottom(),
                                                pageSize.getRight() - rect.right(),
                                                pageSize.getTop() - rect.top()));
                                        break;
                                    case 270:
                                        annot.put(PdfName.RECT, new PdfRectangle(
                                                rect.bottom(),
                                                pageSize.getRight() - rect.left(),
                                                rect.top(),
                                                pageSize.getRight() - rect.right()));
                                        break;
                                }
                            }
                        }
                    } else {
                        throw new IllegalStateException(
                                "The radiobutton widget doesn't have a page: " + annot.toString());
                    }
                }

                if (!annot.isUsed()) {
                    annot.setUsed();
                    addToBody(annot, annot.getIndirectReference());
                }
            }
        } catch (IOException e) {
            throw new ExceptionConverter(e);
        }
    }

    public void addAnnotation(PdfAnnotation annot, int page) {
        //Bugfix to prevent that for autofill parents the /P page reference is added [^Lonzak]
        if (annot.isAnnotation()) {
            annot.setPage(page);
        }
        addAnnotation(annot, reader.getPageN(page));
    }

    /**
     * @see org.openpdf.text.pdf.PdfWriter#addAnnotation(org.openpdf.text.pdf.PdfAnnotation)
     */
    @Override
    public void addAnnotation(PdfAnnotation annot) {
        addAnnotationToDocument(annot);
    }

    private void outlineTravel(PRIndirectReference outline) {
        while (outline != null) {
            PdfDictionary outlineR = (PdfDictionary) PdfReader.getPdfObjectRelease(outline);
            PRIndirectReference first = (PRIndirectReference) outlineR.get(PdfName.FIRST);
            if (first != null) {
                outlineTravel(first);
            }
            PdfReader.killIndirect(outlineR.get(PdfName.DEST));
            PdfReader.killIndirect(outlineR.get(PdfName.A));
            PdfReader.killIndirect(outline);
            outline = (PRIndirectReference) outlineR.get(PdfName.NEXT);
        }
    }

    void deleteOutlines() {
        PdfDictionary catalog = reader.getCatalog();
        PRIndirectReference outlines = (PRIndirectReference) catalog.get(PdfName.OUTLINES);
        if (outlines == null) {
            return;
        }
        outlineTravel(outlines);
        PdfReader.killIndirect(outlines);
        catalog.remove(PdfName.OUTLINES);
        markUsed(catalog);
    }

    void setJavaScript() throws IOException {
        Map<String, PdfIndirectReference> djs = pdf.getDocumentLevelJS();
        if (djs.isEmpty()) {
            return;
        }
        PdfDictionary catalog = reader.getCatalog();
        PdfDictionary names = (PdfDictionary) PdfReader.getPdfObject(catalog.get(PdfName.NAMES), catalog);
        if (names == null) {
            names = new PdfDictionary();
            catalog.put(PdfName.NAMES, names);
            markUsed(catalog);
        }
        markUsed(names);
        PdfDictionary tree = PdfNameTree.writeTree(djs, this);
        names.put(PdfName.JAVASCRIPT, addToBody(tree).getIndirectReference());
    }

    void addFileAttachments() throws IOException {
        Map<String, PdfIndirectReference> fs = pdf.getDocumentFileAttachment();
        if (fs.isEmpty()) {
            return;
        }
        PdfDictionary catalog = reader.getCatalog();
        PdfDictionary names = (PdfDictionary) PdfReader.getPdfObject(catalog.get(PdfName.NAMES), catalog);
        if (names == null) {
            names = new PdfDictionary();
            catalog.put(PdfName.NAMES, names);
            markUsed(catalog);
        }
        markUsed(names);
        Map<String, PdfObject> old = PdfNameTree.readTree(
                (PdfDictionary) PdfReader.getPdfObjectRelease(names.get(PdfName.EMBEDDEDFILES)));
        for (Map.Entry<String, PdfIndirectReference> entry : fs.entrySet()) {
            String name = entry.getKey();
            int k = 0;
            String nn = name;
            while (old.containsKey(nn)) {
                ++k;
                nn += " " + k;
            }
            old.put(nn, entry.getValue());
        }
        PdfDictionary tree = PdfNameTree.writeTree(old, this);
        // Remove old EmbeddedFiles object if preset
        PdfObject oldEmbeddedFiles = names.get(PdfName.EMBEDDEDFILES);
        if (oldEmbeddedFiles != null) {
            PdfReader.killIndirect(oldEmbeddedFiles);
        }

        // Add new EmbeddedFiles object
        names.put(PdfName.EMBEDDEDFILES, addToBody(tree).getIndirectReference());
    }

    /**
     * Adds or replaces the Collection Dictionary in the Catalog.
     *
     * @param collection the new collection dictionary.
     */
    void makePackage(PdfCollection collection) {
        PdfDictionary catalog = reader.getCatalog();
        catalog.put(PdfName.COLLECTION, collection);
    }

    void setOutlines() throws IOException {
        if (newBookmarks == null) {
            return;
        }
        deleteOutlines();
        if (newBookmarks.isEmpty()) {
            return;
        }
        PdfDictionary catalog = reader.getCatalog();
        boolean namedAsNames = (catalog.get(PdfName.DESTS) != null);
        writeOutlines(catalog, namedAsNames);
        markUsed(catalog);
    }

    /**
     * Sets the viewer preferences.
     *
     * @param preferences the viewer preferences
     * @see PdfWriter#setViewerPreferences(int)
     */
    public void setViewerPreferences(int preferences) {
        useVp = true;
        this.viewerPreferences.setViewerPreferences(preferences);
    }

    /**
     * Adds a viewer preference
     *
     * @param key   a key for a viewer preference
     * @param value the value for the viewer preference
     * @see PdfViewerPreferences#addViewerPreference
     */
    public void addViewerPreference(PdfName key, PdfObject value) {
        useVp = true;
        this.viewerPreferences.addViewerPreference(key, value);
    }

    /**
     * Set the signature flags.
     *
     * @param f the flags. This flags are ORed with current ones
     */
    public void setSigFlags(int f) {
        sigFlags |= f;
    }

    /**
     * Always throws an <code>UnsupportedOperationException</code>.
     *
     * @param actionType ignore
     * @param action     ignore
     * @throws PdfException ignore
     * @see PdfStamper#setPageAction(PdfName, PdfAction, int)
     */
    public void setPageAction(PdfName actionType, PdfAction action) throws PdfException {
        throw new UnsupportedOperationException(MessageLocalization.getComposedMessage(
                "use.setpageaction.pdfname.actiontype.pdfaction.action.int.page"));
    }

    /**
     * Associates a file with the whole document, see {@link PdfWriter#addAssociatedFile(String,
     * PdfFileSpecification)}. Files that were associated with the document before are kept.
     */
    @Override
    public void addAssociatedFile(String description, PdfFileSpecification fs) throws IOException {
        addFileAttachment(description, fs);
        addAssociatedFile(reader.getCatalog(), fs);
    }

    /**
     * Always throws an {@code UnsupportedOperationException}.
     *
     * @param fs ignore
     * @see PdfStamper#addAssociatedFile(PdfFileSpecification, int)
     */
    @Override
    public void addPageAssociatedFile(PdfFileSpecification fs) {
        throw new UnsupportedOperationException("Use PdfStamper.addAssociatedFile(PdfFileSpecification, int).");
    }

    /**
     * Associates a file with a page of the document that is changed.
     *
     * @param fs   the file specification
     * @param page the page number, starting at 1
     * @throws IOException if the file specification cannot be written
     */
    void addPageAssociatedFile(PdfFileSpecification fs, int page) throws IOException {
        PdfDictionary pageDictionary = reader.getPageN(page);
        if (pageDictionary == null) {
            throw new IllegalArgumentException(MessageLocalization.getComposedMessage("invalid.page.number.1", page));
        }
        addAssociatedFile(pageDictionary, fs);
    }

    /**
     * Adds a file specification to the {@code /AF} array of a dictionary of the document that is changed. The array
     * is created if the dictionary does not have one, and an existing array is kept, also if it is an indirect
     * object.
     */
    private void addAssociatedFile(PdfDictionary dictionary, PdfFileSpecification fs) throws IOException {
        PdfObject current = dictionary.get(PdfName.AF);
        PdfObject resolved = PdfReader.getPdfObject(current);
        if (resolved instanceof PdfArray associatedFiles) {
            associatedFiles.add(fs.getReference());
            markUsed(current);
        } else {
            PdfArray associatedFiles = new PdfArray();
            associatedFiles.add(fs.getReference());
            dictionary.put(PdfName.AF, associatedFiles);
        }
        markUsed(dictionary);
    }

    /**
     * Sets the open and close page additional action.
     *
     * @param actionType the action type. It can be <CODE>PdfWriter.PAGE_OPEN</CODE> or
     *                   <CODE>PdfWriter.PAGE_CLOSE</CODE>
     * @param action     the action to perform
     * @param page       the page where the action will be applied. The first page is 1
     * @throws PdfException if the action type is invalid
     */
    void setPageAction(PdfName actionType, PdfAction action, int page) throws PdfException {
        if (!actionType.equals(PAGE_OPEN) && !actionType.equals(PAGE_CLOSE)) {
            throw new PdfException(MessageLocalization.getComposedMessage("invalid.page.additional.action.type.1",
                    actionType.toString()));
        }
        PdfDictionary pg = getExistingPage(page);
        PdfDictionary aa = (PdfDictionary) PdfReader.getPdfObject(pg.get(PdfName.AA), pg);
        if (aa == null) {
            aa = new PdfDictionary();
            pg.put(PdfName.AA, aa);
            markUsed(pg);
        }
        aa.put(actionType, action);
        markUsed(aa);
    }

    /**
     * Always throws an <code>UnsupportedOperationException</code>.
     *
     * @param seconds ignore
     */
    public void setDuration(int seconds) {
        throw new UnsupportedOperationException(MessageLocalization.getComposedMessage(
                "use.setpageaction.pdfname.actiontype.pdfaction.action.int.page"));
    }

    /**
     * Always throws an <code>UnsupportedOperationException</code>.
     *
     * @param transition ignore
     */
    public void setTransition(PdfTransition transition) {
        throw new UnsupportedOperationException(MessageLocalization.getComposedMessage(
                "use.setpageaction.pdfname.actiontype.pdfaction.action.int.page"));
    }

    /**
     * Sets the display duration for the page (for presentations)
     *
     * @param seconds the number of seconds to display the page. A negative value removes the entry
     * @param page    the page where the duration will be applied. The first page is 1
     */
    void setDuration(int seconds, int page) {
        PdfDictionary pg = getExistingPage(page);
        if (seconds < 0) {
            pg.remove(PdfName.DUR);
        } else {
            pg.put(PdfName.DUR, new PdfNumber(seconds));
        }
        markUsed(pg);
    }

    /**
     * Sets the transition for the page
     *
     * @param transition the transition object. A <code>null</code> removes the transition
     * @param page       the page where the transition will be applied. The first page is 1
     */
    void setTransition(PdfTransition transition, int page) {
        PdfDictionary pg = getExistingPage(page);
        if (transition == null) {
            pg.remove(PdfName.TRANS);
        } else {
            pg.put(PdfName.TRANS, transition.getTransitionDictionary());
        }
        markUsed(pg);
    }

    private PdfDictionary getExistingPage(int page) {
        PdfDictionary pg = reader.getPageN(page);
        if (pg == null) {
            throw new IllegalArgumentException(MessageLocalization.getComposedMessage("invalid.page.number.1", page));
        }
        return pg;
    }

    protected void markUsed(PdfObject obj) {
        if (append && obj != null) {
            PRIndirectReference ref;
            if (obj.type() == PdfObject.INDIRECT) {
                ref = (PRIndirectReference) obj;
            } else {
                ref = obj.getIndRef();
            }
            if (ref != null) {
                marked.put(ref.getNumber(), 1);
            }
        }
    }

    protected void markUsed(int num) {
        if (append) {
            marked.put(num, 1);
        }
    }

    /**
     * Getter for property append.
     *
     * @return Value of property append.
     */
    boolean isAppend() {
        return append;
    }

    /**
     * Additional-actions defining the actions to be taken in response to various trigger events affecting the document
     * as a whole. The actions types allowed are: <CODE>DOCUMENT_CLOSE</CODE>,
     * <CODE>WILL_SAVE</CODE>, <CODE>DID_SAVE</CODE>, <CODE>WILL_PRINT</CODE>
     * and <CODE>DID_PRINT</CODE>.
     *
     * @param actionType the action type
     * @param action     the action to execute in response to the trigger
     * @throws PdfException on invalid action type
     */
    public void setAdditionalAction(PdfName actionType, PdfAction action) throws PdfException {
        if (!(actionType.equals(DOCUMENT_CLOSE) ||
                actionType.equals(WILL_SAVE) ||
                actionType.equals(DID_SAVE) ||
                actionType.equals(WILL_PRINT) ||
                actionType.equals(DID_PRINT))) {
            throw new PdfException(
                    MessageLocalization.getComposedMessage("invalid.additional.action.type.1", actionType.toString()));
        }
        PdfDictionary aa = reader.getCatalog().getAsDict(PdfName.AA);
        if (aa == null) {
            if (action == null) {
                return;
            }
            aa = new PdfDictionary();
            reader.getCatalog().put(PdfName.AA, aa);
        }
        markUsed(aa);
        if (action == null) {
            aa.remove(actionType);
        } else {
            aa.put(actionType, action);
        }
    }

    /**
     * @see org.openpdf.text.pdf.PdfWriter#setOpenAction(org.openpdf.text.pdf.PdfAction)
     */
    public void setOpenAction(PdfAction action) {
        openAction = action;
    }

    /**
     * @see org.openpdf.text.pdf.PdfWriter#setOpenAction(java.lang.String)
     */
    public void setOpenAction(String name) {
        throw new UnsupportedOperationException(
                MessageLocalization.getComposedMessage("open.actions.by.name.are.not.supported"));
    }

    /**
     * @see org.openpdf.text.pdf.PdfWriter#setThumbnail(org.openpdf.text.Image)
     */
    public void setThumbnail(org.openpdf.text.Image image) {
        throw new UnsupportedOperationException(MessageLocalization.getComposedMessage("use.pdfstamper.setthumbnail"));
    }

    void setThumbnail(Image image, int page) throws DocumentException {
        PdfIndirectReference thumb = getImageReference(addDirectImageSimple(image));
        reader.resetReleasePage();
        PdfDictionary dic = getExistingPage(page);
        dic.put(PdfName.THUMB, thumb);
        reader.resetReleasePage();
    }

    public PdfContentByte getDirectContentUnder() {
        throw new UnsupportedOperationException(
                MessageLocalization.getComposedMessage("use.pdfstamper.getundercontent.or.pdfstamper.getovercontent"));
    }

    public PdfContentByte getDirectContent() {
        throw new UnsupportedOperationException(
                MessageLocalization.getComposedMessage("use.pdfstamper.getundercontent.or.pdfstamper.getovercontent"));
    }

    /**
     * Reads the OCProperties dictionary from the catalog of the existing document and fills the documentOCG,
     * documentOCGorder and OCGRadioGroup variables in PdfWriter. Note that the original OCProperties of the existing
     * document can contain more information.
     *
     * @since 2.1.2
     */
    protected void readOCProperties() {
        if (!documentOCG.isEmpty()) {
            return;
        }
        PdfDictionary dict = reader.getCatalog().getAsDict(PdfName.OCPROPERTIES);
        if (dict == null) {
            return;
        }
        PdfArray ocgs = dict.getAsArray(PdfName.OCGS);
        PdfIndirectReference ref;
        PdfLayer layer;
        Map<String, PdfLayer> ocgmap = new HashMap<>();
        for (PdfObject pdfObject : ocgs.getElements()) {
            ref = (PdfIndirectReference) pdfObject;
            layer = new PdfLayer(null);
            layer.setRef(ref);
            layer.setOnPanel(false);
            layer.merge((PdfDictionary) PdfReader.getPdfObject(ref));
            ocgmap.put(ref.toString(), layer);
        }
        PdfDictionary d = dict.getAsDict(PdfName.D);
        PdfArray off = d.getAsArray(PdfName.OFF);
        if (off != null) {
            for (PdfObject pdfObject : off.getElements()) {
                ref = (PdfIndirectReference) pdfObject;
                layer = ocgmap.get(ref.toString());
                layer.setOn(false);
            }
        }
        PdfArray order = d.getAsArray(PdfName.ORDER);
        if (order != null) {
            addOrder(null, order, ocgmap);
        }
        documentOCG.addAll(ocgmap.values());
        OCGRadioGroup = d.getAsArray(PdfName.RBGROUPS);
        OCGLocked = d.getAsArray(PdfName.LOCKED);
        if (OCGLocked == null) {
            OCGLocked = new PdfArray();
        }
    }

    /**
     * Recursive method to reconstruct the documentOCGorder variable in the writer.
     *
     * @param parent a parent PdfLayer (can be null)
     * @param arr    an array possibly containing children for the parent PdfLayer
     * @param ocgmap a HashMap with indirect reference Strings as keys and PdfLayer objects as values.
     * @since 2.1.2
     */
    private void addOrder(PdfLayer parent, PdfArray arr, Map<String, PdfLayer> ocgmap) {
        PdfObject obj;
        PdfLayer layer;
        for (int i = 0; i < arr.size(); i++) {
            obj = arr.getPdfObject(i);
            if (obj.isIndirect()) {
                layer = ocgmap.get(obj.toString());
                layer.setOnPanel(true);
                registerLayer(layer);
                if (parent != null) {
                    parent.addChild(layer);
                }
                if (arr.size() > i + 1 && arr.getPdfObject(i + 1).isArray()) {
                    i++;
                    addOrder(layer, (PdfArray) arr.getPdfObject(i), ocgmap);
                }
            } else if (obj.isArray()) {
                PdfArray sub = (PdfArray) obj;
                if (sub.isEmpty()) {
                    return;
                }
                obj = sub.getPdfObject(0);
                if (obj.isString()) {
                    layer = new PdfLayer(obj.toString());
                    layer.setOnPanel(true);
                    registerLayer(layer);
                    if (parent != null) {
                        parent.addChild(layer);
                    }
                    PdfArray array = new PdfArray();
                    sub.getElements().forEach(array::add);
                    addOrder(layer, array, ocgmap);
                } else {
                    addOrder(parent, (PdfArray) obj, ocgmap);
                }
            }
        }
    }

    /**
     * Gets the PdfLayer objects in an existing document as a Map with the names/titles of the layers as keys.
     *
     * @return a Map with all the PdfLayers in the document (and the name/title of the layer as key)
     * @since 2.1.2
     */
    public Map<String, PdfLayer> getPdfLayers() {
        if (documentOCG.isEmpty()) {
            readOCProperties();
        }
        Map<String, PdfLayer> map = new HashMap<>();
        PdfLayer layer;
        String key;
        for (Object o : documentOCG) {
            layer = (PdfLayer) o;
            if (layer.getTitle() == null) {
                key = layer.getAsString(PdfName.NAME).toString();
            } else {
                key = layer.getTitle();
            }
            if (map.containsKey(key)) {
                int seq = 2;
                String tmp = key + "(" + seq + ")";
                while (map.containsKey(tmp)) {
                    seq++;
                    tmp = key + "(" + seq + ")";
                }
                key = tmp;
            }
            map.put(key, layer);
        }
        return map;
    }

    /**
     * These methods are used by PdfStamper to override some PDF properties when signing PDF files.
     */

    public boolean isIncludeFileID() {
        return includeFileID;
    }

    public void setIncludeFileID(boolean includeFileID) {
        this.includeFileID = includeFileID;
    }

    public PdfObject getOverrideFileId() {
        return overrideFileId;
    }

    public void setOverrideFileId(PdfObject overrideFileId) {
        this.overrideFileId = overrideFileId;
    }

    public Calendar getModificationDate() {
        return modificationDate;
    }

    public void setModificationDate(Calendar modificationDate) {
        this.modificationDate = modificationDate;
    }

    public boolean isUpdateMetadata() {
        return updateMetadata;
    }

    public void setUpdateMetadata(boolean updateMetadata) {
        this.updateMetadata = updateMetadata;
    }

    public boolean isUpdateDocInfo() {
        return updateDocInfo;
    }

    public void setUpdateDocInfo(boolean updateDocInfo) {
        this.updateDocInfo = updateDocInfo;
    }

    static class PageStamp {

        PdfDictionary pageN;
        StampContent under;
        StampContent over;
        PageResources pageResources;
        int replacePoint = 0;

        PageStamp(PdfStamperImp stamper, PdfDictionary pageN) {
            this.pageN = pageN;
            pageResources = new PageResources();
            PdfDictionary resources = pageN.getAsDict(PdfName.RESOURCES);
            pageResources.setOriginalResources(resources, stamper.namePtr);
        }
    }

}
