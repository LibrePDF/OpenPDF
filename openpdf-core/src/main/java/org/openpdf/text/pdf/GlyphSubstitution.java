package org.openpdf.text.pdf;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Substitutes glyphs with the OpenType glyph substitution table (GSUB) of a TrueType or OpenType font, for example to
 * use ligatures or the composed forms of characters with marks.
 * <p>
 * This is a small implementation in plain Java. It applies the single, multiple and ligature substitutions and the
 * chained contextual substitutions of the features {@code ccmp}, {@code locl}, {@code rlig}, {@code liga},
 * {@code clig} and {@code calt}. It does not position glyphs, does not reorder glyphs and does not honour the lookup
 * flags; use {@link GlyphLayoutManager} for full OpenType layout. A table it cannot read leaves the glyphs unchanged.
 */
final class GlyphSubstitution {

    /** A glyph and the Unicode code point of the first character it stands for. */
    record Glyph(int code, int codePoint) {
    }

    /** An instance for a font without a usable glyph substitution table. */
    static final GlyphSubstitution NONE = new GlyphSubstitution(null);

    private static final Set<String> FEATURES = Set.of("ccmp", "locl", "rlig", "liga", "clig", "calt");

    private static final Map<Character.UnicodeScript, String> SCRIPT_TAGS = Map.ofEntries(
            Map.entry(Character.UnicodeScript.LATIN, "latn"),
            Map.entry(Character.UnicodeScript.GREEK, "grek"),
            Map.entry(Character.UnicodeScript.CYRILLIC, "cyrl"),
            Map.entry(Character.UnicodeScript.ARMENIAN, "armn"),
            Map.entry(Character.UnicodeScript.HEBREW, "hebr"),
            Map.entry(Character.UnicodeScript.ARABIC, "arab"),
            Map.entry(Character.UnicodeScript.THAI, "thai"),
            Map.entry(Character.UnicodeScript.LAO, "lao "),
            Map.entry(Character.UnicodeScript.GEORGIAN, "geor"),
            Map.entry(Character.UnicodeScript.HAN, "hani"),
            Map.entry(Character.UnicodeScript.HIRAGANA, "kana"),
            Map.entry(Character.UnicodeScript.KATAKANA, "kana"),
            Map.entry(Character.UnicodeScript.HANGUL, "hang"));

    /** Lookups nested deeper than this are not applied. */
    private static final int MAX_NESTING = 8;

    /** The number of lookup applications for one text before the substitution is given up. */
    private static final int MAX_OPERATIONS = 100_000;

    private static final int LOOKUP_SINGLE = 1;
    private static final int LOOKUP_MULTIPLE = 2;
    private static final int LOOKUP_LIGATURE = 4;
    private static final int LOOKUP_CHAINED_CONTEXT = 6;
    private static final int LOOKUP_EXTENSION = 7;

    private final ByteBuffer table;

    private GlyphSubstitution(ByteBuffer table) {
        this.table = table;
    }

    /**
     * Creates the glyph substitution of a font.
     *
     * @param gsub the GSUB table of the font, or {@code null} if the font has none
     * @return the glyph substitution, {@link #NONE} if the table is missing or not usable
     */
    static GlyphSubstitution of(byte[] gsub) {
        if (gsub == null || gsub.length < 10) {
            return NONE;
        }
        ByteBuffer buffer = ByteBuffer.wrap(gsub).asReadOnlyBuffer();
        if (buffer.getShort(0) != 1) {
            return NONE;
        }
        return new GlyphSubstitution(buffer);
    }

    /**
     * Returns whether the font has a glyph substitution table.
     *
     * @return {@code true} if glyphs can be substituted
     */
    boolean isEmpty() {
        return table == null;
    }

    /**
     * Substitutes the glyphs of a text.
     *
     * @param glyphs   the glyphs of the characters of the text, in logical order
     * @param language the language of the text, an OpenType language tag such as "THA" or "dflt" for the default
     * @return the substituted glyphs, the given glyphs if nothing was substituted or the table could not be read
     */
    List<Glyph> substitute(List<Glyph> glyphs, String language) {
        if (table == null || glyphs.isEmpty()) {
            return glyphs;
        }
        try {
            int[] lookups = lookups(scriptTag(glyphs), language);
            if (lookups.length == 0) {
                return glyphs;
            }
            Run run = new Run(glyphs);
            for (int lookup : lookups) {
                run.apply(lookup);
            }
            return run.glyphs;
        } catch (IndexOutOfBoundsException | BufferUnderflowException | IllegalStateException _) {
            // a damaged table or too much work: write the glyphs without substitution
            return glyphs;
        }
    }

    private static String scriptTag(List<Glyph> glyphs) {
        for (Glyph glyph : glyphs) {
            Character.UnicodeScript script = Character.UnicodeScript.of(glyph.codePoint());
            switch (script) {
                case COMMON, INHERITED, UNKNOWN -> {
                }
                default -> {
                    return SCRIPT_TAGS.getOrDefault(script, "DFLT");
                }
            }
        }
        return "DFLT";
    }

    // ------------------------------------------------------------------
    // feature selection
    // ------------------------------------------------------------------

    /** Returns the indices of the lookups to apply, in the order of the lookup list. */
    private int[] lookups(String scriptTag, String language) {
        int langSys = langSys(scriptTag, language);
        if (langSys < 0) {
            return new int[0];
        }
        int featureList = u16(6);
        int features = u16(featureList);
        TreeSet<Integer> lookups = new TreeSet<>();
        int required = u16(langSys + 2);
        if (required < features) {
            addFeatureLookups(featureList, required, lookups);
        }
        int featureCount = u16(langSys + 4);
        for (int i = 0; i < featureCount; i++) {
            int feature = u16(langSys + 6 + 2 * i);
            if (feature < features && FEATURES.contains(tag(featureList + 2 + 6 * feature))) {
                addFeatureLookups(featureList, feature, lookups);
            }
        }
        return lookups.stream().mapToInt(Integer::intValue).toArray();
    }

    private void addFeatureLookups(int featureList, int feature, TreeSet<Integer> lookups) {
        int offset = featureList + u16(featureList + 6 + 6 * feature);
        int count = u16(offset + 2);
        for (int i = 0; i < count; i++) {
            lookups.add(u16(offset + 4 + 2 * i));
        }
    }

    /** Returns the offset of the language system to use, or -1 if the font has none for the script. */
    private int langSys(String scriptTag, String language) {
        String languageTag = languageTag(language);
        int scriptList = u16(4);
        for (String tag : new String[]{scriptTag, "DFLT", "latn"}) {
            int script = findRecord(scriptList, scriptList, tag);
            if (script < 0) {
                continue;
            }
            int found = languageTag == null ? -1 : findRecord(script + 2, script, languageTag);
            if (found >= 0) {
                return found;
            }
            int defaultLangSys = u16(script);
            if (defaultLangSys != 0) {
                return script + defaultLangSys;
            }
        }
        return -1;
    }

    private static String languageTag(String language) {
        if (language == null || language.isBlank() || "dflt".equals(language)) {
            return null;
        }
        String tag = language.toUpperCase(Locale.ROOT);
        return tag.length() >= 4 ? tag.substring(0, 4) : (tag + "    ").substring(0, 4);
    }

    /**
     * Finds a record of a tag and a 16-bit offset in a list that starts with the number of records.
     *
     * @param list   the offset of the number of records
     * @param parent the offset of the table that the offsets of the records are relative to
     * @param tag    the tag to find
     * @return the offset of the table of the record, or -1 if there is no record with the tag
     */
    private int findRecord(int list, int parent, String tag) {
        int count = u16(list);
        for (int i = 0; i < count; i++) {
            int recordOffset = list + 2 + 6 * i;
            if (tag.equals(tag(recordOffset))) {
                return parent + u16(recordOffset + 4);
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------
    // lookups
    // ------------------------------------------------------------------

    /** The glyphs of one text while the lookups are applied to them. */
    private final class Run {

        private final List<Glyph> glyphs;
        private final int lookupList = u16(8);
        private final int limit;
        private int operations;

        Run(List<Glyph> glyphs) {
            this.glyphs = new ArrayList<>(glyphs);
            this.limit = glyphs.size() * 4 + 64;
        }

        void apply(int lookup) {
            int position = 0;
            while (position < glyphs.size()) {
                int next = applyAt(lookup, position, 0);
                position = next < 0 ? position + 1 : Math.max(next, position + 1);
            }
        }

        /** Applies a lookup at a position and returns the position after the glyphs it used, or -1. */
        private int applyAt(int lookupIndex, int position, int nesting) {
            if (nesting > MAX_NESTING || position >= glyphs.size() || lookupIndex >= u16(lookupList)) {
                return -1;
            }
            if (++operations > MAX_OPERATIONS) {
                throw new IllegalStateException("Too many glyph substitutions");
            }
            int lookup = lookupList + u16(lookupList + 2 + 2 * lookupIndex);
            int lookupType = u16(lookup);
            int subtableCount = u16(lookup + 4);
            for (int i = 0; i < subtableCount; i++) {
                int subtable = lookup + u16(lookup + 6 + 2 * i);
                int type = lookupType;
                if (type == LOOKUP_EXTENSION) {
                    type = u16(subtable + 2);
                    subtable += table.getInt(subtable + 4);
                }
                int next = switch (type) {
                    case LOOKUP_SINGLE -> single(subtable, position);
                    case LOOKUP_MULTIPLE -> multiple(subtable, position);
                    case LOOKUP_LIGATURE -> ligature(subtable, position);
                    case LOOKUP_CHAINED_CONTEXT -> chainedContext(subtable, position, nesting);
                    default -> -1;
                };
                if (next >= 0) {
                    return next;
                }
            }
            return -1;
        }

        private int single(int subtable, int position) {
            Glyph glyph = glyphs.get(position);
            int index = coverage(subtable + u16(subtable + 2), glyph.code());
            if (index < 0) {
                return -1;
            }
            int code = switch (u16(subtable)) {
                case 1 -> (glyph.code() + table.getShort(subtable + 4)) & 0xFFFF;
                case 2 -> u16(subtable + 6 + 2 * index);
                default -> -1;
            };
            if (code < 0) {
                return -1;
            }
            glyphs.set(position, new Glyph(code, glyph.codePoint()));
            return position + 1;
        }

        private int multiple(int subtable, int position) {
            Glyph glyph = glyphs.get(position);
            int index = coverage(subtable + u16(subtable + 2), glyph.code());
            if (u16(subtable) != 1 || index < 0) {
                return -1;
            }
            int sequence = subtable + u16(subtable + 6 + 2 * index);
            int count = u16(sequence);
            if (count == 0 || glyphs.size() + count - 1 > limit) {
                return -1;
            }
            List<Glyph> replacement = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                replacement.add(new Glyph(u16(sequence + 2 + 2 * i), glyph.codePoint()));
            }
            glyphs.remove(position);
            glyphs.addAll(position, replacement);
            return position + count;
        }

        private int ligature(int subtable, int position) {
            Glyph first = glyphs.get(position);
            int index = coverage(subtable + u16(subtable + 2), first.code());
            if (u16(subtable) != 1 || index < 0) {
                return -1;
            }
            int ligatureSet = subtable + u16(subtable + 6 + 2 * index);
            int ligatureCount = u16(ligatureSet);
            for (int i = 0; i < ligatureCount; i++) {
                int ligature = ligatureSet + u16(ligatureSet + 2 + 2 * i);
                int componentCount = u16(ligature + 2);
                if (componentCount == 0 || position + componentCount > glyphs.size()) {
                    continue;
                }
                boolean matches = true;
                for (int c = 1; c < componentCount && matches; c++) {
                    matches = glyphs.get(position + c).code() == u16(ligature + 2 + 2 * c);
                }
                if (matches) {
                    glyphs.subList(position + 1, position + componentCount).clear();
                    glyphs.set(position, new Glyph(u16(ligature), first.codePoint()));
                    return position + 1;
                }
            }
            return -1;
        }

        private int chainedContext(int subtable, int position, int nesting) {
            return switch (u16(subtable)) {
                case 2 -> chainedContextClasses(subtable, position, nesting);
                case 3 -> chainedContextCoverages(subtable, position, nesting);
                default -> -1;
            };
        }

        /** Chained contexts format 2: the context is described with glyph classes. */
        private int chainedContextClasses(int subtable, int position, int nesting) {
            if (coverage(subtable + u16(subtable + 2), glyphs.get(position).code()) < 0) {
                return -1;
            }
            int backtrackClasses = subtable + u16(subtable + 4);
            int inputClasses = subtable + u16(subtable + 6);
            int lookaheadClasses = subtable + u16(subtable + 8);
            int inputClass = glyphClass(inputClasses, glyphs.get(position).code());
            if (inputClass >= u16(subtable + 10)) {
                return -1;
            }
            int setOffset = u16(subtable + 12 + 2 * inputClass);
            if (setOffset == 0) {
                return -1;
            }
            int ruleSet = subtable + setOffset;
            int ruleCount = u16(ruleSet);
            for (int i = 0; i < ruleCount; i++) {
                int rule = ruleSet + u16(ruleSet + 2 + 2 * i);
                int backtrackCount = u16(rule);
                int input = rule + 2 + 2 * backtrackCount;
                int inputCount = u16(input);
                int lookahead = input + 2 * inputCount;
                int lookaheadCount = u16(lookahead);
                int records = lookahead + 2 + 2 * lookaheadCount;
                if (inputCount == 0 || position < backtrackCount
                        || position + inputCount + lookaheadCount > glyphs.size()) {
                    continue;
                }
                boolean matches = true;
                for (int b = 0; b < backtrackCount && matches; b++) {
                    matches = glyphClass(backtrackClasses, glyphs.get(position - 1 - b).code())
                            == u16(rule + 2 + 2 * b);
                }
                for (int c = 1; c < inputCount && matches; c++) {
                    matches = glyphClass(inputClasses, glyphs.get(position + c).code()) == u16(input + 2 * c);
                }
                for (int a = 0; a < lookaheadCount && matches; a++) {
                    matches = glyphClass(lookaheadClasses, glyphs.get(position + inputCount + a).code())
                            == u16(lookahead + 2 + 2 * a);
                }
                if (matches) {
                    return applyNested(position, inputCount, records, nesting);
                }
            }
            return -1;
        }

        /** Chained contexts format 3: the context is described with one coverage for every glyph. */
        private int chainedContextCoverages(int subtable, int position, int nesting) {
            int backtrackCount = u16(subtable + 2);
            int input = subtable + 4 + 2 * backtrackCount;
            int inputCount = u16(input);
            int lookahead = input + 2 + 2 * inputCount;
            int lookaheadCount = u16(lookahead);
            int records = lookahead + 2 + 2 * lookaheadCount;
            if (inputCount == 0 || position < backtrackCount
                    || position + inputCount + lookaheadCount > glyphs.size()) {
                return -1;
            }
            for (int b = 0; b < backtrackCount; b++) {
                if (coverage(subtable + u16(subtable + 4 + 2 * b), glyphs.get(position - 1 - b).code()) < 0) {
                    return -1;
                }
            }
            for (int c = 0; c < inputCount; c++) {
                if (coverage(subtable + u16(input + 2 + 2 * c), glyphs.get(position + c).code()) < 0) {
                    return -1;
                }
            }
            for (int a = 0; a < lookaheadCount; a++) {
                int glyph = glyphs.get(position + inputCount + a).code();
                if (coverage(subtable + u16(lookahead + 2 + 2 * a), glyph) < 0) {
                    return -1;
                }
            }
            return applyNested(position, inputCount, records, nesting);
        }

        /** Applies the lookups of the substitution records of a matched context. */
        private int applyNested(int position, int inputCount, int records, int nesting) {
            int end = position + inputCount;
            int count = u16(records);
            for (int i = 0; i < count; i++) {
                int sequenceIndex = u16(records + 2 + 4 * i);
                int lookup = u16(records + 4 + 4 * i);
                if (position + sequenceIndex < end) {
                    int size = glyphs.size();
                    applyAt(lookup, position + sequenceIndex, nesting + 1);
                    end += glyphs.size() - size;
                }
            }
            return end;
        }
    }

    // ------------------------------------------------------------------
    // tables
    // ------------------------------------------------------------------

    /** Returns the coverage index of a glyph, or -1 if the coverage table does not contain it. */
    private int coverage(int coverage, int glyph) {
        int count = u16(coverage + 2);
        switch (u16(coverage)) {
            case 1 -> {
                int low = 0;
                int high = count - 1;
                while (low <= high) {
                    int middle = (low + high) >>> 1;
                    int value = u16(coverage + 4 + 2 * middle);
                    if (value < glyph) {
                        low = middle + 1;
                    } else if (value > glyph) {
                        high = middle - 1;
                    } else {
                        return middle;
                    }
                }
            }
            case 2 -> {
                for (int i = 0; i < count; i++) {
                    int range = coverage + 4 + 6 * i;
                    if (glyph >= u16(range) && glyph <= u16(range + 2)) {
                        return u16(range + 4) + glyph - u16(range);
                    }
                }
            }
            default -> {
            }
        }
        return -1;
    }

    /** Returns the class of a glyph in a class definition table, 0 if it is not in the table. */
    private int glyphClass(int classDef, int glyph) {
        switch (u16(classDef)) {
            case 1 -> {
                int start = u16(classDef + 2);
                int count = u16(classDef + 4);
                if (glyph >= start && glyph < start + count) {
                    return u16(classDef + 6 + 2 * (glyph - start));
                }
            }
            case 2 -> {
                int count = u16(classDef + 2);
                for (int i = 0; i < count; i++) {
                    int range = classDef + 4 + 6 * i;
                    if (glyph >= u16(range) && glyph <= u16(range + 2)) {
                        return u16(range + 4);
                    }
                }
            }
            default -> {
            }
        }
        return 0;
    }

    private int u16(int offset) {
        return Short.toUnsignedInt(table.getShort(offset));
    }

    private String tag(int offset) {
        char[] tag = new char[4];
        for (int i = 0; i < 4; i++) {
            tag[i] = (char) (table.get(offset + i) & 0xFF);
        }
        return new String(tag);
    }
}
