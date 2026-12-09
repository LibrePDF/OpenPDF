package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A stream that {@link OutputStreamEncryption} encrypts with AES starts with its initialization vector, unencrypted,
 * and is decrypted by {@link StandardDecryption}. Every stream gets its own random vector, also when the key is the same,
 * as it is for all streams of a document with AES-256.
 */
class OutputStreamEncryptionTest {

    private static final int AES_128 = 4;
    private static final int AES_256 = 6;

    private static final byte[] DATA = "BT /F1 12 Tf 72 712 Td (Hello) Tj ET".getBytes(StandardCharsets.ISO_8859_1);

    @ParameterizedTest
    @ValueSource(ints = {AES_128, AES_256})
    void everyStreamHasItsOwnInitializationVector(int revision) throws IOException {
        byte[] key = key(revision);

        byte[] first = encrypt(key, revision);
        byte[] second = encrypt(key, revision);

        assertThat(Arrays.copyOf(first, 16)).isNotEqualTo(Arrays.copyOf(second, 16));
    }

    @ParameterizedTest
    @ValueSource(ints = {AES_128, AES_256})
    void encryptedStreamIsDecrypted(int revision) throws IOException {
        byte[] key = key(revision);
        byte[] encrypted = encrypt(key, revision);

        StandardDecryption decryption = new StandardDecryption(key, 0, key.length, revision);
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        // in two parts, so that the initialization vector is split
        plain.writeBytes(orEmpty(decryption.update(encrypted, 0, 7)));
        plain.writeBytes(orEmpty(decryption.update(encrypted, 7, encrypted.length - 7)));
        plain.writeBytes(orEmpty(decryption.finish()));

        assertThat(encrypted).hasSize(16 + 48);
        assertThat(plain.toByteArray()).isEqualTo(DATA);
    }

    private static byte[] key(int revision) {
        byte[] key = new byte[revision == AES_256 ? 32 : 16];
        new SecureRandom().nextBytes(key);
        return key;
    }

    private static byte[] encrypt(byte[] key, int revision) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OutputStreamEncryption encryption = new OutputStreamEncryption(out, key, revision);
        encryption.write(DATA);
        encryption.finish();
        return out.toByteArray();
    }

    private static byte[] orEmpty(byte[] bytes) {
        return bytes == null ? new byte[0] : bytes;
    }
}
