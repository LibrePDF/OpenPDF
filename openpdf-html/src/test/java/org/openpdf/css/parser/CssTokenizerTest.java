package org.openpdf.css.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CssTokenizerTest {

    /** Pieces of CSS that are easy to tokenize wrongly. Random inputs are made of them. */
    private static final String[] PIECES = {
        " ", "\t", "\n", "\r", "\r\n", "\f", "\u000B", "\u2028", "\u0085",
        "a", "Z", "_", "-", "--", "-->", "<!--", "<", "!", "! /* c */ important", "!IMPORTANT", "!importan",
        "/*", "*/", "/* x */", "/**/", "/", "*", "*=", "~=", "|=", "^=", "$=", "|", "~", "^", "$",
        "{", "}", "(", ")", "[", "]", ";", ":", ",", "+", ">", "=", ".", "#", "@", "%", "&", "?", "`",
        "\"", "'", "\"ab\"", "'a\\'b'", "\"a\\\nb\"", "\"\\41\n\"", "\"x\\\r\n\"",
        "\\", "\\41", "\\41 ", "\\0045", "\\000045", "\\0000045", "\\4d", "\\6D", "\\g", "\\G", "\\(", "\\)",
        "\\\"", "\\ ", "\\\n", "\\44eg",
        "0", "12", "1.5", ".5", "5.", "1e5", "007",
        "em", "ex", "px", "PX", "cm", "mm", "in", "pt", "pc", "deg", "rad", "grad", "ms", "s", "hz", "khz", "kHz",
        "url(", "URL(", "url", "rl(", "x(",
        "@import", "@IMPORT", "@page", "@media", "@charset", "@charset ", "@namespace", "@font-face", "@foo",
        "é", "日本", "\uD83D\uDE00", "\u00A0", "\u0000", "\u007F",
        "color: red;", "a > b + c, d { }", "url( \"x.png\" )", "url(a b)", "url(a\\)", "url(a\\))",
    };

    @Test
    void tokenizesLikeTheGeneratedLexerOnRealStyleSheets() throws IOException {
        List<Path> files;
        try (Stream<Path> paths = Stream.concat(Files.walk(Path.of("src/main/resources")),
                Files.walk(Path.of("src/test/resources")))) {
            files = paths.filter(Files::isRegularFile)
                    .filter(path -> path.toString().matches(".*\\.(css|html|xhtml|xml)$"))
                    .toList();
        }

        assertThat(files).hasSizeGreaterThan(10);
        for (Path file : files) {
            String css = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            assertSameTokens(css);
        }
    }

    @Test
    void tokenizesLikeTheGeneratedLexerOnRandomInput() {
        RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(1829);
        for (int i = 0; i < 200_000; i++) {
            StringBuilder css = new StringBuilder();
            int pieces = random.nextInt(1, 12);
            for (int k = 0; k < pieces; k++) {
                css.append(PIECES[random.nextInt(PIECES.length)]);
            }
            assertSameTokens(css.toString());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            12px                  | PX            | 12px
            12PX                  | PX            | 12PX
            1.5em                 | EMS           | 1.5em
            12\\70x               | PX            | 12\\70x
            90deg                 | ANGLE         | 90deg
            50%                   | PERCENTAGE    | 50%
            12foo                 | DIMENSION     | 12foo
            .5                    | NUMBER        | .5
            url( "a b.png" )      | URI           | url( "a b.png" )
            url(a\\))             | URI           | url(a\\))
            url(a                 | FUNCTION      | url(
            rgb(                  | FUNCTION      | rgb(
            -moz-box              | IDENT         | -moz-box
            -->                   | CDC           | -->
            ` {`                  | LBRACE        | ` {`
            `#fff`                | HASH          | #fff
            @import               | IMPORT_SYM    | @import
            @IMPORT               | IMPORT_SYM    | @IMPORT
            `@charset "a";`       | CHARSET_SYM   | `@charset `
            @charset;             | AT_RULE       | @charset
            ! /**/ important      | IMPORTANT_SYM | ! /**/ important
            "unclosed             | INVALID       | "unclosed
            """)
    void firstToken(String css, Token.Type type, String text) throws IOException {
        CssTokenizer tokenizer = new CssTokenizer();
        tokenizer.reset(new StringReader(css));

        Token token = tokenizer.next();

        assertThat(token.getType()).as("type of %s", token).isEqualTo(type);
        assertThat(tokenizer.text()).isEqualTo(text);
    }

    @Test
    void skipsCommentsAndCountsLines() throws IOException {
        CssTokenizer tokenizer = new CssTokenizer();
        tokenizer.reset(new StringReader("a/* one\r\ntwo */\nb\r\nc"));

        List<String> tokens = new ArrayList<>();
        for (Token token = tokenizer.next(); token != Token.TK_EOF; token = tokenizer.next()) {
            tokens.add(tokenizer.line() + ":" + tokenizer.text().strip());
        }

        assertThat(tokens).containsExactly("0:a", "1:", "2:b", "2:", "3:c");
    }

    @Test
    void longStyleSheetIsTokenizedInLinearTime() throws IOException {
        String css = "url(" + "\\".repeat(200_000) + " " + "/*".repeat(100_000) + "\"" + "a".repeat(200_000);
        CssTokenizer tokenizer = new CssTokenizer();
        tokenizer.reset(new StringReader(css));

        int tokens = 0;
        long started = System.nanoTime();
        while (tokenizer.next() != Token.TK_EOF) {
            tokens++;
        }

        assertThat(tokens).isPositive();
        assertThat(System.nanoTime() - started).isLessThan(5_000_000_000L);
    }

    private static void assertSameTokens(String css) {
        assertThat(tokens(css, new CssTokenizer()))
                .as("tokens of %s", css.replace("\n", "\\n").replace("\r", "\\r"))
                .isEqualTo(referenceTokens(css));
    }

    private static List<String> tokens(String css, CssTokenizer tokenizer) {
        tokenizer.reset(new StringReader(css));
        List<String> result = new ArrayList<>();
        try {
            Token token;
            do {
                token = tokenizer.next();
                result.add(token.getName() + " " + tokenizer.line() + " " + tokenizer.text());
            } while (token != Token.TK_EOF && result.size() < 100_000);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return result;
    }

    private static List<String> referenceTokens(String css) {
        JFlexReferenceLexer lexer = new JFlexReferenceLexer(new StringReader(css));
        List<String> result = new ArrayList<>();
        try {
            Token token;
            do {
                token = lexer.yylex();
                String text = token == Token.TK_EOF ? "" : lexer.yytext();
                result.add(token.getName() + " " + lexer.yyline() + " " + text);
            } while (token != Token.TK_EOF && result.size() < 100_000);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return result;
    }
}
