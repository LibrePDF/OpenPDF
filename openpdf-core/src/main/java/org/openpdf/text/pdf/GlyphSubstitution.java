package org.openpdf.text.pdf;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Substitutes glyphs with the OpenType glyph substitution table (GSUB) of a TrueType or OpenType font, for example to
 * use ligatures or the composed forms of characters with marks.
 * <p>
 * This is a small implementation in plain Java. It applies the single, multiple and ligature substitutions and the
 * chained contextual substitutions of the features {@code ccmp}, {@code locl}, {@code rlig}, {@code liga},
 * {@code clig} and {@code calt}, and for Khmer text the features of the Khmer syllable: {@code pref}, {@code blwf},
 * {@code abvf}, {@code pstf}, {@code cfar}, {@code pres}, {@code abvs}, {@code blws} and {@code psts}. A lookup
 * skips the glyphs that its lookup flags and the glyph classes of the GDEF table of the font tell it to ignore. It
 * does not position glyphs and does not reorder glyphs; use {@link GlyphLayoutManager} for full OpenType layout.
 * {@link KhmerShaper} reorders Khmer text before it is substituted. A table it cannot read leaves the glyphs
 * unchanged.
 */
final class GlyphSubstitution {

    /**
     * A glyph, the Unicode code point of the first character it stands for, and the features that are applied to
     * this glyph only: {@link #FEATURE_PRE_BASE}, {@link #FEATURE_POST_BASE} and {@link #FEATURE_AFTER_RO}.
     */
    record Glyph(int code, int codePoint, int features) {

        Glyph(int code, int codePoint) {
            this(code, codePoint, 0);
        }
    }

    /** The feature "pref" of a subscript consonant that is written before the base consonant. */
    static final int FEATURE_PRE_BASE = 1;

    /** The features "blwf", "abvf" and "pstf" of the glyphs after the base consonant. */
    static final int FEATURE_POST_BASE = 2;

    /** The feature "cfar" of the glyphs after a subscript consonant RO. */
    static final int FEATURE_AFTER_RO = 4;

    /** An instance for a font without a usable glyph substitution table. */
    static final GlyphSubstitution NONE = new GlyphSubstitution(null, null);

    /** The features that are applied to every glyph, with 0 as the features a glyph needs to have. */
    private static final Map<String, Integer> FEATURES = Map.of("ccmp", 0, "locl", 0, "rlig", 0, "liga", 0,
            "clig", 0, "calt", 0);

    /** The features that form the parts of a Khmer syllable, with the features a glyph needs to have. */
    private static final Map<String, Integer> KHMER_SYLLABLE_FEATURES = Map.of("locl", 0, "ccmp", 0,
            "pref", FEATURE_PRE_BASE, "blwf", FEATURE_POST_BASE, "abvf", FEATURE_POST_BASE,
            "pstf", FEATURE_POST_BASE, "cfar", FEATURE_AFTER_RO);

    /** The features that are applied to Khmer text after the parts of the syllables are formed. */
    private static final Map<String, Integer> KHMER_PRESENTATION_FEATURES = Map.of("pres", 0, "abvs", 0, "blws", 0,
            "psts", 0, "rlig", 0, "liga", 0, "clig", 0, "calt", 0);

    private static final String KHMER = "khmr";

    private static final Map<Character.UnicodeScript, String> SCRIPT_TAGS = Map.ofEntries(
            Map.entry(Character.UnicodeScript.LATIN, "latn"),
            Map.entry(Character.UnicodeScript.GREEK, "grek"),
            Map.entry(Character.UnicodeScript.CYRILLIC, "cyrl"),
            Map.entry(Character.UnicodeScript.ARMENIAN, "armn"),
            Map.entry(Character.UnicodeScript.HEBREW, "hebr"),
            Map.entry(Character.UnicodeScript.ARABIC, "arab"),
            Map.entry(Character.UnicodeScript.THAI, "thai"),
            Map.entry(Character.UnicodeScript.LAO, "lao "),
            Map.entry(Character.UnicodeScript.KHMER, KHMER),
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

    private static final int FLAG_IGNORE_BASE_GLYPHS = 0x0002;
    private static final int FLAG_IGNORE_LIGATURES = 0x0004;
    private static final int FLAG_IGNORE_MARKS = 0x0008;
    private static final int FLAG_USE_MARK_FILTERING_SET = 0x0010;
    private static final int FLAG_MARK_ATTACHMENT_TYPE = 0xFF00;
    private static final int FLAGS_IGNORE = FLAG_IGNORE_BASE_GLYPHS | FLAG_IGNORE_LIGATURES | FLAG_IGNORE_MARKS
            | FLAG_USE_MARK_FILTERING_SET | FLAG_MARK_ATTACHMENT_TYPE;

    private static final int GLYPH_CLASS_BASE = 1;
    private static final int GLYPH_CLASS_LIGATURE = 2;
    private static final int GLYPH_CLASS_MARK = 3;

    private static final int BACKTRACK = 0;
    private static final int INPUT = 1;
    private static final int LOOKAHEAD = 2;

    private final ByteBuffer table;

    /** The GDEF table of the font with the classes of the glyphs, or null if the font has none. */
    private final ByteBuffer gdef;

    private GlyphSubstitution(ByteBuffer table, ByteBuffer gdef) {
        this.table = table;
        this.gdef = gdef;
    }

    /**
     * Creates the glyph substitution of a font.
     *
     * @param gsub the GSUB table of the font, or {@code null} if the font has none
     * @return the glyph substitution, {@link #NONE} if the table is missing or not usable
     */
    static GlyphSubstitution of(byte[] gsub) {
        return of(gsub, null);
    }

    /**
     * Creates the glyph substitution of a font.
     *
     * @param gsub the GSUB table of the font, or {@code null} if the font has none
     * @param gdef the GDEF table of the font, which tells the marks that a lookup ignores, or {@code null} if the
     *             font has none
     * @return the glyph substitution, {@link #NONE} if the GSUB table is missing or not usable
     */
    static GlyphSubstitution of(byte[] gsub, byte[] gdef) {
        if (gsub == null || gsub.length < 10) {
            return NONE;
        }
        ByteBuffer buffer = ByteBuffer.wrap(gsub).asReadOnlyBuffer();
        if (buffer.getShort(0) != 1) {
            return NONE;
        }
        boolean usableGdef = gdef != null && gdef.length >= 12 && gdef[0] == 0 && gdef[1] == 1;
        return new GlyphSubstitution(buffer, usableGdef ? ByteBuffer.wrap(gdef).asReadOnlyBuffer() : null);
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
            String scriptTag = scriptTag(glyphs);
            int langSys = langSys(scriptTag, language);
            if (langSys < 0) {
                return glyphs;
            }
            Run run = new Run(glyphs);
            if (KHMER.equals(scriptTag)) {
                run.apply(lookups(langSys, KHMER_SYLLABLE_FEATURES, true));
                run.apply(lookups(langSys, KHMER_PRESENTATION_FEATURES, false));
            } else {
                run.apply(lookups(langSys, FEATURES, true));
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

    /**
     * Returns the lookups of the wanted features of a language system, in the order of the lookup list.
     *
     * @param langSys  the offset of the language system
     * @param wanted   the tags of the wanted features, with the features a glyph needs to have for the lookups of
     *                 the feature to be applied to it, 0 if they are applied to every glyph
     * @param required whether the lookups of the required feature of the language system are wanted
     * @return the indices of the lookups, with the features a glyph needs to have
     */
    private TreeMap<Integer, Integer> lookups(int langSys, Map<String, Integer> wanted, boolean required) {
        int featureList = u16(6);
        int features = u16(featureList);
        TreeMap<Integer, Integer> lookups = new TreeMap<>();
        int requiredFeature = u16(langSys + 2);
        if (required && requiredFeature < features) {
            addFeatureLookups(featureList, requiredFeature, 0, lookups);
        }
        int featureCount = u16(langSys + 4);
        for (int i = 0; i < featureCount; i++) {
            int feature = u16(langSys + 6 + 2 * i);
            Integer glyphFeatures = feature < features ? wanted.get(tag(featureList + 2 + 6 * feature)) : null;
            if (glyphFeatures != null) {
                addFeatureLookups(featureList, feature, glyphFeatures, lookups);
            }
        }
        return lookups;
    }

    private void addFeatureLookups(int featureList, int feature, int glyphFeatures,
            TreeMap<Integer, Integer> lookups) {
        int offset = featureList + u16(featureList + 6 + 6 * feature);
        int count = u16(offset + 2);
        for (int i = 0; i < count; i++) {
            // a lookup of a feature for every glyph is applied to every glyph
            lookups.merge(u16(offset + 4 + 2 * i), glyphFeatures, (a, b) -> a == 0 || b == 0 ? 0 : a | b);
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

        void apply(TreeMap<Integer, Integer> lookups) {
            lookups.forEach(this::apply);
        }

        /** Applies a lookup to the glyphs that have one of the given features, or to every glyph if these are 0. */
        private void apply(int lookup, int glyphFeatures) {
            int position = 0;
            while (position < glyphs.size()) {
                int next = -1;
                if (glyphFeatures == 0 || (glyphs.get(position).features() & glyphFeatures) != 0) {
                    next = applyAt(lookup, position, 0);
                }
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
            int flags = u16(lookup + 2);
            if ((flags & FLAG_USE_MARK_FILTERING_SET) != 0) {
                flags |= u16(lookup + 6 + 2 * subtableCount) << 16;
            }
            if (ignored(position, flags)) {
                return -1;
            }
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
                    case LOOKUP_LIGATURE -> ligature(subtable, position, flags);
                    case LOOKUP_CHAINED_CONTEXT -> chainedContext(subtable, position, flags, nesting);
                    default -> -1;
                };
                if (next >= 0) {
                    return next;
                }
            }
            return -1;
        }

        /**
         * Returns whether a lookup ignores the glyph at a position.
         *
         * @param flags the lookup flags, with the index of the mark filtering set in the upper 16 bits
         */
        private boolean ignored(int position, int flags) {
            if (gdef == null || (flags & FLAGS_IGNORE) == 0) {
                return false;
            }
            int glyph = glyphs.get(position).code();
            return switch (gdefClass(4, glyph)) {
                case GLYPH_CLASS_BASE -> (flags & FLAG_IGNORE_BASE_GLYPHS) != 0;
                case GLYPH_CLASS_LIGATURE -> (flags & FLAG_IGNORE_LIGATURES) != 0;
                case GLYPH_CLASS_MARK -> {
                    if ((flags & FLAG_IGNORE_MARKS) != 0) {
                        yield true;
                    }
                    if ((flags & FLAG_USE_MARK_FILTERING_SET) != 0) {
                        yield !inMarkGlyphSet(flags >>> 16, glyph);
                    }
                    int markAttachmentType = (flags & FLAG_MARK_ATTACHMENT_TYPE) >> 8;
                    yield markAttachmentType != 0 && gdefClass(10, glyph) != markAttachmentType;
                }
                default -> false;
            };
        }

        /** Returns the position of the next glyph that a lookup does not ignore, or -1. */
        private int next(int position, int flags) {
            for (int i = position + 1; i < glyphs.size(); i++) {
                if (!ignored(i, flags)) {
                    return i;
                }
            }
            return -1;
        }

        /** Returns the position of the previous glyph that a lookup does not ignore, or -1. */
        private int previous(int position, int flags) {
            for (int i = position - 1; i >= 0; i--) {
                if (!ignored(i, flags)) {
                    return i;
                }
            }
            return -1;
        }

        private int single(int subtable, int position) {
            Glyph glyph = glyphs.get(position);
            int index = coverage(table, subtable + u16(subtable + 2), glyph.code());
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
            glyphs.set(position, new Glyph(code, glyph.codePoint(), glyph.features()));
            return position + 1;
        }

        private int multiple(int subtable, int position) {
            Glyph glyph = glyphs.get(position);
            int index = coverage(table, subtable + u16(subtable + 2), glyph.code());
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
                replacement.add(new Glyph(u16(sequence + 2 + 2 * i), glyph.codePoint(), glyph.features()));
            }
            glyphs.remove(position);
            glyphs.addAll(position, replacement);
            return position + count;
        }

        private int ligature(int subtable, int position, int flags) {
            Glyph first = glyphs.get(position);
            int index = coverage(table, subtable + u16(subtable + 2), first.code());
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
                int[] components = new int[componentCount];
                components[0] = position;
                boolean matches = true;
                for (int c = 1; c < componentCount && matches; c++) {
                    components[c] = next(components[c - 1], flags);
                    matches = components[c] >= 0 && glyphs.get(components[c]).code() == u16(ligature + 2 + 2 * c);
                }
                if (matches) {
                    // the glyphs that the lookup ignores between the components stay after the ligature
                    for (int c = componentCount - 1; c > 0; c--) {
                        glyphs.remove(components[c]);
                    }
                    glyphs.set(position, new Glyph(u16(ligature), first.codePoint(), first.features()));
                    return position + 1;
                }
            }
            return -1;
        }

        private int chainedContext(int subtable, int position, int flags, int nesting) {
            return switch (u16(subtable)) {
                case 2 -> chainedContextClasses(subtable, position, flags, nesting);
                case 3 -> chainedContextCoverages(subtable, position, flags, nesting);
                default -> -1;
            };
        }

        /** Chained contexts format 2: the context is described with glyph classes. */
        private int chainedContextClasses(int subtable, int position, int flags, int nesting) {
            if (coverage(table, subtable + u16(subtable + 2), glyphs.get(position).code()) < 0) {
                return -1;
            }
            int backtrackClasses = subtable + u16(subtable + 4);
            int inputClasses = subtable + u16(subtable + 6);
            int lookaheadClasses = subtable + u16(subtable + 8);
            int inputClass = glyphClass(table, inputClasses, glyphs.get(position).code());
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
                int[] matched = match(position, flags, backtrackCount, inputCount, lookaheadCount,
                        (part, index, glyph) -> switch (part) {
                            case BACKTRACK -> glyphClass(table, backtrackClasses, glyph) == u16(rule + 2 + 2 * index);
                            case INPUT -> index == 0 || glyphClass(table, inputClasses, glyph) == u16(input + 2 * index);
                            default -> glyphClass(table, lookaheadClasses, glyph) == u16(lookahead + 2 + 2 * index);
                        });
                if (matched != null) {
                    return applyNested(matched, lookahead + 2 + 2 * lookaheadCount, nesting);
                }
            }
            return -1;
        }

        /** Chained contexts format 3: the context is described with one coverage for every glyph. */
        private int chainedContextCoverages(int subtable, int position, int flags, int nesting) {
            int backtrackCount = u16(subtable + 2);
            int input = subtable + 4 + 2 * backtrackCount;
            int inputCount = u16(input);
            int lookahead = input + 2 + 2 * inputCount;
            int lookaheadCount = u16(lookahead);
            int[] matched = match(position, flags, backtrackCount, inputCount, lookaheadCount,
                    (part, index, glyph) -> {
                        int offset = switch (part) {
                            case BACKTRACK -> subtable + 4 + 2 * index;
                            case INPUT -> input + 2 + 2 * index;
                            default -> lookahead + 2 + 2 * index;
                        };
                        return coverage(table, subtable + u16(offset), glyph) >= 0;
                    });
            return matched == null ? -1 : applyNested(matched, lookahead + 2 + 2 * lookaheadCount, nesting);
        }

        /**
         * Matches the glyphs before, at and after a position with a context, without the glyphs the lookup ignores.
         *
         * @return the positions of the glyphs of the input sequence, or {@code null} if the context does not match
         */
        private int[] match(int position, int flags, int backtrackCount, int inputCount, int lookaheadCount,
                ContextGlyph context) {
            if (inputCount == 0 || position < backtrackCount
                    || position + inputCount + lookaheadCount > glyphs.size()) {
                return null;
            }
            int at = position;
            for (int b = 0; b < backtrackCount; b++) {
                at = previous(at, flags);
                if (at < 0 || !context.matches(BACKTRACK, b, glyphs.get(at).code())) {
                    return null;
                }
            }
            int[] input = new int[inputCount];
            at = position;
            for (int c = 0; c < inputCount; c++) {
                if (at < 0 || !context.matches(INPUT, c, glyphs.get(at).code())) {
                    return null;
                }
                input[c] = at;
                at = next(at, flags);
            }
            for (int a = 0; a < lookaheadCount; a++) {
                if (at < 0 || !context.matches(LOOKAHEAD, a, glyphs.get(at).code())) {
                    return null;
                }
                at = next(at, flags);
            }
            return input;
        }

        /** Applies the lookups of the substitution records of a matched context. */
        private int applyNested(int[] input, int records, int nesting) {
            int end = input[input.length - 1] + 1;
            int count = u16(records);
            for (int i = 0; i < count; i++) {
                int sequenceIndex = u16(records + 2 + 4 * i);
                int lookup = u16(records + 4 + 4 * i);
                if (sequenceIndex < input.length) {
                    int size = glyphs.size();
                    applyAt(lookup, input[sequenceIndex], nesting + 1);
                    int change = glyphs.size() - size;
                    for (int j = sequenceIndex + 1; j < input.length; j++) {
                        input[j] += change;
                    }
                    end += change;
                }
            }
            return end;
        }
    }

    /** Tells whether a glyph matches a glyph of the backtrack, input or lookahead sequence of a context. */
    @FunctionalInterface
    private interface ContextGlyph {

        boolean matches(int part, int index, int glyph);
    }

    /** Returns the class of a glyph in the class definition table at an offset field of the GDEF table. */
    private int gdefClass(int field, int glyph) {
        int offset = Short.toUnsignedInt(gdef.getShort(field));
        return offset == 0 ? 0 : glyphClass(gdef, offset, glyph);
    }

    /** Returns whether a mark glyph is in a mark glyph set of the GDEF table. */
    private boolean inMarkGlyphSet(int set, int glyph) {
        int sets = gdef.getShort(2) < 2 ? 0 : Short.toUnsignedInt(gdef.getShort(12));
        if (sets == 0 || set >= Short.toUnsignedInt(gdef.getShort(sets + 2))) {
            return false;
        }
        return coverage(gdef, sets + gdef.getInt(sets + 4 + 4 * set), glyph) >= 0;
    }

    // ------------------------------------------------------------------
    // tables
    // ------------------------------------------------------------------

    /** Returns the coverage index of a glyph, or -1 if the coverage table does not contain it. */
    private static int coverage(ByteBuffer table, int coverage, int glyph) {
        int count = u16(table, coverage + 2);
        switch (u16(table, coverage)) {
            case 1 -> {
                int low = 0;
                int high = count - 1;
                while (low <= high) {
                    int middle = (low + high) >>> 1;
                    int value = u16(table, coverage + 4 + 2 * middle);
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
                    if (glyph >= u16(table, range) && glyph <= u16(table, range + 2)) {
                        return u16(table, range + 4) + glyph - u16(table, range);
                    }
                }
            }
            default -> {
            }
        }
        return -1;
    }

    /** Returns the class of a glyph in a class definition table, 0 if it is not in the table. */
    private static int glyphClass(ByteBuffer table, int classDef, int glyph) {
        switch (u16(table, classDef)) {
            case 1 -> {
                int start = u16(table, classDef + 2);
                int count = u16(table, classDef + 4);
                if (glyph >= start && glyph < start + count) {
                    return u16(table, classDef + 6 + 2 * (glyph - start));
                }
            }
            case 2 -> {
                int count = u16(table, classDef + 2);
                for (int i = 0; i < count; i++) {
                    int range = classDef + 4 + 6 * i;
                    if (glyph >= u16(table, range) && glyph <= u16(table, range + 2)) {
                        return u16(table, range + 4);
                    }
                }
            }
            default -> {
            }
        }
        return 0;
    }

    private static int u16(ByteBuffer table, int offset) {
        return Short.toUnsignedInt(table.getShort(offset));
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
