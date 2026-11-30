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
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Creates an AES Cipher with CBC and padding PKCS5/7. It uses the AES implementation of the Java runtime.
 *
 * @author Paulo Soares (psoares@consiste.pt)
 */
public class AESCipher {

    private static final byte[] EMPTY = new byte[0];

    private final Cipher cipher;

    /**
     * Creates a new instance of AESCipher
     *
     * @param forEncryption If it is for encryption
     * @param iv            An initialization vector
     * @param key           Bytes for key
     * @throws IllegalArgumentException if the key or the initialization vector does not have a valid length
     */
    // AES in CBC mode with PKCS#5 padding is mandated by the PDF specification for the crypt filters AESV2 and AESV3,
    // ISO 32000-2 section 7.6.3. Another mode or padding would write files that no PDF reader can open.
    @SuppressWarnings("java:S5542")
    public AESCipher(boolean forEncryption, byte[] key, byte[] iv) {
        try {
            cipher = Cipher.getInstance("AES/CBC/PKCS5Padding"); // nosemgrep
            cipher.init(forEncryption ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE,
                    new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    /**
     * Processes a part of the data.
     *
     * @param inp    the data
     * @param inpOff the offset of the data
     * @param inpLen the length of the data
     * @return the output that is available, or <code>null</code> if there is none yet
     */
    public byte[] update(byte[] inp, int inpOff, int inpLen) {
        byte[] outp = cipher.update(inp, inpOff, inpLen);
        return outp == null || outp.length == 0 ? null : outp;
    }

    /**
     * Finishes the encryption or decryption.
     *
     * @return the last bytes. They are empty when data that is decrypted does not end in a complete block with a
     *         valid padding
     */
    public byte[] doFinal() {
        try {
            return cipher.doFinal();
        } catch (GeneralSecurityException e) {
            return EMPTY;
        }
    }

}
