package org.openpdf.svg;

/**
 * Reads the numbers of SVG attributes such as {@code d}, {@code points} and {@code viewBox}, which are separated by
 * white space, commas or nothing at all, as in {@code M1-2.5.5}.
 */
final class NumberScanner {

    private final String text;
    private int pos;

    NumberScanner(String text) {
        this.text = text;
    }

    /** Skips white space and at most one comma, and tells whether text is left. */
    boolean hasMore() {
        skipSeparators();
        return pos < text.length();
    }

    char peek() {
        return text.charAt(pos);
    }

    void skip() {
        pos++;
    }

    /** Tells whether a number starts at the next position, after separators. */
    boolean atNumber() {
        if (!hasMore()) {
            return false;
        }
        char c = peek();
        return c == '-' || c == '+' || c == '.' || isDigit(c);
    }

    /**
     * Reads the next number.
     *
     * @throws IllegalArgumentException if no number is next
     */
    double next() {
        skipSeparators();
        int start = pos;
        skipIf('-', '+');
        int digits = skipDigits();
        if (skipIf('.', '.')) {
            digits += skipDigits();
        }
        if (digits == 0) {
            pos = start;
            throw new IllegalArgumentException("Number expected at " + start + " in: " + text);
        }
        skipExponent();
        double value = Double.parseDouble(text.substring(start, pos));
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Number out of range in: " + text);
        }
        return value;
    }

    /**
     * Reads an arc flag, a single {@code 0} or {@code 1} that needs no separator after it.
     */
    boolean nextFlag() {
        skipSeparators();
        if (pos < text.length() && (text.charAt(pos) == '0' || text.charAt(pos) == '1')) {
            return text.charAt(pos++) == '1';
        }
        throw new IllegalArgumentException("Flag expected at " + pos + " in: " + text);
    }

    /**
     * Skips an exponent such as {@code e-3}, but not an {@code e} without digits after it.
     */
    private void skipExponent() {
        int exponent = pos;
        if (skipIf('e', 'E')) {
            skipIf('-', '+');
            if (skipDigits() == 0) {
                pos = exponent;
            }
        }
    }

    /** Skips the next character if it is one of two characters, and tells whether it did. */
    private boolean skipIf(char a, char b) {
        if (pos < text.length() && (text.charAt(pos) == a || text.charAt(pos) == b)) {
            pos++;
            return true;
        }
        return false;
    }

    private void skipSeparators() {
        skipWhitespace();
        if (pos < text.length() && text.charAt(pos) == ',') {
            pos++;
            skipWhitespace();
        }
    }

    private void skipWhitespace() {
        while (pos < text.length() && isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private int skipDigits() {
        int start = pos;
        while (pos < text.length() && isDigit(text.charAt(pos))) {
            pos++;
        }
        return pos - start;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f';
    }
}
