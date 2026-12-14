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

import org.jspecify.annotations.Nullable;
import org.openpdf.css.sheet.CustomPropertyDeclaration;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The custom properties of CSS, such as <code>--accent: #0a7</code>, and the <code>var()</code> function that
 * refers to them, as in <code>color: var(--accent, black)</code>.
 *
 * <p>The value of a custom property is the text of its declaration. A <code>var()</code> function is replaced
 * by that text, or by its fallback value when the custom property has no value. This class does not recurse, so
 * the depth of the brackets and the number of custom properties that refer to each other are not limited by the
 * stack.
 */
public final class CustomProperties {
    private static final String VAR = "var(";

    /** A comment between a substituted value and the text next to it keeps the two from becoming one token. */
    private static final String SEPARATOR = "/**/";

    /** In the list of open brackets: the fallback value of a <code>var()</code> that is part of the result. */
    private static final char FALLBACK = 'v';

    private CustomProperties() {
    }

    /** A <code>var()</code> function up to the name of its custom property. */
    private record Reference(String name, boolean fallback) {
    }

    /**
     * Returns the names of the custom properties that a value refers to with <code>var()</code>, also those in a
     * fallback value.
     *
     * @param value the value of a declaration
     * @return the names, in the order of the value, or null if a <code>var()</code> of the value does not start
     *         with the name of a custom property that is followed by a comma or the closing parenthesis
     */
    @Nullable
    public static List<String> references(String value) {
        try {
            CssTokenizer tokenizer = tokenizer(value);
            List<String> names = new ArrayList<>();
            for (Token token = tokenizer.next(); token != Token.TK_EOF; token = tokenizer.next()) {
                if (isVar(token, tokenizer)) {
                    Reference reference = reference(tokenizer);
                    if (reference == null) {
                        return null;
                    }
                    names.add(reference.name());
                }
            }
            return names;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Replaces the <code>var()</code> functions of a value.
     *
     * @param value            the value of a declaration
     * @param customProperties the values of the custom properties, by name
     * @return the value with every <code>var()</code> replaced by the value of its custom property, or by its
     *         fallback value if the custom property has no value. Null if a custom property has no value and
     *         the <code>var()</code> no fallback value, or if the value is malformed. A fallback value that is
     *         not used is not looked at, see {@link #references(String)} for that.
     */
    @Nullable
    public static String substitute(String value, Map<String, String> customProperties) {
        try {
            CssTokenizer tokenizer = tokenizer(value);
            StringBuilder result = new StringBuilder(value.length());
            // the closing characters of the brackets that are open, FALLBACK for a fallback value in the result
            StringBuilder open = new StringBuilder();
            // the start of the text that is not in the result yet
            int from = 0;
            // whether the text before or after this place comes from a var()
            boolean boundary = false;
            for (Token token = tokenizer.next(); token != Token.TK_EOF; token = tokenizer.next()) {
                switch (token.getType()) {
                    case FUNCTION -> {
                        if (!isVar(token, tokenizer)) {
                            open.append(')');
                            break;
                        }
                        int start = tokenizer.position();
                        Reference reference = reference(tokenizer);
                        if (reference == null) {
                            return null;
                        }
                        append(result, value, from, start, boundary);
                        boundary = true;
                        String substitute = customProperties.get(reference.name());
                        if (substitute != null) {
                            append(result, substitute, 0, substitute.length(), true);
                            if (reference.fallback() && !skipFallback(tokenizer)) {
                                return null;
                            }
                        } else if (reference.fallback()) {
                            open.append(FALLBACK);
                        } else {
                            return null;
                        }
                        from = tokenizer.position() + tokenizer.length();
                    }
                    case LBRACE -> open.append('}');
                    case LBRACKET -> open.append(']');
                    case OTHER -> {
                        if (tokenizer.text().equals("(")) {
                            open.append(')');
                        }
                    }
                    case RPAREN, RBRACKET, RBRACE -> {
                        if (open.isEmpty()) {
                            return null;
                        }
                        char expected = open.charAt(open.length() - 1);
                        open.setLength(open.length() - 1);
                        if (expected == FALLBACK) {
                            if (token != Token.TK_RPAREN) {
                                return null;
                            }
                            // the fallback value is part of the result, its closing parenthesis is not
                            append(result, value, from, tokenizer.position(), boundary);
                            boundary = true;
                            from = tokenizer.position() + tokenizer.length();
                        } else if (expected != tokenizer.text().charAt(0)) {
                            return null;
                        }
                    }
                    default -> {
                        // any other token is copied with the text around it
                    }
                }
            }
            if (!open.isEmpty()) {
                return null;
            }
            append(result, value, from, value.length(), boundary);
            return result.toString().strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the values of the custom properties of an element.
     *
     * @param inherited    the values of the custom properties of the parent of the element, by name
     * @param declarations the declarations of custom properties for the element, in the order of the cascade:
     *                     a later declaration of a custom property replaces an earlier one
     * @return the values by name: those of the parent, replaced by those of the declarations with their
     *         <code>var()</code> functions substituted. A custom property has no value if its declaration is
     *         <code>initial</code>, refers to a custom property without a value and has no fallback value for
     *         it, or refers to itself, directly or through other custom properties.
     */
    public static Map<String, String> compute(
            Map<String, String> inherited, List<CustomPropertyDeclaration> declarations) {
        Map<String, String> declared = new LinkedHashMap<>();
        for (CustomPropertyDeclaration declaration : declarations) {
            declared.put(declaration.name(), declaration.value());
        }
        Map<String, String> result = new HashMap<>(inherited);
        new Dependencies(declared, result).resolve();
        return Map.copyOf(result);
    }

    /**
     * Finds the custom properties that refer to themselves, and gives the others their values in an order in
     * which a custom property comes after those it refers to. This is the algorithm of Tarjan for the strongly
     * connected components of a graph, without recursion.
     */
    private static final class Dependencies {
        private final Map<String, String> declared;
        private final Map<String, String> result;
        private final Map<String, Integer> index = new HashMap<>();
        private final Map<String, Integer> low = new HashMap<>();
        private final Deque<String> component = new ArrayDeque<>();
        private final Set<String> inComponent = new HashSet<>();
        private final Set<String> selfReferences = new HashSet<>();
        private final Deque<String> path = new ArrayDeque<>();
        private final Deque<Iterator<String>> pending = new ArrayDeque<>();

        Dependencies(Map<String, String> declared, Map<String, String> result) {
            this.declared = declared;
            this.result = result;
        }

        void resolve() {
            for (String name : declared.keySet()) {
                if (!index.containsKey(name)) {
                    visit(name);
                    walk();
                }
            }
        }

        private void walk() {
            while (!path.isEmpty()) {
                String name = path.peek();
                Iterator<String> references = pending.peek();
                if (references.hasNext()) {
                    String reference = references.next();
                    if (!declared.containsKey(reference)) {
                        continue;
                    }
                    if (!index.containsKey(reference)) {
                        visit(reference);
                    } else if (inComponent.contains(reference)) {
                        low.put(name, Math.min(low.get(name), index.get(reference)));
                        if (reference.equals(name)) {
                            selfReferences.add(name);
                        }
                    }
                } else {
                    path.pop();
                    pending.pop();
                    if (low.get(name).equals(index.get(name))) {
                        finishComponent(name);
                    }
                    if (!path.isEmpty()) {
                        String parent = path.peek();
                        low.put(parent, Math.min(low.get(parent), low.get(name)));
                    }
                }
            }
        }

        private void visit(String name) {
            index.put(name, index.size());
            low.put(name, index.get(name));
            component.push(name);
            inComponent.add(name);
            path.push(name);
            List<String> references = isKeyword(declared.get(name)) ? List.of() : references(declared.get(name));
            pending.push(references == null ? List.<String>of().iterator() : references.iterator());
        }

        /**
         * The custom properties from the given one to the top of the stack refer to each other, or it is alone.
         */
        private void finishComponent(String first) {
            List<String> names = new ArrayList<>();
            String name;
            do {
                name = component.pop();
                inComponent.remove(name);
                names.add(name);
            } while (!name.equals(first));
            boolean cycle = names.size() > 1 || selfReferences.contains(first);
            for (String member : names) {
                if (cycle) {
                    result.remove(member);
                } else {
                    setValue(member);
                }
            }
        }

        private void setValue(String name) {
            String value = declared.get(name);
            if (value.equalsIgnoreCase("initial")) {
                result.remove(name);
            } else if (!isKeyword(value)) {
                String substituted = substitute(value, result);
                if (substituted == null) {
                    result.remove(name);
                } else {
                    result.put(name, substituted);
                }
            }
        }

        /** Whether the value is a keyword that every property has. All but initial keep the inherited value. */
        private static boolean isKeyword(String value) {
            return value.equalsIgnoreCase("initial") || value.equalsIgnoreCase("inherit")
                    || value.equalsIgnoreCase("unset") || value.equalsIgnoreCase("revert");
        }
    }

    private static CssTokenizer tokenizer(String value) {
        CssTokenizer tokenizer = new CssTokenizer();
        tokenizer.reset(new StringReader(value));
        return tokenizer;
    }

    private static boolean isVar(Token token, CssTokenizer tokenizer) {
        return token == Token.TK_FUNCTION && tokenizer.text().equalsIgnoreCase(VAR);
    }

    /**
     * Reads the name of the custom property after <code>var(</code>. The current token is then the comma before
     * the fallback value, or the closing parenthesis.
     *
     * @return the name and whether a fallback value follows, or null if there is no name of a custom property,
     *         or something else than a comma or the closing parenthesis after it
     */
    @Nullable
    private static Reference reference(CssTokenizer tokenizer) throws IOException {
        if (nextAfterWhitespace(tokenizer) != Token.TK_IDENT || !tokenizer.text().startsWith("--")) {
            return null;
        }
        String name = CSSParser.processEscapes(tokenizer.text().toCharArray(), 0, tokenizer.length());
        Token token = nextAfterWhitespace(tokenizer);
        if (token != Token.TK_COMMA && token != Token.TK_RPAREN) {
            return null;
        }
        return new Reference(name, token == Token.TK_COMMA);
    }

    private static Token nextAfterWhitespace(CssTokenizer tokenizer) throws IOException {
        Token token = tokenizer.next();
        while (token == Token.TK_S) {
            token = tokenizer.next();
        }
        return token;
    }

    /**
     * Skips a fallback value that is not used. The current token is then the closing parenthesis of its
     * <code>var()</code>.
     *
     * @return false if the value ends before the closing parenthesis
     */
    private static boolean skipFallback(CssTokenizer tokenizer) throws IOException {
        int depth = 0;
        for (Token token = tokenizer.next(); token != Token.TK_EOF; token = tokenizer.next()) {
            switch (token.getType()) {
                case FUNCTION, LBRACE, LBRACKET -> depth++;
                case OTHER -> {
                    if (tokenizer.text().equals("(")) {
                        depth++;
                    }
                }
                case RPAREN, RBRACKET, RBRACE -> {
                    if (depth == 0) {
                        return token == Token.TK_RPAREN;
                    }
                    depth--;
                }
                default -> {
                    // part of the fallback value
                }
            }
        }
        return false;
    }

    /**
     * Adds a part of a text to the result, after a separator if the part is next to a <code>var()</code> and
     * would become one token with the text before it.
     *
     * @return whether the next part is still next to a <code>var()</code>, which it is if this part is empty
     */
    private static boolean append(StringBuilder result, String text, int from, int to, boolean boundary) {
        if (from >= to) {
            return boundary;
        }
        if (boundary && !result.isEmpty()
                && !endsToken(result.charAt(result.length() - 1)) && !startsToken(text.charAt(from))) {
            result.append(SEPARATOR);
        }
        result.append(text, from, to);
        return false;
    }

    /** Whether the character is the end of a token, so that no text after it can be part of the same token. */
    private static boolean endsToken(char c) {
        return Character.isWhitespace(c) || "(),;{}[]".indexOf(c) >= 0;
    }

    /** Whether the character is the start of a token, so that it cannot be part of a token before it. */
    private static boolean startsToken(char c) {
        return Character.isWhitespace(c) || "),;{}[]".indexOf(c) >= 0;
    }
}
