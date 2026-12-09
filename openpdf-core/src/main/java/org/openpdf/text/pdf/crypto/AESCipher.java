/*
 * $Id: AESCipher.java 3117 2008-01-31 05:53:22Z xlv $
 *
 * Copyright 2006 Paulo Soares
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
package org.openpdf.text.pdf.crypto;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Creates an AES Cipher with CBC and padding PKCS5/7.
 *
 * <p>The cipher comes from the Java Cryptography Architecture, so it is provided by the security providers of the
 * JVM, for example a FIPS 140 validated provider, and BouncyCastle is not needed. Decryption holds the last block
 * back until {@link #doFinal()}, which removes the padding. A last block with invalid padding, or an incomplete last
 * block, is left out instead of throwing an exception, so that damaged documents can still be read.
 *
 * @author Paulo Soares (psoares@consiste.pt)
 */
public class AESCipher {

    private static final int BLOCK_SIZE = 16;

    /**
     * The PDF specification defines encrypted documents with AES in CBC mode. Their integrity is not protected by the
     * encryption, so another mode, such as GCM, cannot be used. The padding is added and removed by this class, so that
     * it behaves like the BouncyCastle cipher that was used before. Encryption and decryption each create their own
     * cipher.
     */
    private static final String AES_CBC = "AES/CBC/NoPadding";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Cipher cipher;
    private final boolean forEncryption;

    /**
     * Decryption only: the last decrypted block, which is held back until {@link #doFinal()} because it holds the
     * padding, or {@code null}.
     */
    private byte[] held;

    /**
     * Encryption only: the number of bytes encrypted so far, to compute the padding.
     */
    private long encrypted;

    /**
     * Creates a new instance of AESCipher
     *
     * @param forEncryption If it is for encryption
     * @param iv            An initialization vector
     * @param key           Bytes for key
     * @deprecated use {@link #forEncryption(byte[])}, which creates a random initialization vector, or
     * {@link #forDecryption(byte[], byte[])}
     */
    @Deprecated(since = "4.0.1")
    public AESCipher(boolean forEncryption, byte[] key, byte[] iv) {
        this(forEncryption, forEncryption ? encryptingCipher(key, iv) : decryptingCipher(key, iv));
    }

    private AESCipher(boolean forEncryption, Cipher cipher) {
        this.forEncryption = forEncryption;
        this.cipher = cipher;
    }

    /**
     * Creates a cipher that encrypts, with a random initialization vector from the security provider. The vector must
     * be stored in front of the encrypted data: get it with {@link #getIV()}.
     *
     * @param key the key
     * @return the cipher
     */
    public static AESCipher forEncryption(byte[] key) {
        try {
            Cipher cipher = Cipher.getInstance(AES_CBC);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), SECURE_RANDOM);
            return new AESCipher(true, cipher);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Cannot create an AES cipher: " + e.getMessage(), e);
        }
    }

    /**
     * Creates a cipher that decrypts.
     *
     * @param key the key
     * @param iv  the initialization vector, which is read from the encrypted data
     * @return the cipher
     */
    public static AESCipher forDecryption(byte[] key, byte[] iv) {
        return new AESCipher(false, decryptingCipher(key, iv));
    }

    private static Cipher encryptingCipher(byte[] key, byte[] iv) {
        try {
            Cipher cipher = Cipher.getInstance(AES_CBC);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher;
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Cannot create an AES cipher: " + e.getMessage(), e);
        }
    }

    private static Cipher decryptingCipher(byte[] key, byte[] iv) {
        try {
            Cipher cipher = Cipher.getInstance(AES_CBC);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher;
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Cannot create an AES cipher: " + e.getMessage(), e);
        }
    }

    /**
     * Returns the initialization vector.
     *
     * @return a copy of the initialization vector, 16 bytes
     */
    public byte[] getIV() {
        return cipher.getIV();
    }

    public byte[] update(byte[] inp, int inpOff, int inpLen) {
        if (forEncryption) {
            encrypted += inpLen;
            return cipher.update(inp, inpOff, inpLen);
        }
        // the cipher keeps an incomplete block itself; the last decrypted block, which may hold the padding, is held
        // back until doFinal
        byte[] decrypted = cipher.update(inp, inpOff, inpLen);
        if (decrypted == null || decrypted.length == 0) {
            return null;
        }
        byte[] all = held == null ? decrypted : concat(held, 0, held.length, decrypted, 0, decrypted.length);
        held = Arrays.copyOfRange(all, all.length - BLOCK_SIZE, all.length);
        return all.length == BLOCK_SIZE ? null : Arrays.copyOf(all, all.length - BLOCK_SIZE);
    }

    /**
     * Ends the encryption or decryption. Encryption adds the PKCS#7 padding. Decryption removes it; if the last block
     * is incomplete or its padding is not valid, the data is damaged and the last block is left out, so that the rest
     * of a damaged document can still be read.
     *
     * @return the last bytes, which may be none
     */
    public byte[] doFinal() {
        if (forEncryption) {
            // PKCS#7 padding: 1 to 16 bytes, each with the number of padding bytes
            int count = BLOCK_SIZE - (int) (encrypted % BLOCK_SIZE);
            byte[] padding = new byte[count];
            for (int k = 0; k < count; k++) {
                padding[k] = (byte) count;
            }
            try {
                return cipher.doFinal(padding);
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }
        byte[] last = held;
        held = null;
        try {
            cipher.doFinal();
        } catch (GeneralSecurityException _) {
            // an incomplete last block: the block before it is data
            return last == null ? new byte[0] : last;
        }
        if (last == null) {
            return new byte[0];
        }
        int count = paddingCount(last);
        return count < 0 ? new byte[0] : Arrays.copyOf(last, BLOCK_SIZE - count);
    }

    /**
     * Returns the number of PKCS#7 padding bytes at the end of a block, or -1 if the padding is not valid.
     */
    private static int paddingCount(byte[] block) {
        int count = block[block.length - 1] & 0xff;
        if (count == 0 || count > block.length) {
            return -1;
        }
        for (int k = block.length - count; k < block.length; k++) {
            if ((block[k] & 0xff) != count) {
                return -1;
            }
        }
        return count;
    }

    private static byte[] concat(byte[] first, int firstOff, int firstLen, byte[] second, int secondOff,
            int secondLen) {
        byte[] result = new byte[firstLen + secondLen];
        System.arraycopy(first, firstOff, result, 0, firstLen);
        System.arraycopy(second, secondOff, result, firstLen, secondLen);
        return result;
    }
}
