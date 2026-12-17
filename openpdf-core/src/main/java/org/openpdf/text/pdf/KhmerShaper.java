package org.openpdf.text.pdf;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import org.openpdf.text.pdf.GlyphSubstitution.Glyph;

/**
 * Prepares Khmer text for the glyph substitution of a font.
 * <p>
 * Khmer is written in syllables of a base consonant, subscript consonants that follow the sign Coeng, and vowel signs
 * and other marks. The characters are stored in the order they are spoken, but some of them are written to the left
 * of the base consonant: the vowel signs E, AE and AI, the left part of the vowel signs OE, YA, IE, OO and AU, and
 * the subscript form of the consonant RO. This class moves these to the start of their syllable and marks the glyphs
 * with the OpenType features that a font may apply to them, as the OpenType specification for Khmer describes.
 */
final class KhmerShaper {

    private static final int COENG = 0x17D2;
    private static final int RO = 0x179A;
    private static final int SIGN_E = 0x17C1;
    private static final int ZWNJ = 0x200C;
    private static final int ZWJ = 0x200D;

    private KhmerShaper() {
    }

    /**
     * Returns whether a text has Khmer characters that this class prepares.
     *
     * @param text the text
     * @return {@code true} if the text contains a Khmer consonant, vowel or sign
     */
    static boolean containsKhmer(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x1780 && c <= 0x17DD) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the position to break a text at that does not divide a Khmer syllable.
     *
     * @param text     the text
     * @param position the position where the text would be broken
     * @return the start of the syllable that the position is in, or the position if it is not in a syllable or the
     *         syllable is at the start of the text
     */
    static int syllableStart(String text, int position) {
        int start = position;
        while (start > 0 && start < text.length() && continuesSyllable(text, start)) {
            start--;
        }
        return start == 0 ? position : start;
    }

    private static boolean continuesSyllable(String text, int position) {
        char c = text.charAt(position);
        return isSign(c) || c == ZWNJ || c == ZWJ || isBase(c) && text.charAt(position - 1) == COENG;
    }

    /**
     * Converts a text to the glyphs of a font, with the characters of Khmer syllables in the order they are written.
     *
     * @param text      the text, in logical order
     * @param glyphCode returns the glyph of a code point in the font, or a negative number if the font has none
     * @return the glyphs; characters the font has no glyph for are left out
     */
    static List<Glyph> glyphs(String text, IntUnaryOperator glyphCode) {
        int[] codePoints = text.codePoints().toArray();
        List<Glyph> glyphs = new ArrayList<>(codePoints.length + 8);
        List<int[]> syllable = new ArrayList<>();
        int position = 0;
        while (position < codePoints.length) {
            if (!isBase(codePoints[position])) {
                add(glyphs, codePoints[position++], 0, glyphCode);
                continue;
            }
            int end = syllableEnd(codePoints, position);
            syllable.clear();
            for (int i = position; i < end; i++) {
                if (isSplitVowel(codePoints[i])) {
                    syllable.add(new int[]{SIGN_E, 0});
                }
                syllable.add(new int[]{codePoints[i], 0});
            }
            reorder(syllable);
            for (int[] character : syllable) {
                add(glyphs, character[0], character[1], glyphCode);
            }
            position = end;
        }
        return glyphs;
    }

    private static void add(List<Glyph> glyphs, int codePoint, int features, IntUnaryOperator glyphCode) {
        int code = glyphCode.applyAsInt(codePoint);
        if (code >= 0) {
            glyphs.add(new Glyph(code, codePoint, features));
        }
    }

    /** Returns the end of the syllable whose base consonant is at the given position. */
    private static int syllableEnd(int[] codePoints, int start) {
        int end = start + 1;
        while (end < codePoints.length) {
            int codePoint = codePoints[end];
            if (codePoint == COENG && end + 1 < codePoints.length && isBase(codePoints[end + 1])) {
                end += 2;
            } else if (isSign(codePoint) || codePoint == ZWNJ || codePoint == ZWJ) {
                end++;
            } else {
                break;
            }
        }
        return end;
    }

    /**
     * Moves the characters that are written before the base consonant to the start of the syllable, and sets the
     * features of the characters after the base consonant.
     *
     * @param syllable the characters of the syllable as arrays of the code point and the features, the base
     *                 consonant first
     */
    private static void reorder(List<int[]> syllable) {
        for (int i = 1; i < syllable.size(); i++) {
            syllable.get(i)[1] |= GlyphSubstitution.FEATURE_POST_BASE;
        }
        int coengs = 0;
        for (int i = 1; i < syllable.size(); i++) {
            int codePoint = syllable.get(i)[0];
            if (codePoint == COENG && coengs <= 2 && i + 1 < syllable.size()) {
                coengs++;
                if (syllable.get(i + 1)[0] == RO) {
                    int[] ro = syllable.remove(i + 1);
                    int[] coeng = syllable.remove(i);
                    coeng[1] |= GlyphSubstitution.FEATURE_PRE_BASE;
                    ro[1] |= GlyphSubstitution.FEATURE_PRE_BASE;
                    syllable.add(0, ro);
                    syllable.add(0, coeng);
                    for (int j = i + 2; j < syllable.size(); j++) {
                        syllable.get(j)[1] |= GlyphSubstitution.FEATURE_AFTER_RO;
                    }
                    coengs = 2;
                }
            } else if (isLeftVowel(codePoint)) {
                syllable.add(0, syllable.remove(i));
            }
        }
    }

    /** Consonants and independent vowels, which can be the base of a syllable or a subscript. */
    private static boolean isBase(int codePoint) {
        return codePoint >= 0x1780 && codePoint <= 0x17B3;
    }

    /** Dependent vowel signs and the other signs that belong to the syllable of the consonant before them. */
    private static boolean isSign(int codePoint) {
        return codePoint >= 0x17B4 && codePoint <= 0x17D3 || codePoint == 0x17DD;
    }

    /** The vowel signs E, AE and AI, which are written to the left of the base consonant. */
    private static boolean isLeftVowel(int codePoint) {
        return codePoint >= SIGN_E && codePoint <= 0x17C3;
    }

    /** The vowel signs OE, YA, IE, OO and AU, whose left part is the vowel sign E. */
    private static boolean isSplitVowel(int codePoint) {
        return codePoint >= 0x17BE && codePoint <= 0x17C0 || codePoint == 0x17C4 || codePoint == 0x17C5;
    }
}
