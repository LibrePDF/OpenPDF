/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.PathIterator;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

class TrueTypeTablesTest {

    private static final String FONT = "font-fallback/LiberationSans-Regular.ttf";
    private static final String TEXT = "Hamburgefonts";
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);

    @Test
    void completesTheSubsetThatOpenPdfEmbedsSoThatJavaLoadsIt() throws Exception {
        byte[] subset = embeddedSubset();
        assertThat(tags(subset)).doesNotContain("name", "cmap");
        assertThatThrownBy(() -> Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(subset)))
                .isInstanceOf(FontFormatException.class);

        byte[] complete = TrueTypeTables.complete(subset, "/ABCDEF+LiberationSans", true);

        assertThat(tags(complete)).contains("name", "cmap");
        Font font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(complete));
        assertThat(font.getFontName()).isEqualTo("LiberationSans");
    }

    @Test
    void completesTheSubsetOfASimpleFontWithoutAddingACmap() throws Exception {
        byte[] subset = embeddedSubset(BaseFont.CP1252);
        assertThat(tags(subset)).contains("cmap").doesNotContain("name");

        byte[] complete = TrueTypeTables.complete(subset, "/ABCDEF+LiberationSans", false);

        assertThat(tags(complete)).contains("name");
        assertThat(table(complete, "cmap")).isEqualTo(table(subset, "cmap"));
        Font font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(complete)).deriveFont(100f);
        Font source = sourceFont().deriveFont(100f);
        assertThat(outline(font, font.createGlyphVector(CONTEXT, "H").getGlyphCode(0)))
                .isEqualTo(outline(source, source.createGlyphVector(CONTEXT, "H").getGlyphCode(0)));
    }

    @Test
    void drawsTheGlyphsOfTheSubsetByTheirIndex() throws Exception {
        Font source = sourceFont().deriveFont(100f);
        Font completed = Font.createFont(Font.TRUETYPE_FONT,
                new ByteArrayInputStream(TrueTypeTables.complete(embeddedSubset(), "F1", true))).deriveFont(100f);

        int[] glyphs = source.createGlyphVector(CONTEXT, TEXT).getGlyphCodes(0, TEXT.length(), null);
        for (int glyph : glyphs) {
            assertThat(outline(completed, glyph)).isEqualTo(outline(source, glyph));
        }
    }

    @Test
    void writesAFontProgramWithAValidTableDirectory() throws Exception {
        byte[] complete = TrueTypeTables.complete(embeddedSubset(), null, true);

        int count = readShort(complete, 4);
        int entrySelector = 31 - Integer.numberOfLeadingZeros(count);
        assertThat(readShort(complete, 6)).isEqualTo((1 << entrySelector) * 16);
        assertThat(readShort(complete, 8)).isEqualTo(entrySelector);
        assertThat(readShort(complete, 10)).isEqualTo(count * 16 - (1 << entrySelector) * 16);
        List<String> tags = tags(complete);
        assertThat(tags).isSorted();
        for (int i = 0; i < count; i++) {
            int record = 12 + i * 16;
            int offset = readInt(complete, record + 8);
            int length = readInt(complete, record + 12);
            assertThat(offset % 4).isZero();
            if (!tags.get(i).equals("head")) {
                assertThat(readInt(complete, record + 4)).isEqualTo(checksum(complete, offset, length));
            }
        }
        assertThat(checksum(complete, 0, complete.length)).isEqualTo(0xB1B0AFBA);
    }

    @Test
    void leavesAProgramWithTheTablesAsItIs() throws Exception {
        byte[] program = sourceBytes();

        assertThat(TrueTypeTables.complete(program, "F1", true)).isSameAs(program);
        assertThat(TrueTypeTables.complete(program, "F1", false)).isSameAs(program);
    }

    @Test
    void leavesAProgramWithoutCmapAsItIsUnlessAnEmptyOneIsAsked() throws Exception {
        byte[] subset = embeddedSubset();

        assertThat(TrueTypeTables.complete(subset, "F1", false)).isSameAs(subset);
    }

    @Test
    void leavesBytesThatAreNotAFontProgramAsTheyAre() throws Exception {
        byte[] subset = embeddedSubset();
        byte[] truncated = Arrays.copyOf(subset, 40);
        byte[] tableOutside = subset.clone();
        writeInt(tableOutside, 12 + 12, subset.length);
        byte[] noTables = Arrays.copyOf(subset, 12);
        writeShort(noTables, 4, 0);
        byte[] text = "%!PS-AdobeFont-1.0".getBytes(StandardCharsets.US_ASCII);

        assertThat(TrueTypeTables.complete(null, "F1", true)).isNull();
        for (byte[] bytes : List.of(new byte[0], text, truncated, tableOutside, noTables)) {
            assertThat(TrueTypeTables.complete(bytes, "F1", true)).isSameAs(bytes);
        }
    }

    @Test
    void makesAPostScriptNameOutOfTheFontName() {
        assertThat(TrueTypeTables.postScriptName("/ABCDEF+LiberationSans")).isEqualTo("LiberationSans");
        assertThat(TrueTypeTables.postScriptName("Liberation Sans (Bold)")).isEqualTo("LiberationSansBold");
        assertThat(TrueTypeTables.postScriptName("AB+Font")).isEqualTo("AB+Font");
        assertThat(TrueTypeTables.postScriptName("x".repeat(100))).hasSize(63);
        assertThat(TrueTypeTables.postScriptName("/ABCDEF+é")).isEqualTo("Embedded");
        assertThat(TrueTypeTables.postScriptName(null)).isEqualTo("Embedded");
    }

    private static List<Float> outline(Font font, int glyph) {
        Shape shape = font.createGlyphVector(CONTEXT, new int[] {glyph}).getOutline();
        List<Float> points = new ArrayList<>();
        float[] coordinates = new float[6];
        for (PathIterator path = shape.getPathIterator(null); !path.isDone(); path.next()) {
            points.add((float) path.currentSegment(coordinates));
            for (float coordinate : coordinates) {
                points.add(coordinate);
            }
        }
        return points;
    }

    private static byte[] embeddedSubset() throws Exception {
        return embeddedSubset(BaseFont.IDENTITY_H);
    }

    private static byte[] embeddedSubset(String encoding) throws Exception {
        URL url = TrueTypeTablesTest.class.getClassLoader().getResource(FONT);
        assertThat(url).isNotNull();
        BaseFont font = BaseFont.createFont(url.toString(), encoding, BaseFont.EMBEDDED);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(new Rectangle(200, 100));
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        PdfContentByte content = writer.getDirectContent();
        content.beginText();
        content.setFontAndSize(font, 12);
        content.setTextMatrix(10, 50);
        content.showText(TEXT);
        content.endText();
        document.close();

        PdfReader reader = new PdfReader(out.toByteArray());
        try {
            for (int i = 1; i < reader.getXrefSize(); i++) {
                PdfObject object = reader.getPdfObject(i);
                if (object instanceof PdfDictionary dictionary
                        && PdfName.FONTDESCRIPTOR.equals(dictionary.getAsName(PdfName.TYPE))
                        && PdfReader.getPdfObject(dictionary.get(PdfName.FONTFILE2)) instanceof PRStream stream) {
                    return PdfReader.getStreamBytes(stream);
                }
            }
        } finally {
            reader.close();
        }
        throw new AssertionError("no embedded TrueType program");
    }

    private static byte[] sourceBytes() throws Exception {
        try (InputStream in = TrueTypeTablesTest.class.getClassLoader().getResourceAsStream(FONT)) {
            assertThat(in).isNotNull();
            return in.readAllBytes();
        }
    }

    private static Font sourceFont() throws Exception {
        return Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(sourceBytes()));
    }

    private static List<String> tags(byte[] program) {
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < readShort(program, 4); i++) {
            tags.add(new String(program, 12 + i * 16, 4, StandardCharsets.US_ASCII));
        }
        return tags;
    }

    private static byte[] table(byte[] program, String tag) {
        for (int i = 0; i < readShort(program, 4); i++) {
            int record = 12 + i * 16;
            if (new String(program, record, 4, StandardCharsets.US_ASCII).equals(tag)) {
                int offset = readInt(program, record + 8);
                return Arrays.copyOfRange(program, offset, offset + readInt(program, record + 12));
            }
        }
        return null;
    }

    private static int checksum(byte[] data, int offset, int length) {
        int sum = 0;
        for (int i = 0; i < length; i += 4) {
            int word = 0;
            for (int j = 0; j < 4; j++) {
                word = (word << 8) | (i + j < length ? data[offset + i + j] & 0xff : 0);
            }
            sum += word;
        }
        return sum;
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xff) << 24) | ((data[offset + 1] & 0xff) << 16)
                | ((data[offset + 2] & 0xff) << 8) | (data[offset + 3] & 0xff);
    }

    private static int readShort(byte[] data, int offset) {
        return ((data[offset] & 0xff) << 8) | (data[offset + 1] & 0xff);
    }

    private static void writeInt(byte[] data, int offset, int value) {
        data[offset] = (byte) (value >>> 24);
        data[offset + 1] = (byte) (value >>> 16);
        data[offset + 2] = (byte) (value >>> 8);
        data[offset + 3] = (byte) value;
    }

    private static void writeShort(byte[] data, int offset, int value) {
        data[offset] = (byte) (value >>> 8);
        data[offset + 1] = (byte) value;
    }
}
