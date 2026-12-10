/**
 * Copyright (c) 2005-2006, www.fontbox.org All rights reserved.
 * <p>
 * Redistribution and use in source and binary forms, with or without modification, are permitted provided that the
 * following conditions are met:
 * <p>
 * 1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following
 * disclaimer. 2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and
 * the following disclaimer in the documentation and/or other materials provided with the distribution. 3. Neither the
 * name of fontbox; nor the names of its contributors may be used to endorse or promote products derived from this
 * software without specific prior written permission.
 * <p>
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES,
 * INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED.  IN NO EVENT SHALL THE REGENTS OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS
 * OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 * <p>
 * http://www.fontbox.org
 */
package org.openpdf.text.pdf.fonts.cmaps;

import org.openpdf.text.error_messages.MessageLocalization;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * This will parser a CMap stream.
 *
 * @author <a href="mailto:ben@benlitchfield.com">Ben Litchfield</a>
 * @version $Revision: 4065 $
 * @since 2.1.4
 */
public class CMapParser {

    private static final String BEGIN_CODESPACE_RANGE = "begincodespacerange";
    private static final String BEGIN_BASE_FONT_CHAR = "beginbfchar";
    private static final String BEGIN_BASE_FONT_RANGE = "beginbfrange";

    private static final String MARK_END_OF_DICTIONARY = ">>";
    private static final String MARK_END_OF_ARRAY = "]";

    /**
     * The deepest nesting of arrays and dictionaries that is parsed.
     */
    private static final int MAX_NESTING_DEPTH = 256;

    /**
     * The most bytes that the mappings of the ranges of one CMap add up to: the length of the text that a code is
     * mapped to, for every code of every range. A range describes up to 65 536 mappings in a few bytes, each with
     * a text of any length, so the size of the CMap does not limit them. The mappings of ranges are no longer
     * read once the limit is reached, and the mappings that were read are kept.
     * <p>
     * A CMap that maps every two byte code to two characters needs 262 144 bytes, which is a sixteenth of the
     * limit. A CMap has to map the same codes again and again, or map thousands of codes to texts of hundreds of
     * characters, to reach it.
     */
    private static final int MAX_RANGE_MAPPING_BYTES = 4 * 1024 * 1024;

    private byte[] tokenParserByteBuffer = new byte[512];
    private int nestingDepth;

    /**
     * Creates a new instance of CMapParser.
     */
    public CMapParser() {
    }

    /**
     * A simple class to test parsing of cmap files.
     *
     * @param args Some command line arguments.
     * @throws Exception If there is an error parsing the file.
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("usage: java org.pdfbox.cmapparser.CMapParser <CMAP File>");
            System.exit(-1);
        }
        CMapParser parser = new CMapParser();
        CMap result = parser.parse(new FileInputStream(args[0]));
        System.out.println("Result:" + result);
    }

    /**
     * This will parse the stream and create a cmap object.
     *
     * @param input The CMAP stream to parse.
     * @return The parsed stream as a java object.
     * @throws IOException If there is an error parsing the stream.
     */
    public CMap parse(InputStream input) throws IOException {
        PushbackInputStream cmapStream = new PushbackInputStream(input);
        CMap result = new CMap();
        Object previousToken = null;
        Object token = null;
        long rangeMappingBytes = 0;
        while ((token = parseNextToken(cmapStream)) != null) {
            if (token instanceof Operator op) {
                switch (op.op) {
                    case BEGIN_CODESPACE_RANGE -> {
                        Number cosCount = (Number) previousToken;
                        for (int j = 0; j < cosCount.intValue(); j++) {
                            byte[] startRange = (byte[]) parseRequiredToken(cmapStream);
                            byte[] endRange = (byte[]) parseRequiredToken(cmapStream);
                            CodespaceRange range = new CodespaceRange();
                            range.setStart(startRange);
                            range.setEnd(endRange);
                            result.addCodespaceRange(range);
                        }
                    }
                    case BEGIN_BASE_FONT_CHAR -> {
                        Number cosCount = (Number) previousToken;
                        for (int j = 0; j < cosCount.intValue(); j++) {
                            byte[] inputCode = (byte[]) parseRequiredToken(cmapStream);
                            Object nextToken = parseRequiredToken(cmapStream);
                            switch (nextToken) {
                                case byte[] bytes -> result.addMapping(inputCode, createStringFromBytes(bytes));
                                case LiteralName literalName -> result.addMapping(inputCode, literalName.name);
                                case null, default -> throw new IOException(MessageLocalization.getComposedMessage(
                                        "error.parsing.cmap.beginbfchar.expected.cosstring.or.cosname.and.not.1",
                                        nextToken));
                            }
                        }
                    }
                    case BEGIN_BASE_FONT_RANGE -> {
                        Number cosCount = (Number) previousToken;

                        for (int j = 0; j < cosCount.intValue(); j++) {
                            byte[] startCode = (byte[]) parseRequiredToken(cmapStream);
                            byte[] endCode = (byte[]) parseRequiredToken(cmapStream);
                            Object nextToken = parseRequiredToken(cmapStream);
                            List array = null;
                            byte[] tokenBytes = null;
                            if (nextToken instanceof List) {
                                array = (List) nextToken;
                                tokenBytes = (byte[]) array.get(0);
                            } else {
                                tokenBytes = (byte[]) nextToken;
                            }

                            String value = null;

                            int arrayIndex = 0;
                            boolean done = false;
                            while (!done) {
                                if (compare(startCode, endCode) >= 0) {
                                    done = true;
                                }
                                rangeMappingBytes += Math.max(1, tokenBytes.length);
                                if (rangeMappingBytes > MAX_RANGE_MAPPING_BYTES) {
                                    // The rest of this range and the ranges after it are left out.
                                    break;
                                }
                                value = createStringFromBytes(tokenBytes);
                                result.addMapping(startCode, value);
                                increment(startCode);

                                if (array == null) {
                                    increment(tokenBytes);
                                } else {
                                    arrayIndex++;
                                    if (arrayIndex < array.size()) {
                                        tokenBytes = (byte[]) array.get(arrayIndex);
                                    }
                                }
                            }
                        }
                    }
                }
            }
            previousToken = token;
        }
        return result;
    }

    /**
     * Reads the next token of an entry that the CMap announced.
     *
     * @throws IOException if the input ends before the entry does
     */
    private Object parseRequiredToken(PushbackInputStream is) throws IOException {
        Object token = parseNextToken(is);
        if (token == null) {
            throw new IOException(MessageLocalization.getComposedMessage("unexpected.end.of.file"));
        }
        return token;
    }

    private void enterNestedToken() throws IOException {
        if (nestingDepth >= MAX_NESTING_DEPTH) {
            throw new IOException(MessageLocalization.getComposedMessage("cmap.nesting.too.deep"));
        }
        ++nestingDepth;
    }

    private List<Object> parseArray(PushbackInputStream is) throws IOException {
        enterNestedToken();
        try {
            List<Object> list = new ArrayList<>();
            Object nextToken = parseRequiredToken(is);
            while (nextToken != MARK_END_OF_ARRAY) {
                list.add(nextToken);
                nextToken = parseRequiredToken(is);
            }
            return list;
        } finally {
            --nestingDepth;
        }
    }

    private Map<String, Object> parseDictionary(PushbackInputStream is) throws IOException {
        enterNestedToken();
        try {
            Map<String, Object> result = new HashMap<>();
            Object key = parseNextToken(is);
            while (key instanceof LiteralName && key != MARK_END_OF_DICTIONARY) {
                Object value = parseNextToken(is);
                result.put(((LiteralName) key).name, value);
                key = parseNextToken(is);
            }
            return result;
        } finally {
            --nestingDepth;
        }
    }

    /**
     * Makes room for one more byte of a hexadecimal string.
     */
    private void ensureTokenBufferCapacity(int index) {
        if (index >= tokenParserByteBuffer.length) {
            byte[] larger = new byte[tokenParserByteBuffer.length * 2];
            System.arraycopy(tokenParserByteBuffer, 0, larger, 0, tokenParserByteBuffer.length);
            tokenParserByteBuffer = larger;
        }
    }

    private Object parseNextToken(PushbackInputStream is) throws IOException {
        Object retval = null;
        int nextByte = is.read();
        //skip whitespace
        while (nextByte == 0x09 || nextByte == 0x20 || nextByte == 0x0D || nextByte == 0x0A) {
            nextByte = is.read();
        }
        switch (nextByte) {
            case '%' -> {
                //header operations, for now return the entire line
                //may need to smarter in the future
                StringBuffer buffer = new StringBuffer();
                buffer.append((char) nextByte);
                readUntilEndOfLine(is, buffer);
                retval = buffer.toString();
            }
            case '(' -> {
                StringBuilder buffer = new StringBuilder();
                int stringByte = is.read();

                while (stringByte != -1 && stringByte != ')') {
                    buffer.append((char) stringByte);
                    stringByte = is.read();
                }
                retval = buffer.toString();
            }
            case '>' -> {
                int secondCloseBrace = is.read();
                if (secondCloseBrace == '>') {
                    retval = MARK_END_OF_DICTIONARY;
                } else {
                    throw new IOException(
                            MessageLocalization.getComposedMessage("error.expected.the.end.of.a.dictionary"));
                }
            }
            case ']' -> {
                retval = MARK_END_OF_ARRAY;
            }
            case '[' -> {
                retval = parseArray(is);
            }
            case '<' -> {
                int theNextByte = is.read();
                if (theNextByte == '<') {
                    //we are reading a dictionary
                    retval = parseDictionary(is);
                } else {

                    int multiplyer = 16;
                    int bufferIndex = -1;
                    while (theNextByte != -1 && theNextByte != '>') {
                        int intValue = 0;
                        if (theNextByte == ' ' || theNextByte == '\t' || theNextByte == '\n' || theNextByte == '\r'
                                || theNextByte == '\f') {
                            theNextByte = is.read();
                            continue;
                        } else if (theNextByte >= '0' && theNextByte <= '9') {
                            intValue = theNextByte - '0';
                        } else if (theNextByte >= 'A' && theNextByte <= 'F') {
                            intValue = 10 + theNextByte - 'A';
                        } else if (theNextByte >= 'a' && theNextByte <= 'f') {
                            intValue = 10 + theNextByte - 'a';
                        } else {
                            throw new IOException(MessageLocalization.getComposedMessage(
                                    "error.expected.hex.character.and.not.char.thenextbyte.1", theNextByte));
                        }
                        intValue *= multiplyer;
                        if (multiplyer == 16) {
                            bufferIndex++;
                            ensureTokenBufferCapacity(bufferIndex);
                            tokenParserByteBuffer[bufferIndex] = 0;
                            multiplyer = 1;
                        } else {
                            multiplyer = 16;
                        }
                        tokenParserByteBuffer[bufferIndex] += (byte) intValue;
                        theNextByte = is.read();
                    }
                    byte[] finalResult = new byte[bufferIndex + 1];
                    System.arraycopy(tokenParserByteBuffer, 0, finalResult, 0, bufferIndex + 1);
                    retval = finalResult;
                }
            }
            case '/' -> {
                StringBuilder buffer = new StringBuilder();
                int stringByte = is.read();

                while (!isWhitespaceOrEOF(stringByte)) {
                    buffer.append((char) stringByte);
                    stringByte = is.read();
                }
                retval = new LiteralName(buffer.toString());
            }
            case -1 -> {
                //EOF return null;
            }
            case '0', '1', '2', '3', '4', '5', '6', '7', '8', '9' -> {
                StringBuilder buffer = new StringBuilder();
                buffer.append((char) nextByte);
                nextByte = is.read();

                while (!isWhitespaceOrEOF(nextByte) &&
                        (Character.isDigit((char) nextByte) ||
                                nextByte == '.')) {
                    buffer.append((char) nextByte);
                    nextByte = is.read();
                }
                is.unread(nextByte);
                String value = buffer.toString();
                if (value.indexOf('.') >= 0) {
                    retval = Double.valueOf(value);
                } else {
                    retval = Integer.valueOf(buffer.toString());
                }
            }
            default -> {
                StringBuilder buffer = new StringBuilder();
                buffer.append((char) nextByte);
                nextByte = is.read();

                while (!isWhitespaceOrEOF(nextByte)) {
                    buffer.append((char) nextByte);
                    nextByte = is.read();
                }
                retval = new Operator(buffer.toString());

            }
        }
        return retval;
    }

    private void readUntilEndOfLine(InputStream is, StringBuffer buf) throws IOException {
        int nextByte = is.read();
        while (nextByte != -1 && nextByte != 0x0D && nextByte != 0x0A) {
            buf.append((char) nextByte);
            nextByte = is.read();
        }
    }

    private boolean isWhitespaceOrEOF(int aByte) {
        return aByte == -1 || aByte == 0x20 || aByte == 0x0D || aByte == 0x0A;
    }

    private void increment(byte[] data) {
        increment(data, data.length - 1);
    }

    private void increment(byte[] data, int position) {
        if (position > 0 && (data[position] + 256) % 256 == 255) {
            data[position] = 0;
            increment(data, position - 1);
        } else {
            data[position] = (byte) (data[position] + 1);
        }
    }

    private String createStringFromBytes(byte[] bytes) throws IOException {
        String retval = null;
        if (bytes.length == 1) {
            retval = new String(bytes);
        } else {
            retval = new String(bytes, StandardCharsets.UTF_16BE);
        }
        return retval;
    }

    private int compare(byte[] first, byte[] second) {
        int retval = 1;
        boolean done = false;
        for (int i = 0; i < first.length && !done; i++) {
            if (first[i] == second[i]) {
                //move to next position
            } else if (((first[i] + 256) % 256) < ((second[i] + 256) % 256)) {
                done = true;
                retval = -1;
            } else {
                done = true;
                retval = 1;
            }
        }
        return retval;
    }

    /**
     * Internal class.
     */
    private class LiteralName {

        private String name;

        private LiteralName(String theName) {
            name = theName;
        }
    }

    /**
     * Internal class.
     */
    private class Operator {

        private String op;

        private Operator(String theOp) {
            op = theOp;
        }
    }
}
