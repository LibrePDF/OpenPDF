package org.openpdf.css.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class CssTokenizerTest {

    /** Pieces of CSS that are easy to tokenize wrongly. Random input is made of them. */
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

    /**
     * The token streams of input that is easy to tokenize wrongly. The generated JFlex lexer that this tokenizer
     * replaced returned the same tokens, which was checked on 200,000 random inputs. The one difference is an
     * identifier that starts with two hyphens, as the name of a custom property does: the lexer did not know it.
     */
    static Stream<Arguments> tokenStreams() {
        return Stream.of(
                arguments("12\\44eg", "ANGLE"),
                arguments("12\\0045m", "EMS"),
                arguments("12\\45 m", "EMS"),
                arguments("12\\G", "DIMENSION"),
                arguments("1.5em 5. 1e5 .5% 7Q", "EMS S NUMBER PERIOD S DIMENSION S PERCENTAGE S DIMENSION"),
                arguments("url(a\\)", "URI"),
                arguments("url(a\\))", "URI"),
                arguments("url( 'x y' ) URL(b)", "URI S URI"),
                arguments("url(a b)", "FUNCTION IDENT S IDENT RPAREN"),
                arguments("a /* x */ { } , b", "IDENT S LBRACE S RBRACE COMMA S IDENT"),
                arguments("! /* c */ important !x", "IMPORTANT_SYM S OTHER IDENT"),
                arguments("\"a\\\nb\" 'c\\'d' \"\\41\nx\" \"open\nz", "STRING S STRING S STRING S INVALID S IDENT"),
                arguments("@charset \"utf-8\"; @charset; @Media @font-face @x-y",
                        "CHARSET_SYM STRING SEMICOLON S AT_RULE SEMICOLON S MEDIA_SYM S FONT_FACE_SYM S AT_RULE"),
                arguments("<!-- a --> -->", "CDO S IDENT S CDC S CDC"),
                arguments("-moz-x(1) -5 --x", "FUNCTION NUMBER RPAREN S MINUS NUMBER S IDENT"),
                arguments("--a:var(--B-1,--c) -- --> --x(", "IDENT COLON FUNCTION IDENT COMMA IDENT RPAREN S IDENT S "
                        + "CDC S FUNCTION"),
                arguments("#\\31 23 # a", "HASH S OTHER S IDENT"),
                arguments("a\u000Bb\\\nc", "IDENT OTHER IDENT OTHER S IDENT"),
                arguments("x\r\ny\rz\fw", "IDENT S IDENT S IDENT S IDENT"),
                arguments("a~=b|=c^=d$=e*=f|g*h", "IDENT INCLUDES IDENT DASHMATCH IDENT PREFIXMATCH IDENT SUFFIXMATCH "
                        + "IDENT SUBSTRINGMATCH IDENT VERTICAL_BAR IDENT ASTERISK IDENT"),
                arguments("\u65e5\u672c \u00e9\\", "IDENT S IDENT OTHER"));
    }

    @ParameterizedTest
    @MethodSource("tokenStreams")
    void tokenStream(String css, String expected) {
        List<String> names = tokens(css).stream().map(token -> token.split(" ")[0]).toList();

        assertThat(String.join(" ", names)).isEqualTo(expected + " EOF");
    }

    @Test
    void randomInputIsTokenizedCompletely() {
        RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(1829);
        for (int i = 0; i < 100_000; i++) {
            StringBuilder css = new StringBuilder();
            int pieces = random.nextInt(1, 12);
            for (int k = 0; k < pieces; k++) {
                css.append(PIECES[random.nextInt(PIECES.length)]);
            }

            List<String> tokens = tokens(css.toString());

            assertThat(tokens).as("tokens of %s", css).hasSizeLessThanOrEqualTo(css.length() + 1)
                    .last().isEqualTo("EOF");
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
            --accent-Color_1 x    | IDENT         | --accent-Color_1
            --1                   | IDENT         | --1
            --\\41 b              | IDENT         | --\\41 b
            --é                   | IDENT         | --é
            var(--a)              | FUNCTION      | var(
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
    void goesBackToAMarkedToken() throws IOException {
        CssTokenizer tokenizer = new CssTokenizer();
        tokenizer.reset(new StringReader("a\n b\r\n/* c */ d"));
        tokenizer.next();
        tokenizer.next();
        assertThat(tokenizer.next()).isEqualTo(Token.TK_IDENT);
        CssTokenizer.Mark mark = tokenizer.mark();
        int position = tokenizer.position();
        List<String> first = new ArrayList<>();
        for (Token token = tokenizer.next(); token != Token.TK_EOF; token = tokenizer.next()) {
            first.add(tokenizer.line() + ":" + tokenizer.text());
        }

        tokenizer.reset(mark);

        assertThat(tokenizer.text()).isEqualTo("b");
        assertThat(tokenizer.line()).isEqualTo(1);
        assertThat(tokenizer.position()).isEqualTo(position).isEqualTo(3);
        assertThat(tokenizer.text(position, position + 1)).isEqualTo("b");
        List<String> second = new ArrayList<>();
        for (Token token = tokenizer.next(); token != Token.TK_EOF; token = tokenizer.next()) {
            second.add(tokenizer.line() + ":" + tokenizer.text());
        }
        assertThat(second).isEqualTo(first).last().isEqualTo("2:d");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            p { color: var(--a) }           | true
            p { color: VAR( --a ) }         | true
            p { width: calc(1px + var(--a)) | true
            p { color: red }                | false
            p { --a: red; color: rgb(1,2,3) | false
            var { color: red }              | false
            p { content: 'var' }            | false
            """)
    void knowsWhetherTheStyleSheetMayReferToACustomProperty(String css, boolean expected) throws IOException {
        CssTokenizer tokenizer = new CssTokenizer();
        tokenizer.reset(new StringReader(css));
        tokenizer.next();

        assertThat(tokenizer.mayHaveVariables()).isEqualTo(expected);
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

    /** The names of the tokens of the CSS, each followed by its line and its text, and EOF at the end. */
    private static List<String> tokens(String css) {
        CssTokenizer tokenizer = new CssTokenizer();
        tokenizer.reset(new StringReader(css));
        List<String> result = new ArrayList<>();
        try {
            for (Token token = tokenizer.next(); token != Token.TK_EOF; token = tokenizer.next()) {
                assertThat(tokenizer.length()).as("length of %s", token).isPositive();
                result.add(token.getName() + " " + tokenizer.line() + " " + tokenizer.text());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        result.add("EOF");
        return result;
    }
}
