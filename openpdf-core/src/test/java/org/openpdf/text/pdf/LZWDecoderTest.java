package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Data is encoded here as ISO 32000-2, 7.4.4 describes, and must be the same after it was decoded.
 */
class LZWDecoderTest {

    private static final int CLEAR_TABLE = 256;
    private static final int END_OF_DATA = 257;

    @ParameterizedTest(name = "/EarlyChange {0}, {1} bytes")
    @CsvSource({"0, 100", "0, 1000", "0, 3000", "0, 60000", "1, 100", "1, 1000", "1, 3000", "1, 60000"})
    void decodesContentWithEarlyChange(int earlyChange, int length) throws IOException {
        byte[] content = content(length);

        byte[] pdf = pdf("/EarlyChange " + earlyChange, new Encoder(earlyChange, true).encode(content));

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getPageContent(1)).isEqualTo(content);
        }
    }

    @ParameterizedTest(name = "/EarlyChange {0}")
    @CsvSource({"0", "1"})
    void keepsFullTableUntilClearTableCode(int earlyChange) throws IOException {
        byte[] content = content(60000);

        byte[] pdf = pdf("/EarlyChange " + earlyChange, new Encoder(earlyChange, false).encode(content));

        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getPageContent(1)).isEqualTo(content);
        }
    }

    private static byte[] content(int length) {
        Random random = new Random(length);
        byte[] content = new byte[length];
        for (int i = 0; i < length; i++) {
            content[i] = (byte) ('a' + random.nextInt(20));
        }
        return content;
    }

    private static byte[] pdf(String decodeParms, byte[] stream) throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        String[] objects = {
                "<</Type/Catalog/Pages 2 0 R>>",
                "<</Type/Pages/Kids[3 0 R]/Count 1>>",
                "<</Type/Page/Parent 2 0 R/MediaBox[0 0 99 99]/Contents 4 0 R>>",
                "<</Length " + stream.length + "/Filter/LZWDecode/DecodeParms<<" + decodeParms + ">>>>stream\n"
        };
        int[] offsets = new int[objects.length];
        write(pdf, "%PDF-1.7\n");
        for (int i = 0; i < objects.length; i++) {
            offsets[i] = pdf.size();
            write(pdf, (i + 1) + " 0 obj" + objects[i]);
            if (i == objects.length - 1) {
                pdf.write(stream);
                write(pdf, "\nendstream");
            }
            write(pdf, "\nendobj\n");
        }
        int xref = pdf.size();
        write(pdf, "xref\n0 5\n0000000000 65535 f \n");
        for (int offset : offsets) {
            write(pdf, String.format("%010d 00000 n \n", offset));
        }
        write(pdf, "trailer<</Size 5/Root 1 0 R>>\nstartxref\n" + xref + "\n%%EOF\n");
        return pdf.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static class Encoder {

        private final int earlyChange;
        private final boolean clearFullTable;
        private final Map<String, Integer> table = new HashMap<>();
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int nextCode;
        private int codeLength;
        private int buffer;
        private int bufferedBits;

        Encoder(int earlyChange, boolean clearFullTable) {
            this.earlyChange = earlyChange;
            this.clearFullTable = clearFullTable;
            clearTable();
        }

        private void clearTable() {
            table.clear();
            for (int i = 0; i < 256; i++) {
                table.put(String.valueOf((char) i), i);
            }
            nextCode = 258;
            codeLength = 9;
        }

        private void writeCode(int code) {
            buffer = buffer << codeLength | code;
            bufferedBits += codeLength;
            while (bufferedBits >= 8) {
                bufferedBits -= 8;
                out.write(buffer >> bufferedBits);
            }
        }

        private void addToTable(String string) {
            if (nextCode < 4096) {
                table.put(string, nextCode++);
                if (codeLength < 12 && nextCode + earlyChange > 1 << codeLength) {
                    codeLength++;
                }
            }
        }

        byte[] encode(byte[] data) {
            writeCode(CLEAR_TABLE);
            String string = "";
            for (byte b : data) {
                String next = string + (char) (b & 0xff);
                if (table.containsKey(next)) {
                    string = next;
                    continue;
                }
                writeCode(table.get(string));
                addToTable(next);
                if (clearFullTable && nextCode + earlyChange == 4096) {
                    writeCode(CLEAR_TABLE);
                    clearTable();
                }
                string = next.substring(next.length() - 1);
            }
            writeCode(table.get(string));
            addToTable("");
            writeCode(END_OF_DATA);
            out.write(buffer << 8 - bufferedBits);
            return out.toByteArray();
        }
    }
}
