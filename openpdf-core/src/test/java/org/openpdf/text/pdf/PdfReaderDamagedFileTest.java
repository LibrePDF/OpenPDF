package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.Document;
import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.Paragraph;
import org.openpdf.text.exceptions.InvalidPdfException;

/**
 * Reads damaged documents from a file, see <a href="https://github.com/LibrePDF/OpenPDF/issues/1260">issue 1260</a>.
 */
class PdfReaderDamagedFileTest {

    private static final int PAGES = 12;

    @TempDir
    Path directory;

    @Test
    void pageTreeRootWithoutKidsIsReadFromAFile() throws IOException {
        // OpenPDF 2.0.3 threw an IndexOutOfBoundsException for such a document
        String file = write(document().replace("/Kids", "/Kidz"));
        try (PdfReader reader = new PdfReader(file)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
            assertThat(reader.getPageN(1)).isNotNull();
        }
    }

    @Test
    void pageTreeRootWithoutKidsIsReportedWhenReadPartially() throws IOException {
        String file = write(document().replace("/Kids", "/Kidz"));
        try (PdfReader reader = new PdfReader(new RandomAccessFileOrArray(file), null)) {
            assertInvalidPageTree(reader, 1);
        }
    }

    @Test
    void kidThatIsNotAReferenceIsReportedWhenReadPartially() throws IOException {
        // the root of the page tree has a node with ten pages and a node with two pages
        String document = document();
        int kids = document.lastIndexOf("/Kids[");
        int secondKid = document.indexOf(" R ", kids) + 3;
        int end = document.indexOf(']', kids);
        String file = write(document.substring(0, secondKid) + "null" + " ".repeat(end - secondKid - 4)
                + document.substring(end));
        try (PdfReader reader = new PdfReader(new RandomAccessFileOrArray(file), null)) {
            assertThat(reader.getPageN(10)).isNotNull();
            assertInvalidPageTree(reader, 11);
        }
        try (PdfReader reader = new PdfReader(file)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(10);
        }
    }

    @Test
    void nodeWithKidsThatAreNotAnArrayIsReadAsAPageWhenReadPartially() throws IOException {
        // the first node of the page tree, with ten pages, has a number as kids
        String document = document();
        int kids = document.indexOf("/Kids[");
        int end = document.indexOf(']', kids) + 1;
        String file = write(document.substring(0, kids) + "/Kids 7" + " ".repeat(end - kids - 7)
                + document.substring(end));
        try (PdfReader reader = new PdfReader(new RandomAccessFileOrArray(file), null)) {
            // before, this was a ClassCastException
            assertThat(reader.getPageN(1)).isNotNull();
            assertThat(reader.getPageN(2)).isNotNull();
        }
    }

    @Test
    void crossReferenceOffsetAfterTheEndOfTheFileIsRepaired() throws IOException {
        String document = document();
        String damaged = document.substring(0, document.lastIndexOf("startxref")) + "startxref\n99999999999\n%%EOF\n";
        String file = write(damaged);
        try (PdfReader reader = new PdfReader(file)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(PAGES);
        }
        try (PdfReader reader = new PdfReader(new RandomAccessFileOrArray(file), null)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(PAGES);
        }
        try (PdfReader reader = new PdfReader(damaged.getBytes(StandardCharsets.ISO_8859_1))) {
            assertThat(reader.getNumberOfPages()).isEqualTo(PAGES);
        }
    }

    @Test
    void seekAfterTheEndOfAMappedFileReadsNothing() throws IOException {
        String file = write("abc");
        try (MappedRandomAccessFile mapped = new MappedRandomAccessFile(file, "r")) {
            mapped.seek(1000);
            assertThat(mapped.read()).isEqualTo(-1);
            assertThat(mapped.read(new byte[4], 0, 4)).isEqualTo(-1);
            mapped.seek(2);
            assertThat(mapped.read()).isEqualTo('c');
        }
    }

    @Test
    void seekAfterTheEndReadsNothing() throws IOException {
        String file = write("abc");
        RandomAccessFileOrArray[] sources = {new RandomAccessFileOrArray(file, false, false),
                new RandomAccessFileOrArray(file, false, true),
                new RandomAccessFileOrArray("abc".getBytes(StandardCharsets.ISO_8859_1))};
        for (RandomAccessFileOrArray source : sources) {
            try (source) {
                source.seek(1000);
                assertThat(source.read()).isEqualTo(-1);
                source.seek(5_000_000_000L);
                assertThat(source.read()).isEqualTo(-1);
                assertThatThrownBy(() -> source.seek(-5)).isInstanceOf(IOException.class);
                source.seek(1);
                assertThat(source.read()).isEqualTo('b');
            }
        }
    }

    private static void assertInvalidPageTree(PdfReader reader, int page) {
        assertThatThrownBy(() -> reader.getPageN(page))
                .isInstanceOfSatisfying(ExceptionConverter.class, e ->
                        assertThat(e.getException()).isInstanceOf(InvalidPdfException.class)
                                .hasMessage("The page tree is invalid."));
    }

    private String write(String content) throws IOException {
        Path file = Files.createTempFile(directory, "damaged", ".pdf");
        Files.write(file, content.getBytes(StandardCharsets.ISO_8859_1));
        return file.toString();
    }

    /** Returns a document with a cross-reference table and one page tree node. */
    private static String document() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, output).setCompressionLevel(0);
            document.open();
            for (int page = 1; page <= PAGES; page++) {
                document.add(new Paragraph("Page " + page));
                document.newPage();
            }
        }
        return output.toString(StandardCharsets.ISO_8859_1);
    }
}
