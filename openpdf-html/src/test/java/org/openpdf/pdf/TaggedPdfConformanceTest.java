package org.openpdf.pdf;

import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfWriter;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;
import org.verapdf.pdfa.validation.validators.ValidatorFactory;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Validates tagged PDF documents that are created from HTML with veraPDF, for PDF/UA-1 and for PDF/A-2a.
 */
class TaggedPdfConformanceTest {

    private static final String STYLE = """
            @page {
              size: A5;
              margin: 25mm 15mm;
              @top-center { content: element(header); }
              @bottom-right { content: "Page " counter(page) " of " counter(pages); font-family: Arimo; }
            }
            #header { position: running(header); border-bottom: 1px solid black; }
            #fixed { position: fixed; bottom: 0; left: 0; font-size: 7pt; }
            table { border-collapse: collapse; width: 100%; -fs-table-paginate: paginate; }
            th, td { border: 1px solid #888888; padding: 2px; }
            h2::before { content: "\\00a7 "; }
            .note { background-color: #eeeeff; padding: 6px; float: right; width: 30mm; }
            .hidden { display: none; }
            ol { list-style-type: upper-roman; }
            pre { font-family: Arimo; }
            """;

    @Test
    void documentConformsToPdfUa1() throws Exception {
        byte[] pdf = TaggedPdfTest.render(TaggedPdfTest.html(STYLE, body()),
                renderer -> renderer.setPDFUAConformance(PdfWriter.PDFUA1));

        assertThat(validate(pdf, PDFAFlavour.PDFUA_1)).isEmpty();
    }

    @Test
    void documentConformsToPdfUa1AndPdfA2a() throws Exception {
        byte[] pdf = TaggedPdfTest.render(TaggedPdfTest.html(STYLE, body()), renderer -> {
            renderer.setPDFUAConformance(PdfWriter.PDFUA1);
            renderer.setPDFXConformance(PdfWriter.PDFA2A);
            renderer.setListener(new DefaultPDFCreationListener() {
                @Override
                public void preWrite(ITextRenderer iTextRenderer, int pageCount) {
                    try {
                        iTextRenderer.getWriter().setOutputIntents("sRGB IEC61966-2.1", null,
                                "http://www.color.org", "sRGB IEC61966-2.1",
                                ICC_Profile.getInstance(ColorSpace.CS_sRGB));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            });
        });

        assertThat(validate(pdf, PDFAFlavour.PDFUA_1)).isEmpty();
        assertThat(validate(pdf, PDFAFlavour.PDFA_2_A)).isEmpty();
    }

    @Test
    void imageWithoutAlternativeTextIsReported() throws Exception {
        byte[] pdf = TaggedPdfTest.render(
                TaggedPdfTest.html("", "<p><img src=\"norway.png\" width=\"40\" height=\"30\"/></p>"),
                renderer -> renderer.setPDFUAConformance(PdfWriter.PDFUA1));

        // the image is a figure, not an artifact, so that a validator finds the missing alternative text
        assertThat(validate(pdf, PDFAFlavour.PDFUA_1)).singleElement().asString().startsWith("7.3-1");
    }

    private static String body() {
        StringBuilder rows = new StringBuilder();
        for (int i = 1; i <= 60; i++) {
            rows.append("<tr><td>Row ").append(i).append("</td><td>Value <b>").append(i)
                    .append("</b></td><td><a href=\"https://example.com/").append(i).append("\">link ")
                    .append(i).append("</a> and text</td></tr>\n");
        }
        return """
                <div id="header">Running header with a <a href="https://example.com/">link</a></div>
                <div id="fixed">Fixed text</div>
                <h1 id="top">Tagged <em>PDF</em> from HTML</h1>
                <div class="note">Text directly in a floated div, with <b>bold</b> words.</div>
                <p>Plain <i>italic</i> and <b>bold <u>underlined</u></b> text<br/>after a break, see the
                <a href="https://example.com/terms" title="Terms of sale">terms of sale</a> or go
                <a href="#items"><img src="norway.png" alt="To the items" width="20" height="15"/></a>.</p>
                <div class="hidden">Hidden text</div>
                <blockquote>Quoted text.<p>And a paragraph in it.</p></blockquote>
                <pre>preformatted   text
                  second line</pre>
                <img src="norway.png" alt="" width="20" height="15"/>
                <img src="norway.png" alt="Flag of Norway" width="20" height="15"/>
                <p><svg xmlns="http://www.w3.org/2000/svg" width="30" height="30"><title>Red circle</title>
                <circle cx="15" cy="15" r="10" fill="red"/></svg>
                <svg xmlns="http://www.w3.org/2000/svg" width="30" height="30">
                <circle cx="15" cy="15" r="10" fill="blue"/></svg></p>
                <h2 id="items">Items</h2>
                <ol><li>One</li><li>Two <b>bold</b><ul><li>Nested</li></ul> tail text</li></ol>
                <ul style="list-style: none"><li>Item without a marker, with an
                <a href="#top" title="Back to the top">internal link</a></li></ul>
                <dl><dt>Term</dt><dd>Definition</dd></dl>
                <table>
                <caption>Table caption</caption>
                <thead><tr><th>Name</th><th>Value</th><th>Link</th></tr></thead>
                <tfoot><tr><td colspan="3">Table footer</td></tr></tfoot>
                <tbody>
                %s
                <tr><th scope="row">Row header</th><td></td><td rowspan="2">Tall</td></tr>
                <tr><td colspan="2"><p>Paragraph in a cell</p></td></tr>
                </tbody>
                </table>
                <section><h3>Section</h3><article><p lang="nb">Norsk tekst i en artikkel.</p></article></section>
                """.formatted(rows);
    }

    private static List<String> validate(byte[] pdf, PDFAFlavour flavour) throws Exception {
        try (GFModelParser parser = GFModelParser.createModelWithFlavour(new ByteArrayInputStream(pdf), flavour)) {
            PDFAValidator validator = ValidatorFactory.createValidator(flavour, false, 100);
            ValidationResult result = validator.validate(parser);
            return result.getTestAssertions().stream()
                    .filter(assertion -> assertion.getStatus() == TestAssertion.Status.FAILED)
                    .map(assertion -> assertion.getRuleId().getClause() + "-" + assertion.getRuleId().getTestNumber()
                            + ": " + assertion.getMessage())
                    .distinct()
                    .toList();
        }
    }
}
