/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Adds the tables that {@link java.awt.Font#createFont} needs to a TrueType font program embedded in a PDF file.
 *
 * <p>A PDF file may embed a TrueType program without the tables that only matter outside the file (PDF 32000-1,
 * section 9.9). The subset of a {@code CIDFontType2} font usually has no {@code name} and no {@code cmap} table,
 * because the CIDs select the glyphs. Java refuses a font without a {@code name} table, and without a {@code cmap}
 * table it does not draw glyphs by their index correctly. This class adds a {@code name} table and, if asked, an
 * empty {@code cmap} table, and leaves every other table as it is. A program without a {@code cmap} table is only
 * completed when the caller asks for the empty one, because such a font can only be drawn by glyph index.</p>
 */
final class TrueTypeTables {

    private static final int TRUETYPE_VERSION = 0x00010000;
    private static final int TRUE_VERSION = tag("true");
    private static final int OPENTYPE_VERSION = tag("OTTO");
    private static final int NAME = tag("name");
    private static final int CMAP = tag("cmap");
    private static final int HEAD = tag("head");
    private static final int HEADER_SIZE = 12;
    private static final int RECORD_SIZE = 16;
    private static final int MAX_TABLES = 1024;
    private static final int CHECKSUM_ADJUSTMENT_OFFSET = 8;
    private static final int CHECKSUM_MAGIC = 0xB1B0AFBA;
    private static final int MAX_NAME_LENGTH = 63;
    private static final String DEFAULT_NAME = "Embedded";

    /**
     * A {@code cmap} table with one format 4 subtable for platform 3, encoding 1, that maps no character.
     */
    private static final byte[] EMPTY_CMAP = {
            0, 0, 0, 1, 0, 3, 0, 1, 0, 0, 0, 12,
            0, 4, 0, 24, 0, 0, 0, 2, 0, 2, 0, 0, 0, 0,
            (byte) 0xff, (byte) 0xff, 0, 0, (byte) 0xff, (byte) 0xff, 0, 1, 0, 0};

    private TrueTypeTables() {
    }

    /**
     * A table of a font program: its tag and its bytes. A class rather than a record, because a record would compare
     * the bytes by reference.
     */
    private static final class Table {

        private final int tag;
        private final byte[] data;

        Table(int tag, byte[] data) {
            this.tag = tag;
            this.data = data;
        }

        int tag() {
            return tag;
        }

        byte[] data() {
            return data;
        }
    }

    /**
     * Adds the missing tables to a font program.
     *
     * @param program   the TrueType or OpenType font program
     * @param fontName  the name of the font, for a new {@code name} table; may be {@code null}
     * @param emptyCmap whether to add a {@code cmap} table that maps no character if the program has none
     * @return the font program with the tables added, or {@code program} itself if no table is missing, it has no
     * {@code cmap} table and {@code emptyCmap} is {@code false}, or it is not a font program that can be read
     */
    static byte[] complete(byte[] program, String fontName, boolean emptyCmap) {
        List<Table> tables = readTables(program);
        if (tables == null) {
            return program;
        }
        boolean hasName = false;
        boolean hasCmap = false;
        for (Table table : tables) {
            hasName |= table.tag() == NAME;
            hasCmap |= table.tag() == CMAP;
        }
        if (hasName && hasCmap || !hasCmap && !emptyCmap) {
            return program;
        }
        if (!hasName) {
            tables.add(new Table(NAME, nameTable(postScriptName(fontName))));
        }
        if (!hasCmap && emptyCmap) {
            tables.add(new Table(CMAP, EMPTY_CMAP.clone()));
        }
        return write(readInt(program, 0), tables);
    }

    private static List<Table> readTables(byte[] program) {
        if (program == null || program.length < HEADER_SIZE) {
            return null;
        }
        int version = readInt(program, 0);
        if (version != TRUETYPE_VERSION && version != TRUE_VERSION && version != OPENTYPE_VERSION) {
            return null;
        }
        int count = readShort(program, 4);
        if (count == 0 || count > MAX_TABLES || HEADER_SIZE + (long) count * RECORD_SIZE > program.length) {
            return null;
        }
        List<Table> tables = new ArrayList<>(count + 2);
        for (int i = 0; i < count; i++) {
            int entry = HEADER_SIZE + i * RECORD_SIZE;
            int tag = readInt(program, entry);
            long offset = Integer.toUnsignedLong(readInt(program, entry + 8));
            long length = Integer.toUnsignedLong(readInt(program, entry + 12));
            if (offset + length > program.length) {
                return null;
            }
            byte[] data = new byte[(int) length];
            System.arraycopy(program, (int) offset, data, 0, (int) length);
            tables.add(new Table(tag, data));
        }
        return tables;
    }

    private static byte[] write(int version, List<Table> tables) {
        tables.sort((a, b) -> Integer.compareUnsigned(a.tag(), b.tag()));
        int count = tables.size();
        int entrySelector = 31 - Integer.numberOfLeadingZeros(count);
        int searchRange = (1 << entrySelector) * RECORD_SIZE;
        long size = HEADER_SIZE + (long) count * RECORD_SIZE;
        for (Table table : tables) {
            size += padded(table.data().length);
        }
        byte[] font = new byte[Math.toIntExact(size)];
        writeInt(font, 0, version);
        writeShort(font, 4, count);
        writeShort(font, 6, searchRange);
        writeShort(font, 8, entrySelector);
        writeShort(font, 10, count * RECORD_SIZE - searchRange);
        int offset = HEADER_SIZE + count * RECORD_SIZE;
        int head = -1;
        for (int i = 0; i < count; i++) {
            Table table = tables.get(i);
            byte[] data = table.data();
            if (table.tag() == HEAD && data.length >= CHECKSUM_ADJUSTMENT_OFFSET + 4) {
                writeInt(data, CHECKSUM_ADJUSTMENT_OFFSET, 0);
                head = offset;
            }
            int entry = HEADER_SIZE + i * RECORD_SIZE;
            writeInt(font, entry, table.tag());
            writeInt(font, entry + 4, checksum(data, 0, data.length));
            writeInt(font, entry + 8, offset);
            writeInt(font, entry + 12, data.length);
            System.arraycopy(data, 0, font, offset, data.length);
            offset += padded(data.length);
        }
        if (head >= 0) {
            writeInt(font, head + CHECKSUM_ADJUSTMENT_OFFSET, CHECKSUM_MAGIC - checksum(font, 0, font.length));
        }
        return font;
    }

    /**
     * A {@code name} table in format 0 with the family, subfamily, full and PostScript names for platform 3.
     */
    private static byte[] nameTable(String name) {
        byte[] full = name.getBytes(StandardCharsets.UTF_16BE);
        byte[] style = "Regular".getBytes(StandardCharsets.UTF_16BE);
        int[] nameIds = {1, 2, 4, 6};
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        ByteArrayOutputStream table = new ByteArrayOutputStream();
        writeShort(table, 0);
        writeShort(table, nameIds.length);
        writeShort(table, 6 + nameIds.length * 12);
        for (int nameId : nameIds) {
            byte[] value = nameId == 2 ? style : full;
            writeShort(table, 3);
            writeShort(table, 1);
            writeShort(table, 0x409);
            writeShort(table, nameId);
            writeShort(table, value.length);
            writeShort(table, strings.size());
            strings.writeBytes(value);
        }
        table.writeBytes(strings.toByteArray());
        return table.toByteArray();
    }

    /**
     * Makes a PostScript name out of the name of a font: the subset prefix and the characters a PostScript name
     * cannot hold are left out.
     */
    static String postScriptName(String fontName) {
        if (fontName == null) {
            return DEFAULT_NAME;
        }
        String name = fontName.startsWith("/") ? fontName.substring(1) : fontName;
        int plus = name.indexOf('+');
        if (plus == 6) {
            name = name.substring(plus + 1);
        }
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < name.length() && result.length() < MAX_NAME_LENGTH; i++) {
            char c = name.charAt(i);
            if (c > ' ' && c < 0x7f && "[](){}<>/%".indexOf(c) < 0) {
                result.append(c);
            }
        }
        return result.isEmpty() ? DEFAULT_NAME : result.toString();
    }

    private static int checksum(byte[] data, int offset, int length) {
        int sum = 0;
        for (int i = 0; i < length; i += 4) {
            int word = 0;
            for (int j = 0; j < 4; j++) {
                int index = offset + i + j;
                word = (word << 8) | (i + j < length ? data[index] & 0xff : 0);
            }
            sum += word;
        }
        return sum;
    }

    private static int padded(int length) {
        return (length + 3) & ~3;
    }

    private static int tag(String tag) {
        return readInt(tag.getBytes(StandardCharsets.US_ASCII), 0);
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

    private static void writeShort(ByteArrayOutputStream out, int value) {
        out.write(value >>> 8);
        out.write(value);
    }
}
