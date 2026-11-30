package org.openpdf.text.pdf.crypto;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AESCipherTest {

    private static final HexFormat HEX = HexFormat.of();

    /**
     * The first block of the CBC examples in NIST SP 800-38A, appendix F.2.
     */
    private static final byte[] IV = HEX.parseHex("000102030405060708090a0b0c0d0e0f");
    private static final byte[] PLAINTEXT = HEX.parseHex("6bc1bee22e409f96e93d7e117393172a");

    private static byte[] run(AESCipher cipher, byte[] data, int chunk) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int off = 0; off < data.length; off += chunk) {
            byte[] part = cipher.update(data, off, Math.min(chunk, data.length - off));
            if (part != null) {
                out.writeBytes(part);
            }
        }
        out.writeBytes(cipher.doFinal());
        return out.toByteArray();
    }

    @Test
    void encryptsNistVectorWithAes128() {
        byte[] key = HEX.parseHex("2b7e151628aed2a6abf7158809cf4f3c");
        byte[] encrypted = run(new AESCipher(true, key, IV), PLAINTEXT, 16);
        // one block of data and one block of padding
        assertThat(encrypted).hasSize(32);
        assertThat(HEX.formatHex(encrypted, 0, 16)).isEqualTo("7649abac8119b246cee98e9b12e9197d");
    }

    @Test
    void encryptsNistVectorWithAes256() {
        byte[] key = HEX.parseHex("603deb1015ca71be2b73aef0857d77811f352c073b6108d72d9810a30914dff4");
        byte[] encrypted = run(new AESCipher(true, key, IV), PLAINTEXT, 16);
        assertThat(encrypted).hasSize(32);
        assertThat(HEX.formatHex(encrypted, 0, 16)).isEqualTo("f58c4c04d6e5f1ba779eabfb5f7bfbd6");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 15, 16, 17, 100})
    void decryptsWhatItEncrypted(int length) {
        byte[] key = HEX.parseHex("603deb1015ca71be2b73aef0857d77811f352c073b6108d72d9810a30914dff4");
        byte[] data = "0123456789".repeat(10).substring(0, length).getBytes(US_ASCII);

        byte[] encrypted = run(new AESCipher(true, key, IV), data, 7);
        assertThat(encrypted).hasSize((length / 16 + 1) * 16);
        assertThat(run(new AESCipher(false, key, IV), encrypted, 5)).isEqualTo(data);
    }

    @Test
    void updateReturnsNullWhenNoOutputIsAvailable() {
        AESCipher cipher = new AESCipher(true, new byte[16], IV);
        assertThat(cipher.update(PLAINTEXT, 0, 3)).isNull();
    }

    @Test
    void decryptingDataWithBrokenPaddingDoesNotThrow() {
        byte[] key = new byte[16];
        // 16 bytes of zeros do not decrypt to a valid padding with this key
        AESCipher cipher = new AESCipher(false, key, IV);
        assertThat(cipher.update(new byte[16], 0, 16)).isNull();
        assertThat(cipher.doFinal()).isEmpty();
    }

    @Test
    void decryptingAnIncompleteBlockDoesNotThrow() {
        AESCipher cipher = new AESCipher(false, new byte[16], IV);
        cipher.update(new byte[5], 0, 5);
        assertThat(cipher.doFinal()).isEmpty();
    }

    @Test
    void rejectsKeyOfWrongLength() {
        assertThatThrownBy(() -> new AESCipher(true, new byte[5], IV)).isInstanceOf(IllegalArgumentException.class);
    }
}
