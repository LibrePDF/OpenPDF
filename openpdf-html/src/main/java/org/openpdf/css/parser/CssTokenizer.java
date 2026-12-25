/*
 * {{{ header & license
 * Copyright (c) 2026 OpenPDF contributors
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public License
 * as published by the Free Software Foundation; either version 2.1
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA  02111-1307, USA.
 * }}}
 */
package org.openpdf.css.parser;

import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.util.BitSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Splits a CSS style sheet into {@link Token}s.
 *
 * <p>The tokens are those of the CSS 2.1 grammar, and an identifier may start with two hyphens, as the name of a
 * custom property does. Like a generated scanner, it returns the longest token that
 * matches at the current position, and when two tokens match the same text, the one listed first in the grammar.
 * It reads every character a fixed number of times and does not recurse, so the time it takes grows linearly
 * with the size of the style sheet, also for malformed input.
 */
final class CssTokenizer {
    private static final Map<String, Token> AT_KEYWORDS = Map.of(
            "import", Token.TK_IMPORT_SYM,
            "page", Token.TK_PAGE_SYM,
            "media", Token.TK_MEDIA_SYM,
            "namespace", Token.TK_NAMESPACE_SYM,
            "font-face", Token.TK_FONT_FACE_SYM);

    /** The attribute selector operators, which are the character followed by <code>=</code>. */
    private static final Map<Character, Token> ATTRIBUTE_MATCHES = Map.of(
            '~', Token.TK_INCLUDES,
            '|', Token.TK_DASHMATCH,
            '^', Token.TK_PREFIXMATCH,
            '$', Token.TK_SUFFIXMATCH,
            '*', Token.TK_SUBSTRINGMATCH);

    private static final Map<Character, Token> SINGLE_CHARACTER_TOKENS = Map.ofEntries(
            Map.entry('{', Token.TK_LBRACE),
            Map.entry('}', Token.TK_RBRACE),
            Map.entry('+', Token.TK_PLUS),
            Map.entry('>', Token.TK_GREATER),
            Map.entry(',', Token.TK_COMMA),
            Map.entry(';', Token.TK_SEMICOLON),
            Map.entry(':', Token.TK_COLON),
            Map.entry(')', Token.TK_RPAREN),
            Map.entry('[', Token.TK_LBRACKET),
            Map.entry(']', Token.TK_RBRACKET),
            Map.entry('=', Token.TK_EQUALS),
            Map.entry('|', Token.TK_VERTICAL_BAR),
            Map.entry('*', Token.TK_ASTERISK));

    /** The units in the order of the grammar, which decides which token a number gets. */
    private static final List<Unit> UNITS = List.of(
            new Unit("em", Token.TK_EMS),
            new Unit("ex", Token.TK_EXS),
            new Unit("px", Token.TK_PX),
            new Unit("cm", Token.TK_CM),
            new Unit("mm", Token.TK_MM),
            new Unit("in", Token.TK_IN),
            new Unit("pt", Token.TK_PT),
            new Unit("pc", Token.TK_PC),
            new Unit("deg", Token.TK_ANGLE),
            new Unit("rad", Token.TK_ANGLE),
            new Unit("grad", Token.TK_ANGLE),
            new Unit("ms", Token.TK_TIME),
            new Unit("s", Token.TK_TIME),
            new Unit("hz", Token.TK_FREQ),
            new Unit("khz", Token.TK_FREQ));

    private record Unit(String name, Token token) {
    }

    @Nullable
    private Reader reader;
    private String input = "";
    private int start;
    private int end;

    private int line;
    private int countedTo;
    private boolean afterCarriageReturn;

    /** Whether the style sheet has the text <code>var(</code>, or null when that is not known yet. */
    @Nullable
    private Boolean variables;

    /**
     * A place in the style sheet to come back to with {@link #reset(Mark)}: the current token and its line.
     */
    record Mark(int start, int end, int line, int countedTo, boolean afterCarriageReturn) {
    }

    /**
     * Starts over with the style sheet in the given reader. The reader is read on the first call of {@link #next()}.
     */
    void reset(Reader reader) {
        this.reader = reader;
        input = "";
        start = 0;
        end = 0;
        line = 0;
        countedTo = 0;
        afterCarriageReturn = false;
        variables = null;
    }

    /** Remembers the current token, to read it and the tokens after it once more. */
    Mark mark() {
        return new Mark(start, end, line, countedTo, afterCarriageReturn);
    }

    /** Goes back to the token that was the current one when the mark was made. */
    void reset(Mark mark) {
        start = mark.start();
        end = mark.end();
        line = mark.line();
        countedTo = mark.countedTo();
        afterCarriageReturn = mark.afterCarriageReturn();
    }

    /** The position of the start of the current token in the style sheet. */
    int position() {
        return start;
    }

    /** The text of the style sheet between two positions. */
    String text(int from, int to) {
        return input.substring(from, to);
    }

    /**
     * Whether the style sheet may refer to a custom property: it has the text <code>var(</code>, in any case. It
     * can be read only after the first call of {@link #next()}.
     */
    boolean mayHaveVariables() {
        if (variables == null) {
            boolean found = false;
            for (int i = input.indexOf('('); i >= 0 && !found; i = input.indexOf('(', i + 1)) {
                found = i >= 3 && input.regionMatches(true, i - 3, "var", 0, 3);
            }
            variables = found;
        }
        return variables;
    }

    /**
     * Returns the next token, or {@link Token#TK_EOF} at the end of the style sheet. Comments are skipped.
     */
    Token next() throws IOException {
        if (reader != null) {
            StringWriter text = new StringWriter();
            reader.transferTo(text);
            input = text.toString();
            reader = null;
        }
        while (true) {
            start = end;
            countLines();
            if (start >= input.length()) {
                return Token.TK_EOF;
            }
            Token token = scan();
            if (token != null) {
                return token;
            }
        }
    }

    /** The text of the current token. */
    String text() {
        return input.substring(start, end);
    }

    /** The length of the text of the current token. */
    int length() {
        return end - start;
    }

    /** The line of the start of the current token, counted from 0. */
    int line() {
        return line;
    }

    private void countLines() {
        for (int i = countedTo; i < start; i++) {
            char c = input.charAt(i);
            switch (c) {
                case '\r', '\u000B', '\u000C', '\u0085', ' ', ' ' -> line++;
                case '\n' -> {
                    if (!afterCarriageReturn) {
                        line++;
                    }
                }
                default -> {
                    // not a line break
                }
            }
            afterCarriageReturn = c == '\r';
        }
        countedTo = start;
        // a token that starts between \r and \n is still on the line of the \r
        if (afterCarriageReturn && start < input.length() && input.charAt(start) == '\n') {
            line--;
            countedTo = start - 1;
            afterCarriageReturn = false;
        }
    }

    /**
     * Reads the token at {@code start}, sets {@code end} and returns the token, or null for a comment.
     */
    @Nullable
    private Token scan() {
        char c = input.charAt(start);
        Token attributeMatch = ATTRIBUTE_MATCHES.get(c);
        if (attributeMatch != null && start + 1 < input.length() && input.charAt(start + 1) == '=') {
            return token(2, attributeMatch);
        }
        Token singleCharacter = SINGLE_CHARACTER_TOKENS.get(c);
        if (singleCharacter != null) {
            return token(1, singleCharacter);
        }
        return switch (c) {
            case ' ', '\t', '\r', '\n', '\f' -> whitespace();
            case '/' -> comment();
            case '<' -> startsWith(start, "<!--") ? token(4, Token.TK_CDO) : other();
            case '-' -> minus();
            case '"', '\'' -> string();
            case '#' -> hash();
            case '@' -> atKeyword();
            case '!' -> important();
            case '.' -> isDigit(start + 1) ? number() : token(1, Token.TK_PERIOD);
            default -> {
                if (c >= '0' && c <= '9') {
                    yield number();
                }
                yield identEnd(start) >= 0 ? identOrFunction() : other();
            }
        };
    }

    private Token token(int length, Token token) {
        end = start + length;
        return token;
    }

    private Token other() {
        end = start + 1;
        return Token.createOtherToken(text());
    }

    /**
     * Whitespace, or whitespace before a <code>{</code>, <code>+</code>, <code>&gt;</code> or comma.
     */
    private Token whitespace() {
        int i = skipWhitespace(start);
        if (i < input.length()) {
            Token token = switch (input.charAt(i)) {
                case '{' -> Token.TK_LBRACE;
                case '+' -> Token.TK_PLUS;
                case '>' -> Token.TK_GREATER;
                case ',' -> Token.TK_COMMA;
                default -> null;
            };
            if (token != null) {
                end = i + 1;
                return token;
            }
        }
        end = i;
        return Token.TK_S;
    }

    @Nullable
    private Token comment() {
        int close = commentEnd(start);
        if (close < 0) {
            return token(1, Token.TK_VIRGULE);
        }
        end = close;
        return null;
    }

    /**
     * The end of the comment at {@code i}, or -1 if there is no closed comment there.
     */
    private int commentEnd(int i) {
        if (!startsWith(i, "/*")) {
            return -1;
        }
        int close = input.indexOf("*/", i + 2);
        return close < 0 ? -1 : close + 2;
    }

    private Token minus() {
        if (startsWith(start, "-->")) {
            return token(3, Token.TK_CDC);
        }
        return identEnd(start) >= 0 ? identOrFunction() : token(1, Token.TK_MINUS);
    }

    /** A string in quotes, or an unclosed string. */
    private Token string() {
        int stringEnd = stringEnd(start);
        if (stringEnd > 0) {
            end = stringEnd;
            return Token.TK_STRING;
        }
        end = -stringEnd;
        return Token.TK_INVALID;
    }

    /**
     * The end of the string that starts with the quote at {@code i}, or, if the string is not closed, minus the end
     * of the unclosed string.
     */
    private int stringEnd(int i) {
        char quote = input.charAt(i);
        int pos = i + 1;
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (c == quote) {
                return pos + 1;
            }
            if (c == '\n' || c == '\r' || c == '\f') {
                return -pos;
            }
            if (c == '\\') {
                int next = escapeOrNewlineEnd(pos);
                if (next < 0) {
                    return -pos;
                }
                pos = next;
            } else {
                pos++;
            }
        }
        return -pos;
    }

    /**
     * The end of an escape or an escaped line break at the backslash at {@code i}, or -1.
     */
    private int escapeOrNewlineEnd(int i) {
        if (i + 1 >= input.length()) {
            return -1;
        }
        return switch (input.charAt(i + 1)) {
            case '\n', '\f' -> i + 2;
            case '\r' -> i + 2 < input.length() && input.charAt(i + 2) == '\n' ? i + 3 : i + 2;
            default -> escapeEnd(i);
        };
    }

    /**
     * The end of the escape at the backslash at {@code i}, or -1 if there is no escape there.
     */
    private int escapeEnd(int i) {
        if (i + 1 >= input.length()) {
            return -1;
        }
        char c = input.charAt(i + 1);
        if (HexFormat.isHexDigit(c)) {
            return afterEscapeWhitespace(hexDigitsEnd(i + 1));
        }
        return c == '\r' || c == '\n' || c == '\f' ? -1 : i + 2;
    }

    /**
     * The end of the up to six hexadecimal digits of an escape that start at {@code first}.
     */
    private int hexDigitsEnd(int first) {
        int pos = first;
        while (pos < input.length() && pos - first < 6 && HexFormat.isHexDigit(input.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    /**
     * The position after the one whitespace character, or the <code>\r\n</code>, that may follow a
     * hexadecimal escape at {@code pos}.
     */
    private int afterEscapeWhitespace(int pos) {
        if (startsWith(pos, "\r\n")) {
            return pos + 2;
        }
        return pos < input.length() && isWhitespace(input.charAt(pos)) ? pos + 1 : pos;
    }

    private Token hash() {
        int pos = start + 1;
        int next;
        while ((next = nameCharEnd(pos)) >= 0) {
            pos = next;
        }
        if (pos == start + 1) {
            return other();
        }
        end = pos;
        return Token.TK_HASH;
    }

    private Token atKeyword() {
        int identEnd = identEnd(start + 1);
        if (identEnd < 0) {
            return other();
        }
        String name = asciiLowerCase(input.substring(start + 1, identEnd));
        if (name.equals("charset") && identEnd < input.length() && input.charAt(identEnd) == ' ') {
            end = identEnd + 1;
            return Token.TK_CHARSET_SYM;
        }
        end = identEnd;
        return AT_KEYWORDS.getOrDefault(name, Token.TK_AT_RULE);
    }

    /**
     * <code>!important</code>, with whitespace and comments allowed after the <code>!</code>.
     */
    private Token important() {
        int pos = start + 1;
        while (true) {
            int next = skipWhitespace(pos);
            int commentEnd = commentEnd(next);
            if (commentEnd < 0) {
                pos = next;
                break;
            }
            pos = commentEnd;
        }
        if (startsWithIgnoreCase(pos, "important")) {
            end = pos + "important".length();
            return Token.TK_IMPORTANT_SYM;
        }
        return other();
    }

    /** A number, alone or followed by a percent sign, a unit or another name. */
    private Token number() {
        int pos = start;
        while (isDigit(pos)) {
            pos++;
        }
        if (pos < input.length() && input.charAt(pos) == '.' && isDigit(pos + 1)) {
            pos++;
            while (isDigit(pos)) {
                pos++;
            }
        }
        if (pos < input.length() && input.charAt(pos) == '%') {
            end = pos + 1;
            return Token.TK_PERCENTAGE;
        }
        int identEnd = identEnd(pos);
        if (identEnd < 0) {
            end = pos;
            return Token.TK_NUMBER;
        }
        end = identEnd;
        for (Unit unit : UNITS) {
            if (matchesUnit(unit.name(), 0, pos, identEnd)) {
                return unit.token();
            }
        }
        return Token.TK_DIMENSION;
    }

    /**
     * Whether the text from {@code pos} to {@code limit} spells the rest of the unit from {@code index}. A letter is
     * written as itself in any case, or escaped: as its hexadecimal code, or, if it is not a hexadecimal digit, as a
     * backslash and the letter.
     */
    private boolean matchesUnit(String unit, int index, int pos, int limit) {
        if (index == unit.length()) {
            return pos == limit;
        }
        if (pos >= limit) {
            return false;
        }
        char c = input.charAt(pos);
        if (asciiLowerCase(c) == unit.charAt(index)) {
            return matchesUnit(unit, index + 1, pos + 1, limit);
        }
        return c == '\\' && pos + 1 < limit && matchesEscapedLetter(unit, index, pos + 1, limit);
    }

    /**
     * Whether the letter of the unit at {@code index} is escaped by the backslash before {@code pos}, and the rest of
     * the unit follows.
     */
    private boolean matchesEscapedLetter(String unit, int index, int pos, int limit) {
        char letter = unit.charAt(index);
        if (!HexFormat.isHexDigit(letter) && asciiLowerCase(input.charAt(pos)) == letter
                && matchesUnit(unit, index + 1, pos + 1, limit)) {
            return true;
        }
        for (int zeros = 0; zeros <= 4 && pos + zeros + 2 <= limit; zeros++) {
            if (zeros > 0 && input.charAt(pos + zeros - 1) != '0') {
                return false;
            }
            int codeEnd = pos + zeros + 2;
            if (isCodeOf(letter, input.substring(pos + zeros, codeEnd))
                    && matchesRestOfUnit(unit, index + 1, codeEnd, limit)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the two hexadecimal digits are the code of the lower or upper case letter. */
    private static boolean isCodeOf(char letter, String hexDigits) {
        String code = asciiLowerCase(hexDigits);
        return code.equals(HexFormat.of().toHexDigits((byte) letter))
                || code.equals(HexFormat.of().toHexDigits((byte) Character.toUpperCase(letter)));
    }

    /**
     * Whether the rest of the unit follows an escaped letter that ends at {@code pos}, with its optional space.
     */
    private boolean matchesRestOfUnit(String unit, int index, int pos, int limit) {
        return matchesUnit(unit, index, pos, limit)
                || startsWith(pos, "\r\n") && matchesUnit(unit, index, pos + 2, limit)
                || pos < limit && isWhitespace(input.charAt(pos)) && matchesUnit(unit, index, pos + 1, limit);
    }

    /**
     * An identifier, a function name with its <code>(</code>, or a <code>url(...)</code>.
     */
    private Token identOrFunction() {
        int identEnd = identEnd(start);
        if (identEnd < input.length() && input.charAt(identEnd) == '(') {
            if (identEnd - start == 3 && startsWithIgnoreCase(start, "url")) {
                int uriEnd = uriEnd(identEnd + 1);
                if (uriEnd > 0) {
                    end = uriEnd;
                    return Token.TK_URI;
                }
            }
            end = identEnd + 1;
            return Token.TK_FUNCTION;
        }
        end = identEnd;
        return Token.TK_IDENT;
    }

    /**
     * The end of the longest <code>url(...)</code> whose content starts at {@code i}, or -1. The content is a string
     * in quotes or unquoted text, with optional whitespace around it.
     */
    private int uriEnd(int i) {
        int contentStart = skipWhitespace(i);
        int best = -1;
        if (contentStart < input.length()
                && (input.charAt(contentStart) == '"' || input.charAt(contentStart) == '\'')) {
            int stringEnd = stringEnd(contentStart);
            if (stringEnd > 0) {
                best = closingParenthesisEnd(stringEnd);
            }
        }
        // An unquoted URL can end at several places, because a backslash is a character of its own or starts an
        // escape, and an escape may take a whitespace character with it. Find every place it can end.
        BitSet reachable = new BitSet();
        reachable.set(contentStart);
        for (int pos = contentStart; pos >= 0; pos = reachable.nextSetBit(pos + 1)) {
            best = Math.max(best, closingParenthesisEnd(pos));
            if (pos >= input.length()) {
                break;
            }
            char c = input.charAt(pos);
            if (isUrlChar(c)) {
                reachable.set(pos + 1);
            }
            if (c == '\\') {
                setEscapeEnds(pos, reachable);
            }
        }
        return best;
    }

    /**
     * Marks every place an escape at the backslash at {@code i} can end.
     */
    private void setEscapeEnds(int i, BitSet reachable) {
        if (i + 1 >= input.length()) {
            return;
        }
        char c = input.charAt(i + 1);
        if (!HexFormat.isHexDigit(c)) {
            if (c != '\r' && c != '\n' && c != '\f') {
                reachable.set(i + 2);
            }
            return;
        }
        for (int pos = i + 1; pos < input.length() && pos - i <= 6 && HexFormat.isHexDigit(input.charAt(pos)); pos++) {
            int codeEnd = pos + 1;
            reachable.set(codeEnd);
            if (startsWith(codeEnd, "\r\n")) {
                reachable.set(codeEnd + 2);
            }
            if (codeEnd < input.length() && isWhitespace(input.charAt(codeEnd))) {
                reachable.set(codeEnd + 1);
            }
        }
    }

    /**
     * The end of optional whitespace and a <code>)</code> at {@code i}, or -1.
     */
    private int closingParenthesisEnd(int i) {
        int pos = skipWhitespace(i);
        return pos < input.length() && input.charAt(pos) == ')' ? pos + 1 : -1;
    }

    /**
     * The end of the identifier at {@code i}, or -1 if there is no identifier there.
     */
    private int identEnd(int i) {
        int pos = i < input.length() && input.charAt(i) == '-' ? i + 1 : i;
        if (pos >= input.length()) {
            return -1;
        }
        if (pos > i && input.charAt(pos) == '-') {
            // two hyphens start an identifier, whatever name characters follow: the name of a custom property
            pos++;
            int next;
            while ((next = nameCharEnd(pos)) >= 0) {
                pos = next;
            }
            return pos;
        }
        char c = input.charAt(pos);
        if (c == '_' || isAsciiLetter(c) || c >= 0x80) {
            pos++;
        } else if (c == '\\') {
            pos = escapeEnd(pos);
            if (pos < 0) {
                return -1;
            }
        } else {
            return -1;
        }
        int next;
        while ((next = nameCharEnd(pos)) >= 0) {
            pos = next;
        }
        return pos;
    }

    /**
     * The end of the name character at {@code i}, or -1 if there is none there.
     */
    private int nameCharEnd(int i) {
        if (i >= input.length()) {
            return -1;
        }
        char c = input.charAt(i);
        if (c == '_' || c == '-' || isAsciiLetter(c) || c >= '0' && c <= '9' || c >= 0x80) {
            return i + 1;
        }
        return c == '\\' ? escapeEnd(i) : -1;
    }

    private int skipWhitespace(int i) {
        int pos = i;
        while (pos < input.length() && isWhitespace(input.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    private boolean isDigit(int i) {
        return i < input.length() && input.charAt(i) >= '0' && input.charAt(i) <= '9';
    }

    private boolean startsWith(int i, String prefix) {
        return input.startsWith(prefix, i);
    }

    /**
     * Whether {@code prefix}, in lower case ASCII letters, is at {@code i} in any case.
     */
    private boolean startsWithIgnoreCase(int i, String prefix) {
        if (i + prefix.length() > input.length()) {
            return false;
        }
        for (int k = 0; k < prefix.length(); k++) {
            if (asciiLowerCase(input.charAt(i + k)) != prefix.charAt(k)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\f';
    }

    private static boolean isAsciiLetter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    /** The characters of an unquoted URL, besides escapes. */
    private static boolean isUrlChar(char c) {
        return c == '!' || c >= '#' && c <= '&' || c >= '*' && c <= '~' || c >= 0x80;
    }

    private static char asciiLowerCase(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    private static String asciiLowerCase(String s) {
        StringBuilder result = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            result.append(asciiLowerCase(s.charAt(i)));
        }
        return result.toString();
    }
}
