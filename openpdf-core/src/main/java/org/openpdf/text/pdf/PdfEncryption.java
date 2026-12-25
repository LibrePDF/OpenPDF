/*
 * $Id: PdfEncryption.java 4065 2009-09-16 23:09:11Z psoares33 $
 *
 * Copyright 2001-2006 Paulo Soares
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

import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.error_messages.MessageLocalization;
import org.openpdf.text.pdf.crypto.ARCFOUREncryption;
import org.openpdf.text.pdf.crypto.IVGenerator;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;


/**
 * @author Paulo Soares (psoares@consiste.pt)
 * @author Kazuya Ujihara
 */
public class PdfEncryption {

    public static final int STANDARD_ENCRYPTION_40 = 2;

    public static final int STANDARD_ENCRYPTION_128 = 3;

    public static final int AES_128 = 4;

    public static final int AES_256_V3 = 6;

    /**
     * The revision of the deprecated AES-256 variant of Adobe Supplement to ISO 32000, ExtensionLevel 3.
     */
    private static final int AES_256_R5 = 5;

    /**
     * Cryptographically strong random source used for generating document IDs and IVs.
     */
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final byte[] pad = {(byte) 0x28, (byte) 0xBF, (byte) 0x4E,
            (byte) 0x5E, (byte) 0x4E, (byte) 0x75, (byte) 0x8A, (byte) 0x41,
            (byte) 0x64, (byte) 0x00, (byte) 0x4E, (byte) 0x56, (byte) 0xFF,
            (byte) 0xFA, (byte) 0x01, (byte) 0x08, (byte) 0x2E, (byte) 0x2E,
            (byte) 0x00, (byte) 0xB6, (byte) 0xD0, (byte) 0x68, (byte) 0x3E,
            (byte) 0x80, (byte) 0x2F, (byte) 0x0C, (byte) 0xA9, (byte) 0xFE,
            (byte) 0x64, (byte) 0x53, (byte) 0x69, (byte) 0x7A};

    private static final byte[] salt = {(byte) 0x73, (byte) 0x41, (byte) 0x6c,
            (byte) 0x54};

    private static final byte[] metadataPad = {(byte) 255, (byte) 255,
            (byte) 255, (byte) 255};
    static long seq = System.currentTimeMillis();
    /**
     * The public key security handler for certificate encryption. It is created when the first recipient is added,
     * so that encryption with a password does not need BouncyCastle, and is null until then.
     */
    protected PdfPublicKeySecurityHandler publicKeyHandler = null;
    /**
     * The encryption key for a particular object/generation
     */
    byte[] key;
    /**
     * The encryption key length for a particular object/generation
     */
    int keySize;
    /**
     * The global encryption key
     */
    byte[] mkey;
    /**
     * Work area to prepare the object/generation bytes
     */
    byte[] extra = new byte[5];
    /**
     * The encryption key for the owner
     */
    byte[] ownerKey = new byte[32];
    /**
     * The encryption key for the user
     */
    byte[] userKey = new byte[32];
    /**
     * Additional keys for AES_256_V3
     */
    byte[] oeKey;
    byte[] ueKey;
    byte[] perms;
    int permissions;
    byte[] documentID;
    private int revision;

    private ARCFOUREncryption arcfour = new ARCFOUREncryption();

    /**
     * The generic key length. It may be 40 or 128.
     */
    private int keyLength;

    private boolean encryptMetadata;

    /**
     * Indicates if the encryption is only necessary for embedded files.
     *
     * @since 2.1.3
     */
    private boolean embeddedFilesOnly;

    private int cryptoMode;

    /**
     * The revision that selects the password hash of a document that is read, see
     * {@link #setPasswordHashRevision(int)}.
     */
    private int passwordHashRevision = AES_256_V3;

    /**
     * Creates a new MD5 message digest. A digest is stateful and not thread safe, so each computation uses its own
     * instance. MD5 is mandated by the standard security handler of the PDF specification.
     */
    @SuppressWarnings("java:S4790")
    private static MessageDigest newMd5() {
        MessageDigest md5;
        try {
            md5 = MessageDigest.getInstance("MD5");
        } catch (Exception e) {
            throw new ExceptionConverter(e);
        }
        return md5;
    }

    public PdfEncryption() {
        // the public key security handler is created when the first recipient is added
    }

    public PdfEncryption(PdfEncryption enc) {
        this();
        if (enc.mkey != null) {
            mkey = enc.mkey.clone();
        }
        ownerKey = enc.ownerKey.clone();
        userKey = enc.userKey.clone();
        permissions = enc.permissions;
        if (enc.documentID != null) {
            documentID = enc.documentID.clone();
        }
        revision = enc.revision;
        keyLength = enc.keyLength;
        encryptMetadata = enc.encryptMetadata;
        embeddedFilesOnly = enc.embeddedFilesOnly;
        cryptoMode = enc.cryptoMode;
        publicKeyHandler = enc.publicKeyHandler;
        if (enc.ueKey != null) {
            ueKey = enc.ueKey.clone();
        }
        if (enc.oeKey != null) {
            oeKey = enc.oeKey.clone();
        }
        if (enc.perms != null) {
            perms = enc.perms.clone();
        }
        if (enc.key != null) {
            key = enc.key.clone();
        }
        keySize = enc.keySize;
    }

    public static byte[] createDocumentId() {
        // 16 bytes of cryptographically strong random data, replacing
        // the previous MD5(time+memory+seq) construction.
        byte[] id = new byte[16];
        SECURE_RANDOM.nextBytes(id);
        return id;
    }

    public static PdfObject createInfoId(byte[] id) {
        return createInfoId(id, createDocumentId());
    }

    public static PdfObject createInfoId(byte[] idPartOne, byte[] idPartTwo) {
        try (ByteBuffer buf = new ByteBuffer(90)) {
            buf.append('[').append('<');
            for (int k = 0; k < 16 && k < idPartOne.length; ++k) {
                buf.appendHex(idPartOne[k]);
            }
            buf.append('>').append('<');
            for (int k = 0; k < 16 && k < idPartTwo.length; ++k) {
                buf.appendHex(idPartTwo[k]);
            }
            buf.append('>').append(']');
            return new PdfLiteral(buf.toByteArray());

        } catch (IOException e) {
            throw new ExceptionConverter(e);
        }
    }

    /**
     * This method returns a changing part of the {@code fileId} when can be identified. Returns a complete
     * {@code fileId} of the changing part is not found.
     *
     * @param fileId {@link PdfObject}
     * @return byte array representing the changing part of the document identifier
     */
    public static byte[] getFileIdChangingPart(PdfObject fileId) {
        byte[] bytes = fileId.getBytes();
        boolean firstPartFound = false;
        int start = 0;
        int end = bytes.length;
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] == '<') {
                if (firstPartFound) {
                    start = i + 1;
                }
                firstPartFound = true;
            } else if (start > 0 && bytes[i] == '>') {
                end = i;
                break;
            }
        }
        if (firstPartFound && start > 0) {
            byte[] secondPartValue = new byte[end - start];
            System.arraycopy(bytes, start, secondPartValue, 0, end - start);
            if (isHexEncoded(secondPartValue)) {
                return decodeHex(secondPartValue);
            } else {
                return secondPartValue;
            }

        } else {
            // otherwise return provided value
            return bytes;
        }
    }

    private static boolean isHexEncoded(byte[] str) {
        if (str.length == 0 || str.length % 2 != 0) {
            return false;
        }
        for (int c : str) {
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) {
                return false;
            }
        }
        return true;
    }

    private static byte[] decodeHex(byte[] hexEncoded) {
        try (ByteBuffer byteBuffer = new ByteBuffer(hexEncoded.length / 2)) {
            for (int i = 0; i < hexEncoded.length; i += 2) {
                int firstDigit = Character.digit(hexEncoded[i], 16);
                int secondDigit = Character.digit(hexEncoded[i + 1], 16);
                byteBuffer.append((byte) ((firstDigit << 4) + secondDigit));
            }
            return byteBuffer.toByteArray();

        } catch (IOException e) {
            throw new ExceptionConverter(e);
        }
    }

    public void setCryptoMode(int mode, int kl) {
        cryptoMode = mode;
        encryptMetadata = (mode & PdfWriter.DO_NOT_ENCRYPT_METADATA) == 0;
        embeddedFilesOnly = (mode & PdfWriter.EMBEDDED_FILES_ONLY) == PdfWriter.EMBEDDED_FILES_ONLY;
        mode &= PdfWriter.ENCRYPTION_MASK;
        switch (mode) {
            case PdfWriter.STANDARD_ENCRYPTION_40 -> {
                encryptMetadata = true;
                embeddedFilesOnly = false;
                keyLength = 40;
                revision = STANDARD_ENCRYPTION_40;
            }
            case PdfWriter.STANDARD_ENCRYPTION_128 -> {
                embeddedFilesOnly = false;
                if (kl > 0) {
                    keyLength = kl;
                } else {
                    keyLength = 128;
                }
                revision = STANDARD_ENCRYPTION_128;
            }
            case PdfWriter.ENCRYPTION_AES_128 -> {
                keyLength = 128;
                revision = AES_128;
            }
            case PdfWriter.ENCRYPTION_AES_256_V3 -> {
                keyLength = 256;
                keySize = 32;
                revision = AES_256_V3;
            }
            default -> {
                throw new IllegalArgumentException(MessageLocalization.getComposedMessage("no.valid.encryption.mode"));
            }
        }
    }

    public int getCryptoMode() {
        return cryptoMode;
    }

    /**
     * Checks if the permissions of a password protected document allow screen readers to extract the content. The
     * permissions of a document encrypted for certificates are those of each recipient, and are not checked here.
     *
     * @return false if the permissions of a password protected document do not allow screen readers
     */
    boolean allowsScreenReaders() {
        return hasRecipients() || (permissions & PdfWriter.ALLOW_SCREENREADERS) != 0;
    }

    public boolean isMetadataEncrypted() {
        return encryptMetadata;
    }

    /**
     * Indicates if only the embedded files have to be encrypted.
     *
     * @return if true only the embedded files will be encrypted
     * @since 2.1.3
     */
    public boolean isEmbeddedFilesOnly() {
        return embeddedFilesOnly;
    }

    /**
     *
     */
    private byte[] padPassword(byte[] userPassword) {
        byte[] userPad = new byte[32];
        if (userPassword == null) {
            System.arraycopy(pad, 0, userPad, 0, 32);
        } else {
            System.arraycopy(userPassword, 0, userPad, 0, Math.min(
                    userPassword.length, 32));
            if (userPassword.length < 32) {
                System.arraycopy(pad, 0, userPad, userPassword.length,
                        32 - userPassword.length);
            }
        }

        return userPad;
    }

    /**
     *
     */
    private byte[] computeOwnerKey(byte[] userPad, byte[] ownerPad) {
        byte[] ownerKey = new byte[32];

        MessageDigest md5 = newMd5();
        byte[] digest = md5.digest(ownerPad);
        if (revision == STANDARD_ENCRYPTION_128 || revision == AES_128) {
            byte[] mkey = new byte[keyLength / 8];
            // only use for the input as many bit as the key consists of
            for (int k = 0; k < 50; ++k) {
                System.arraycopy(md5.digest(digest), 0, digest, 0, mkey.length);
            }
            System.arraycopy(userPad, 0, ownerKey, 0, 32);
            for (int i = 0; i < 20; ++i) {
                for (int j = 0; j < mkey.length; ++j) {
                    mkey[j] = (byte) (digest[j] ^ i);
                }
                arcfour.prepareARCFOURKey(mkey);
                arcfour.encryptARCFOUR(ownerKey);
            }
        } else {
            arcfour.prepareARCFOURKey(digest, 0, 5);
            arcfour.encryptARCFOUR(userPad, ownerKey);
        }

        return ownerKey;
    }

    /**
     * ownerKey, documentID must be setup
     */
    private void setupGlobalEncryptionKey(byte[] documentID, byte[] userPad,
            byte[] ownerKey, int permissions) {
        this.documentID = documentID;
        this.ownerKey = ownerKey;
        this.permissions = permissions;
        // use variable keylength
        mkey = new byte[keyLength / 8];

        // fixed by ujihara in order to follow PDF reference
        MessageDigest md5 = newMd5();
        md5.update(userPad);
        md5.update(ownerKey);

        byte[] ext = new byte[4];
        ext[0] = (byte) permissions;
        ext[1] = (byte) (permissions >> 8);
        ext[2] = (byte) (permissions >> 16);
        ext[3] = (byte) (permissions >> 24);
        md5.update(ext, 0, 4);
        if (documentID != null) {
            md5.update(documentID);
        }
        if (!encryptMetadata) {
            md5.update(metadataPad);
        }

        byte[] digest = new byte[mkey.length];
        System.arraycopy(md5.digest(), 0, digest, 0, mkey.length);

        // only use the really needed bits as input for the hash
        if (revision == STANDARD_ENCRYPTION_128 || revision == AES_128) {
            for (int k = 0; k < 50; ++k) {
                System.arraycopy(md5.digest(digest), 0, digest, 0, mkey.length);
            }
        }

        System.arraycopy(digest, 0, mkey, 0, mkey.length);
    }

    /**
     * mkey must be setup
     */
    // use the revision to choose the setup method
    private void setupUserKey() {
        if (revision == STANDARD_ENCRYPTION_128 || revision == AES_128) {
            MessageDigest md5 = newMd5();
            md5.update(pad);
            byte[] digest = md5.digest(documentID);
            System.arraycopy(digest, 0, userKey, 0, 16);
            for (int k = 16; k < 32; ++k) {
                userKey[k] = 0;
            }
            for (int i = 0; i < 20; ++i) {
                for (int j = 0; j < mkey.length; ++j) {
                    digest[j] = (byte) (mkey[j] ^ i);
                }
                arcfour.prepareARCFOURKey(digest, 0, mkey.length);
                arcfour.encryptARCFOUR(userKey, 0, 16);
            }
        } else {
            arcfour.prepareARCFOURKey(mkey);
            arcfour.encryptARCFOUR(pad, userKey);
        }
    }

    // gets keylength and revision and uses revision to choose the initial values
    // for permissions
    public void setupAllKeys(byte[] userPassword, byte[] ownerPassword,
            int permissions) {
        // without an owner password, a random one is used, so that nobody knows it
        byte[] owner = ownerPassword == null || ownerPassword.length == 0 ? createDocumentId() : ownerPassword;
        permissions |=
                (revision == STANDARD_ENCRYPTION_128 || revision == AES_128 || revision == AES_256_V3) ? 0xfffff0c0
                        : 0xffffffc0;
        permissions &= 0xfffffffc;
        if (revision == AES_256_V3) {
            // PDF 2.0 no longer has a permission for screen readers: bit 10 is always set (ISO 32000-2, table 22)
            permissions |= PdfWriter.ALLOW_SCREENREADERS;
        }
        this.permissions = permissions;
        documentID = createDocumentId();
        if (revision < AES_256_V3) {
            // PDF reference 3.5.2 Standard Security Handler, Algorithm 3.3-1
            // If there is no owner password, use the user password instead.
            byte[] userPad = padPassword(userPassword);
            byte[] ownerPad = padPassword(owner);

            this.ownerKey = computeOwnerKey(userPad, ownerPad);
            setupByUserPad(this.documentID, userPad, this.ownerKey, permissions);
        } else {
            try {
                key = IVGenerator.getIV(32);
                keySize = 32;
                computeUAndUeAlg8(userPassword);
                computeOAndOeAlg9(owner);
                computePermsAlg10(permissions);
            } catch (GeneralSecurityException e) {
                throw new ExceptionConverter(e);
            }
        }
    }

    /**
     * @param documentID   byte array of document id
     * @param userPassword byte array of user password
     * @param ownerKey     byte array of owner key
     * @param permissions  permissions
     */
    public void setupByUserPassword(byte[] documentID, byte[] userPassword,
            byte[] ownerKey, int permissions) {
        setupByUserPad(documentID, padPassword(userPassword), ownerKey,
                permissions);
    }

    /**
     *
     */
    private void setupByUserPad(byte[] documentID, byte[] userPad,
            byte[] ownerKey, int permissions) {
        setupGlobalEncryptionKey(documentID, userPad, ownerKey, permissions);
        setupUserKey();
    }

    /**
     * @param documentID    byte array of document id
     * @param ownerPassword byte array of owner password
     * @param userKey       byte array of user key
     * @param ownerKey      byte array of owner key
     * @param permissions   permissions
     */
    public void setupByOwnerPassword(byte[] documentID, byte[] ownerPassword,
            byte[] userKey, byte[] ownerKey, int permissions) {
        setupByOwnerPad(documentID, padPassword(ownerPassword), userKey,
                ownerKey, permissions);
    }

    private void setupByOwnerPad(byte[] documentID, byte[] ownerPad,
            byte[] userKey, byte[] ownerKey, int permissions) {
        byte[] userPad = computeOwnerKey(ownerKey, ownerPad); // userPad will
        // be set in
        // this.ownerKey
        setupGlobalEncryptionKey(documentID, userPad, ownerKey, permissions); // step
        // 3
        setupUserKey();
    }

    public void setupByEncryptionKey(byte[] key, int keylength) {
        mkey = new byte[keylength / 8];
        System.arraycopy(key, 0, mkey, 0, mkey.length);
        if (revision >= AES_256_V3) {
            // AESV3 uses the file encryption key for all objects, as setHashKey does not derive object keys
            this.key = mkey.clone();
            keySize = mkey.length;
        }
    }

    public void setHashKey(int number, int generation) {
        if (revision >= AES_256_V3) {
            return;
        }

        MessageDigest md5 = newMd5(); // added by ujihara
        extra[0] = (byte) number;
        extra[1] = (byte) (number >> 8);
        extra[2] = (byte) (number >> 16);
        extra[3] = (byte) generation;
        extra[4] = (byte) (generation >> 8);
        md5.update(mkey);
        md5.update(extra);
        if (revision == AES_128) {
            md5.update(salt);
        }
        key = md5.digest();
        keySize = mkey.length + 5;
        if (keySize > 16) {
            keySize = 16;
        }
    }

    // SHA-1 is required by the PDF public-key security handler
    @SuppressWarnings("java:S4790")
    public PdfDictionary getEncryptionDictionary() {
        PdfDictionary dic = new PdfDictionary();

        if (hasRecipients()) {
            PdfArray recipients = null;

            dic.put(PdfName.FILTER, PdfName.PUBSEC);
            dic.put(PdfName.R, new PdfNumber(revision));

            try {
                recipients = publicKeyHandler.getEncodedRecipients();
            } catch (Exception f) {
                throw new ExceptionConverter(f);
            }

            if (revision == STANDARD_ENCRYPTION_40) {
                dic.put(PdfName.V, new PdfNumber(1));
                dic.put(PdfName.SUBFILTER, PdfName.ADBE_PKCS7_S4);
                dic.put(PdfName.RECIPIENTS, recipients);
            } else if (revision == STANDARD_ENCRYPTION_128 && encryptMetadata) {
                dic.put(PdfName.V, new PdfNumber(2));
                dic.put(PdfName.LENGTH, new PdfNumber(128));
                dic.put(PdfName.SUBFILTER, PdfName.ADBE_PKCS7_S4);
                dic.put(PdfName.RECIPIENTS, recipients);
            } else {
                PdfDictionary stdcf = new PdfDictionary();
                stdcf.put(PdfName.RECIPIENTS, recipients);
                if (!encryptMetadata) {
                    stdcf.put(PdfName.ENCRYPTMETADATA, PdfBoolean.PDFFALSE);
                }

                dic.put(PdfName.SUBFILTER, PdfName.ADBE_PKCS7_S5);
                if (revision == AES_256_V3) {
                    // ISO 32000-2, 7.6.5.3: AES-256 crypt filter of the public-key security handler
                    dic.put(PdfName.V, new PdfNumber(5));
                    dic.put(PdfName.LENGTH, new PdfNumber(256));
                    stdcf.put(PdfName.CFM, PdfName.AESV3);
                    stdcf.put(PdfName.LENGTH, new PdfNumber(256));
                } else {
                    dic.put(PdfName.R, new PdfNumber(AES_128));
                    dic.put(PdfName.V, new PdfNumber(4));
                    if (revision == AES_128) {
                        stdcf.put(PdfName.CFM, PdfName.AESV2);
                    } else {
                        stdcf.put(PdfName.CFM, PdfName.V2);
                    }
                }
                PdfDictionary cf = new PdfDictionary();
                cf.put(PdfName.DEFAULTCRYPTFILTER, stdcf);
                dic.put(PdfName.CF, cf);
                if (embeddedFilesOnly) {
                    dic.put(PdfName.EFF, PdfName.DEFAULTCRYPTFILTER);
                    dic.put(PdfName.STRF, PdfName.IDENTITY);
                    dic.put(PdfName.STMF, PdfName.IDENTITY);
                } else {
                    dic.put(PdfName.STRF, PdfName.DEFAULTCRYPTFILTER);
                    dic.put(PdfName.STMF, PdfName.DEFAULTCRYPTFILTER);
                }
            }

            MessageDigest md = null;
            byte[] encodedRecipient = null;

            try {
                // ISO 32000-2, 7.6.5.3: SHA-256 for AESV3, SHA-1 for the older crypt filters
                md = MessageDigest.getInstance(revision == AES_256_V3 ? "SHA-256" : "SHA-1");
                md.update(publicKeyHandler.getSeed());
                for (int i = 0; i < publicKeyHandler.getRecipientsSize(); i++) {
                    encodedRecipient = publicKeyHandler.getEncodedRecipient(i);
                    md.update(encodedRecipient);
                }
                if (!encryptMetadata) {
                    md.update(new byte[]{(byte) 255, (byte) 255, (byte) 255,
                            (byte) 255});
                }
            } catch (Exception f) {
                throw new ExceptionConverter(f);
            }

            byte[] mdResult = md.digest();

            setupByEncryptionKey(mdResult, keyLength);
        } else {
            dic.put(PdfName.FILTER, PdfName.STANDARD);
            dic.put(PdfName.O, new PdfLiteral(PdfContentByte
                    .escapeString(ownerKey)));
            dic.put(PdfName.U, new PdfLiteral(PdfContentByte
                    .escapeString(userKey)));
            dic.put(PdfName.P, new PdfNumber(permissions));
            dic.put(PdfName.R, new PdfNumber(revision));

            if (revision == STANDARD_ENCRYPTION_40) {
                dic.put(PdfName.V, new PdfNumber(1));
            } else if (revision == STANDARD_ENCRYPTION_128 && encryptMetadata) {
                dic.put(PdfName.V, new PdfNumber(2));
                dic.put(PdfName.LENGTH, new PdfNumber(128));
            } else if (revision == STANDARD_ENCRYPTION_128 || revision == AES_128) {
                if (!encryptMetadata) {
                    dic.put(PdfName.ENCRYPTMETADATA, PdfBoolean.PDFFALSE);
                }
                dic.put(PdfName.R, new PdfNumber(AES_128));
                dic.put(PdfName.V, new PdfNumber(4));
                dic.put(PdfName.LENGTH, new PdfNumber(128));
                PdfDictionary stdcf = new PdfDictionary();
                stdcf.put(PdfName.LENGTH, new PdfNumber(16));
                if (embeddedFilesOnly) {
                    stdcf.put(PdfName.AUTHEVENT, PdfName.EFOPEN);
                    dic.put(PdfName.EFF, PdfName.STDCF);
                    dic.put(PdfName.STRF, PdfName.IDENTITY);
                    dic.put(PdfName.STMF, PdfName.IDENTITY);
                } else {
                    stdcf.put(PdfName.AUTHEVENT, PdfName.DOCOPEN);
                    dic.put(PdfName.STRF, PdfName.STDCF);
                    dic.put(PdfName.STMF, PdfName.STDCF);
                }
                if (revision == AES_128) {
                    stdcf.put(PdfName.CFM, PdfName.AESV2);
                } else {
                    stdcf.put(PdfName.CFM, PdfName.V2);
                }
                PdfDictionary cf = new PdfDictionary();
                cf.put(PdfName.STDCF, stdcf);
                dic.put(PdfName.CF, cf);
            } else if (revision == AES_256_V3) {
                if (!encryptMetadata) {
                    dic.put(PdfName.ENCRYPTMETADATA, PdfBoolean.PDFFALSE);
                }
                dic.put(PdfName.V, new PdfNumber(5));
                dic.put(PdfName.OE, new PdfLiteral(PdfContentByte.escapeString(oeKey)));
                dic.put(PdfName.UE, new PdfLiteral(PdfContentByte.escapeString(ueKey)));
                dic.put(PdfName.PERMS, new PdfLiteral(PdfContentByte.escapeString(perms)));
                dic.put(PdfName.LENGTH, new PdfNumber(256));
                PdfDictionary stdcf = new PdfDictionary();
                stdcf.put(PdfName.LENGTH, new PdfNumber(32));
                if (embeddedFilesOnly) {
                    stdcf.put(PdfName.AUTHEVENT, PdfName.EFOPEN);
                    dic.put(PdfName.EFF, PdfName.STDCF);
                    dic.put(PdfName.STRF, PdfName.IDENTITY);
                    dic.put(PdfName.STMF, PdfName.IDENTITY);
                } else {
                    stdcf.put(PdfName.AUTHEVENT, PdfName.DOCOPEN);
                    dic.put(PdfName.STRF, PdfName.STDCF);
                    dic.put(PdfName.STMF, PdfName.STDCF);
                }
                stdcf.put(PdfName.CFM, PdfName.AESV3);
                PdfDictionary cf = new PdfDictionary();
                cf.put(PdfName.STDCF, stdcf);
                dic.put(PdfName.CF, cf);
            }
        }

        return dic;
    }

    public PdfObject getFileID() {
        return createInfoId(documentID);
    }

    public OutputStreamEncryption getEncryptionStream(OutputStream os) {
        return new OutputStreamEncryption(os, key, 0, keySize, revision);
    }

    public int calculateStreamSize(int n) {
        if (revision == AES_128 || revision == AES_256_V3) {
            return (n & 0x7ffffff0) + 32;
        } else {
            return n;
        }
    }

    public byte[] encryptByteArray(byte[] b) {
        try {
            ByteArrayOutputStream ba = new ByteArrayOutputStream();
            OutputStreamEncryption os2 = getEncryptionStream(ba);
            os2.write(b);
            os2.finish();
            return ba.toByteArray();
        } catch (IOException ex) {
            throw new ExceptionConverter(ex);
        }
    }

    public StandardDecryption getDecryptor() {
        return new StandardDecryption(key, 0, keySize, revision);
    }

    public byte[] decryptByteArray(byte[] b) {
        try {
            ByteArrayOutputStream ba = new ByteArrayOutputStream();
            StandardDecryption dec = getDecryptor();
            byte[] b2 = dec.update(b, 0, b.length);
            if (b2 != null) {
                ba.write(b2);
            }
            b2 = dec.finish();
            if (b2 != null) {
                ba.write(b2);
            }
            return ba.toByteArray();
        } catch (IOException ex) {
            throw new ExceptionConverter(ex);
        }
    }

    public void addRecipient(Certificate cert, int permission) {
        documentID = createDocumentId();
        if (publicKeyHandler == null) {
            publicKeyHandler = new PdfPublicKeySecurityHandler();
        }
        publicKeyHandler.addRecipient(new PdfPublicKeyRecipient(cert,
                permission));
    }

    /**
     * Checks whether the document is encrypted for certificates.
     */
    private boolean hasRecipients() {
        return publicKeyHandler != null && publicKeyHandler.getRecipientsSize() > 0;
    }

    public byte[] computeUserPassword(byte[] ownerPassword) {
        byte[] userPad = computeOwnerKey(ownerKey, padPassword(ownerPassword));
        for (int i = 0; i < userPad.length; i++) {
            boolean match = true;
            for (int j = 0; j < userPad.length - i; j++) {
                if (userPad[i + j] != pad[j]) {
                    match = false;
                    break;
                }
            }
            if (!match) {
                continue;
            }
            byte[] userPassword = new byte[i];
            System.arraycopy(userPad, 0, userPassword, 0, i);
            return userPassword;
        }
        return userPad;
    }

    //
    // AESv3 (AES256 according to ISO 32000-2) support
    //

    /**
     * implements step d of Algorithm 2.A: Retrieving the file encryption key from an encrypted document in order to
     * decrypt it (revision 6 and later) - ISO 32000-2 section 7.6.4.3.3
     */
    public void setupByOwnerPassword(byte[] documentID, byte[] ownerPassword,
            byte[] uValue, byte[] ueValue, byte[] oValue, byte[] oeValue, int permissions)
            throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");

        byte[] hashAlg2B = passwordHash(ownerPassword, Arrays.copyOfRange(oValue, 40, 48), uValue);
        cipher.init(Cipher.DECRYPT_MODE,
                new SecretKeySpec(hashAlg2B, "AES"),
                new IvParameterSpec(new byte[16]));
        key = cipher.update(oeValue, 0, oeValue.length);

        this.ownerKey = oValue;
        this.userKey = uValue;
        this.documentID = documentID;
        this.permissions = permissions;
    }

    /**
     * implements step e of Algorithm 2.A: Retrieving the file encryption key from an encrypted document in order to
     * decrypt it (revision 6 and later) - ISO 32000-2 section 7.6.4.3.3
     */
    public void setupByUserPassword(byte[] documentID, byte[] userPassword,
            byte[] uValue, byte[] ueValue, byte[] oValue, byte[] oeValue, int permissions)
            throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");

        byte[] hashAlg2B = passwordHash(userPassword, Arrays.copyOfRange(uValue, 40, 48), null);
        cipher.init(Cipher.DECRYPT_MODE,
                new SecretKeySpec(hashAlg2B, "AES"),
                new IvParameterSpec(new byte[16]));
        key = cipher.update(ueValue, 0, ueValue.length);

        this.ownerKey = oValue;
        this.userKey = uValue;
        this.documentID = documentID;
        this.permissions = permissions;
    }

    /**
     * implements step f of Algorithm 2.A: Retrieving the file encryption key from an encrypted document in order to
     * decrypt it (revision 6 and later) - ISO 32000-2 section 7.6.4.3.3
     */
    public boolean decryptAndCheckPerms(byte[] permsValue) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");

        cipher.init(Cipher.DECRYPT_MODE,
                new SecretKeySpec(key, "AES"),
                new IvParameterSpec(new byte[16]));
        byte[] decPerms = cipher.update(permsValue, 0, permsValue.length);

        permissions = (decPerms[0] & 0xff) | ((decPerms[1] & 0xff) << 8)
                | ((decPerms[2] & 0xff) << 16) | ((decPerms[2] & 0xff) << 24);
        encryptMetadata = decPerms[8] == (byte) 'T';

        return decPerms[9] == (byte) 'a' && decPerms[10] == (byte) 'd' && decPerms[11] == (byte) 'b';
    }

    /**
     * Sets the revision of the standard security handler of the document that is read. It selects the hash that is
     * computed from the password: revision 5 uses a single SHA-256, revision 6 uses Algorithm 2.B.
     *
     * @param passwordHashRevision the value of <code>R</code> in the encryption dictionary, 5 or 6
     */
    void setPasswordHashRevision(int passwordHashRevision) {
        this.passwordHashRevision = passwordHashRevision;
    }

    /**
     * Computes the hash of a password for a document that is read, with the algorithm of its revision.
     */
    byte[] passwordHash(byte[] input, byte[] salt, byte[] userKey) throws GeneralSecurityException {
        if (passwordHashRevision == AES_256_R5) {
            return hashRevision5(input, salt, userKey);
        }
        return hashAlg2B(input, salt, userKey);
    }

    /**
     * Computes the hash of revision 5: the SHA-256 of the password, the salt and, for the owner password, the
     * <code>U</code> value - Adobe Supplement to ISO 32000, BaseVersion 1.7, ExtensionLevel 3, section 3.5.2.
     * Revision 5 is deprecated by ISO 32000-2 and is only read, never written.
     */
    private static byte[] hashRevision5(byte[] input, byte[] salt, byte[] userKey) throws GeneralSecurityException {
        final MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        sha256.update(input);
        sha256.update(salt);
        if (userKey != null) {
            sha256.update(userKey);
        }
        return sha256.digest();
    }

    /**
     * implements Algorithm 2.B: Computing a hash (revision 6 and later) - ISO 32000-2 section 7.6.4.3.4
     */
    byte[] hashAlg2B(byte[] input, byte[] salt, byte[] userKey) throws GeneralSecurityException {
        final MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        final MessageDigest sha384 = MessageDigest.getInstance("SHA-384");
        final MessageDigest sha512 = MessageDigest.getInstance("SHA-512");
        final Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");

        if (userKey == null) {
            userKey = new byte[0];
        }

        sha256.update(input);
        sha256.update(salt);
        sha256.update(userKey);
        byte[] k = sha256.digest();

        for (int round = 0, lastEByte = 0; round < 64 || lastEByte > round - 32; round++) {
            int singleSequenceSize = input.length + k.length + userKey.length;
            byte[] k1 = new byte[singleSequenceSize * 64];
            System.arraycopy(input, 0, k1, 0, input.length);
            System.arraycopy(k, 0, k1, input.length, k.length);
            System.arraycopy(userKey, 0, k1, input.length + k.length, userKey.length);
            for (int i = 1; i < 64; i++) {
                System.arraycopy(k1, 0, k1, singleSequenceSize * i, singleSequenceSize);
            }

            cipher.init(Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(Arrays.copyOf(k, 16), "AES"),
                    new IvParameterSpec(Arrays.copyOfRange(k, 16, 32)));
            byte[] e = cipher.update(k1, 0, k1.length);
            lastEByte = e[e.length - 1] & 0xFF;

            switch (new BigInteger(1, Arrays.copyOf(e, 16)).remainder(BigInteger.valueOf(3)).intValue()) {
                case 0 -> k = sha256.digest(e);
                case 1 -> k = sha384.digest(e);
                case 2 -> k = sha512.digest(e);
            }
        }

        return Arrays.copyOf(k, 32);
    }

    /**
     * implements Algorithm 8: Computing the encryption dictionary’s U (user password) and UE (user encryption) values
     * (Security handlers of revision 6) - ISO 32000-2 section 7.6.4.4.7
     */
    void computeUAndUeAlg8(byte[] userPassword) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");

        if (userPassword == null) {
            userPassword = new byte[0];
        } else if (userPassword.length > 127) {
            userPassword = Arrays.copyOf(userPassword, 127);
        }

        byte[] userSalts = IVGenerator.getIV(16);

        userKey = new byte[48];
        System.arraycopy(userSalts, 0, userKey, 32, 16);
        byte[] hashAlg2B = hashAlg2B(userPassword, Arrays.copyOf(userSalts, 8), null);
        System.arraycopy(hashAlg2B, 0, userKey, 0, 32);

        hashAlg2B = hashAlg2B(userPassword, Arrays.copyOfRange(userSalts, 8, 16), null);
        cipher.init(Cipher.ENCRYPT_MODE,
                new SecretKeySpec(hashAlg2B, "AES"),
                new IvParameterSpec(new byte[16]));
        ueKey = cipher.update(key, 0, keySize);
    }

    /**
     * implements Algorithm 9: Computing the encryption dictionary’s O (owner password) and OE (owner encryption) values
     * (Security handlers of revision 6) - ISO 32000-2 section 7.6.4.4.8
     */
    void computeOAndOeAlg9(byte[] ownerPassword) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");

        if (ownerPassword == null) {
            ownerPassword = new byte[0];
        } else if (ownerPassword.length > 127) {
            ownerPassword = Arrays.copyOf(ownerPassword, 127);
        }

        byte[] ownerSalts = IVGenerator.getIV(16);

        ownerKey = new byte[48];
        System.arraycopy(ownerSalts, 0, ownerKey, 32, 16);
        byte[] hashAlg2B = hashAlg2B(ownerPassword, Arrays.copyOf(ownerSalts, 8), userKey);
        System.arraycopy(hashAlg2B, 0, ownerKey, 0, 32);

        hashAlg2B = hashAlg2B(ownerPassword, Arrays.copyOfRange(ownerSalts, 8, 16), userKey);
        cipher.init(Cipher.ENCRYPT_MODE,
                new SecretKeySpec(hashAlg2B, "AES"),
                new IvParameterSpec(new byte[16]));
        oeKey = cipher.update(key, 0, keySize);
    }

    /**
     * implements Algorithm 10: Computing the encryption dictionary’s Perms (permissions) value (Security handlers of
     * revision 6) - ISO 32000-2 section 7.6.4.4.9
     */
    void computePermsAlg10(int permissions) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");

        byte[] rawPerms = new byte[16];
        rawPerms[0] = (byte) (permissions & 0xff);
        rawPerms[1] = (byte) ((permissions & 0xff00) >> 8);
        rawPerms[2] = (byte) ((permissions & 0xff0000) >> 16);
        rawPerms[3] = (byte) ((permissions & 0xff000000) >> 24);
        rawPerms[4] = (byte) 0xff;
        rawPerms[5] = (byte) 0xff;
        rawPerms[6] = (byte) 0xff;
        rawPerms[7] = (byte) 0xff;
        rawPerms[8] = (byte) (encryptMetadata ? 'T' : 'F');
        rawPerms[9] = (byte) 'a';
        rawPerms[10] = (byte) 'd';
        rawPerms[11] = (byte) 'b';
        System.arraycopy(IVGenerator.getIV(4), 0, rawPerms, 12, 4);

        cipher.init(Cipher.ENCRYPT_MODE,
                new SecretKeySpec(key, "AES"),
                new IvParameterSpec(new byte[16]));
        perms = cipher.update(rawPerms, 0, 16);
    }
}
