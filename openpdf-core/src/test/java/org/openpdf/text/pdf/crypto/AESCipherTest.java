package org.openpdf.text.pdf.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Random;
import org.bouncycastle.crypto.engines.AESEngine;
import org.bouncycastle.crypto.modes.CBCBlockCipher;
import org.bouncycastle.crypto.paddings.PaddedBufferedBlockCipher;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.crypto.params.ParametersWithIV;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link AESCipher} uses the Java Cryptography Architecture. It must give the same output as the BouncyCastle cipher
 * that it replaces, also for damaged input, so that documents are encrypted and decrypted as before.
 */
class AESCipherTest {

    private static final Random RANDOM = new Random(921);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @ParameterizedTest
    @ValueSource(ints = {16, 32})
    void encryptionGivesTheSameBytesAsBouncyCastle(int keyLength) {
        for (int run = 0; run < 200; run++) {
            byte[] key = bytes(keyLength);
            byte[] data = bytes(RANDOM.nextInt(100));
            int[] chunks = chunks(data.length);
            AESCipher cipher = AESCipher.forEncryption(key);

            assertThat(run(cipher, data, chunks))
                    .isEqualTo(runBouncyCastle(true, key, cipher.getIV(), data, chunks));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 32})
    void decryptionGivesTheSameBytesAsBouncyCastle(int keyLength) {
        for (int run = 0; run < 200; run++) {
            byte[] key = bytes(keyLength);
            byte[] plain = bytes(RANDOM.nextInt(100));
            AESCipher encryption = AESCipher.forEncryption(key);
            byte[] iv = encryption.getIV();
            byte[] encrypted = run(encryption, plain, new int[] {plain.length});
            int[] chunks = chunks(encrypted.length);

            byte[] decrypted = run(AESCipher.forDecryption(key, iv), encrypted, chunks);
            assertThat(decrypted).isEqualTo(plain)
                    .isEqualTo(runBouncyCastle(false, key, iv, encrypted, chunks));
        }
    }

    @Test
    void everyEncryptionHasItsOwnInitializationVector() {
        byte[] key = bytes(32);

        assertThat(AESCipher.forEncryption(key).getIV()).hasSize(16)
                .isNotEqualTo(AESCipher.forEncryption(key).getIV());
    }

    @Test
    void damagedInputIsDecryptedLikeBouncyCastleWithoutTheBlockOfZeros() {
        for (int run = 0; run < 500; run++) {
            byte[] key = bytes(16);
            byte[] iv = iv();
            // random bytes of any length: wrong padding, an incomplete last block or nothing at all
            byte[] damaged = bytes(RANDOM.nextInt(70));
            int[] chunks = chunks(damaged.length);

            byte[] decrypted = run(AESCipher.forDecryption(key, iv), damaged, chunks);
            // BouncyCastle gives a block of zeros for a damaged last block; AESCipher leaves it out
            byte[] bouncyCastle = runBouncyCastle(false, key, iv, damaged, chunks);
            String description = damaged.length + " bytes in chunks " + Arrays.toString(chunks);
            assertThat(bouncyCastle.length - decrypted.length).as(description).isIn(0, 16);
            assertThat(Arrays.copyOf(bouncyCastle, decrypted.length)).as(description).isEqualTo(decrypted);
            assertThat(Arrays.copyOfRange(bouncyCastle, decrypted.length, bouncyCastle.length)).as(description)
                    .isEqualTo(new byte[bouncyCastle.length - decrypted.length]);
        }
    }

    @Test
    void validLastBlockIsKeptWhenTheDataIsNotComplete() {
        byte[] key = bytes(16);
        AESCipher encryption = AESCipher.forEncryption(key);
        byte[] encrypted = run(encryption, bytes(20), new int[] {20});
        // 32 bytes of ciphertext and 5 bytes of a damaged block after it
        byte[] damaged = Arrays.copyOf(encrypted, encrypted.length + 5);

        byte[] decrypted = run(AESCipher.forDecryption(key, encryption.getIV()), damaged, new int[] {damaged.length});

        assertThat(decrypted).hasSize(32);
    }

    private static byte[] run(AESCipher cipher, byte[] data, int[] chunks) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int offset = 0;
        for (int chunk : chunks) {
            byte[] part = cipher.update(data, offset, chunk);
            if (part != null) {
                out.writeBytes(part);
            }
            offset += chunk;
        }
        out.writeBytes(cipher.doFinal());
        return out.toByteArray();
    }

    /**
     * The BouncyCastle implementation that {@link AESCipher} had before.
     */
    private static byte[] runBouncyCastle(boolean forEncryption, byte[] key, byte[] iv, byte[] data, int[] chunks) {
        PaddedBufferedBlockCipher cipher = new PaddedBufferedBlockCipher(CBCBlockCipher.newInstance(
                AESEngine.newInstance()));
        cipher.init(forEncryption, new ParametersWithIV(new KeyParameter(key), iv));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int offset = 0;
        for (int chunk : chunks) {
            int size = cipher.getUpdateOutputSize(chunk);
            byte[] part = size > 0 ? new byte[size] : null;
            cipher.processBytes(data, offset, chunk, part, 0);
            if (part != null) {
                out.writeBytes(part);
            }
            offset += chunk;
        }
        byte[] last = new byte[cipher.getOutputSize(0)];
        try {
            int n = cipher.doFinal(last, 0);
            out.write(last, 0, n);
        } catch (Exception _) {
            out.writeBytes(last);
        }
        return out.toByteArray();
    }

    /**
     * An initialization vector, from a secure random generator as in OpenPDF.
     */
    private static byte[] iv() {
        byte[] iv = new byte[16];
        SECURE_RANDOM.nextBytes(iv);
        return iv;
    }

    private static byte[] bytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    /**
     * Splits a length into random chunks, some of them empty.
     */
    private static int[] chunks(int length) {
        int[] chunks = new int[RANDOM.nextInt(1, 6)];
        int left = length;
        for (int k = 0; k < chunks.length - 1; k++) {
            chunks[k] = left == 0 ? 0 : RANDOM.nextInt(left + 1);
            left -= chunks[k];
        }
        chunks[chunks.length - 1] = left;
        return chunks;
    }
}
