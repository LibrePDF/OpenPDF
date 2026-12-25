package org.openpdf.pdf;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.PdfXConformanceException;
import org.verapdf.pdfa.flavours.PDFAFlavour;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.openpdf.pdf.TaggedPdfConformanceTest.validate;

/**
 * Validates PDF/A documents that are created from HTML with veraPDF. The documents get their PDF/A conformance
 * with {@link ITextRenderer#setPDFXConformance(int)} and nothing else.
 */
class PdfAConformanceTest {

    private static final String TEXT = "<h1>PDF/A</h1><p>Text with a <a href=\"https://example.com/\">link</a>.</p>";

    static Stream<Arguments> levels() {
        return Stream.of(
                Arguments.of(PDFAFlavour.PDFA_1_B, PdfWriter.PDFA1B),
                Arguments.of(PDFAFlavour.PDFA_1_A, PdfWriter.PDFA1A),
                Arguments.of(PDFAFlavour.PDFA_2_B, PdfWriter.PDFA2B),
                Arguments.of(PDFAFlavour.PDFA_2_U, PdfWriter.PDFA2U),
                Arguments.of(PDFAFlavour.PDFA_2_A, PdfWriter.PDFA2A),
                Arguments.of(PDFAFlavour.PDFA_3_B, PdfWriter.PDFA3B),
                Arguments.of(PDFAFlavour.PDFA_3_U, PdfWriter.PDFA3U),
                Arguments.of(PDFAFlavour.PDFA_3_A, PdfWriter.PDFA3A),
                Arguments.of(PDFAFlavour.PDFA_4, PdfWriter.PDFA4));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("levels")
    void documentConformsToPdfA(PDFAFlavour flavour, int conformance) throws Exception {
        String body = TaggedPdfConformanceTest.body();
        if (conformance == PdfWriter.PDFA1A || conformance == PdfWriter.PDFA1B) {
            // PDF/A-1 does not allow the alpha channel of the image
            body = body.replace("norway.png", opaqueImage());
        }

        byte[] pdf = TaggedPdfTest.render(TaggedPdfTest.html(TaggedPdfConformanceTest.STYLE, body),
                renderer -> renderer.setPDFXConformance(conformance));

        assertThat(validate(pdf, flavour)).isEmpty();
    }

    @Test
    void transparencyConformsToPdfA2b() throws Exception {
        String body = TEXT + """
                <div style="opacity: 0.5; background-color: #0000cc">Half transparent</div>
                <div style="background-color: rgba(0, 0, 200, 0.3)">Colour with an alpha value</div>
                <img src="norway.png" alt="Image with an alpha channel" width="40" height="30"/>""";

        byte[] pdf = TaggedPdfTest.render(TaggedPdfTest.html("", body),
                renderer -> renderer.setPDFXConformance(PdfWriter.PDFA2B));

        assertThat(validate(pdf, PDFAFlavour.PDFA_2_B)).isEmpty();
    }

    @Test
    void transparencyIsRejectedInPdfA1b() {
        String body = TEXT + "<div style=\"opacity: 0.5; background-color: #0000cc\">Half transparent</div>";

        assertThatThrownBy(() -> TaggedPdfTest.render(TaggedPdfTest.html("", body),
                renderer -> renderer.setPDFXConformance(PdfWriter.PDFA1B)))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("Transparency is not allowed");
    }

    @Test
    void imageWithAlphaChannelIsRejectedInPdfA1b() {
        String body = TEXT + "<img src=\"norway.png\" alt=\"Image with an alpha channel\"/>";

        assertThatThrownBy(() -> TaggedPdfTest.render(TaggedPdfTest.html("", body),
                renderer -> renderer.setPDFXConformance(PdfWriter.PDFA1B)))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("SMask");
    }

    @Test
    void fontThatIsNotEmbeddedIsRejected() {
        String html = "<html lang=\"en\"><head><title>PDF/A</title></head><body><p>Standard font</p></body></html>";

        assertThatThrownBy(() -> TaggedPdfTest.render(html,
                renderer -> renderer.setPDFXConformance(PdfWriter.PDFA2B)))
                .isInstanceOf(PdfXConformanceException.class)
                .hasMessageContaining("embedded");
    }

    @Test
    void outputIntentOfTheApplicationIsKept() throws Exception {
        byte[] pdf = TaggedPdfTest.render(TaggedPdfTest.html("", TEXT), renderer -> {
            renderer.setPDFXConformance(PdfWriter.PDFA2B);
            renderer.setListener(new DefaultPDFCreationListener() {
                @Override
                public void preWrite(ITextRenderer iTextRenderer, int pageCount) {
                    try {
                        iTextRenderer.getWriter().setOutputIntents("Custom", null, "http://www.color.org",
                                "sRGB IEC61966-2.1", ICC_Profile.getInstance(ColorSpace.CS_sRGB));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            });
        });

        try (PdfReader reader = new PdfReader(pdf)) {
            PdfArray outputIntents = reader.getCatalog().getAsArray(PdfName.OUTPUTINTENTS);
            assertThat(outputIntents.size()).isEqualTo(1);
            assertThat(outputIntents.getAsDict(0).getAsString(PdfName.OUTPUTCONDITIONIDENTIFIER).toUnicodeString())
                    .isEqualTo("Custom");
        }
        assertThat(validate(pdf, PDFAFlavour.PDFA_2_B)).isEmpty();
    }

    @Test
    void twoDocumentsInOnePdfHaveOneOutputIntent() throws Exception {
        ITextRenderer renderer = TaggedPdfTest.newRenderer();
        renderer.setPDFXConformance(PdfWriter.PDFA2B);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.setDocumentFromString(TaggedPdfTest.html("", TEXT));
        renderer.layout();
        renderer.createPDF(out, false);
        renderer.setDocumentFromString(TaggedPdfTest.html("", "<p>The second document.</p>"));
        renderer.layout();
        renderer.writeNextDocument();
        renderer.finishPDF();

        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            assertThat(reader.getNumberOfPages()).isEqualTo(2);
            assertThat(reader.getCatalog().getAsArray(PdfName.OUTPUTINTENTS).size()).isEqualTo(1);
        }
        assertThat(validate(out.toByteArray(), PDFAFlavour.PDFA_2_B)).isEmpty();
    }

    @Test
    void levelAIsTagged() throws Exception {
        ITextRenderer renderer = new ITextRenderer();
        assertThat(renderer.getPDFXConformance()).isEqualTo(PdfWriter.PDFXNONE);
        renderer.setPDFXConformance(PdfWriter.PDFA2B);
        assertThat(renderer.isTagged()).isFalse();
        renderer.setPDFXConformance(PdfWriter.PDFA2A);
        assertThat(renderer.isTagged()).isTrue();

        byte[] levelB = TaggedPdfTest.render(TaggedPdfTest.html("", TEXT),
                options -> options.setPDFXConformance(PdfWriter.PDFA2B));
        byte[] levelA = TaggedPdfTest.render(TaggedPdfTest.html("", TEXT),
                options -> options.setPDFXConformance(PdfWriter.PDFA2A));

        try (PdfReader reader = new PdfReader(levelB)) {
            assertThat(reader.getCatalog().get(PdfName.STRUCTTREEROOT)).isNull();
        }
        assertThat(TaggedPdfTest.structure(levelA)).isEqualTo("Document(H1 P(Span Link Span))");
    }

    /**
     * Returns an image without an alpha channel, as a data URI.
     */
    private static String opaqueImage() {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(186, 12, 47));
        graphics.fillRect(0, 0, 40, 30);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }
}
