package org.openpdf.renderer.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfWriter;

/**
 * The renderer logs through {@link System.Logger}, which goes to {@code java.util.logging} by default, under the
 * same logger name as before.
 */
class OpenPdfCorePageRendererLoggingTest {

    @Test
    void skippedOperatorIsLoggedWithItsArguments() throws Exception {
        byte[] pdf = pdfWithContent("12 Tj\n");
        Logger logger = Logger.getLogger(OpenPdfCorePageRenderer.class.getName());
        List<String> messages = new CopyOnWriteArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord logRecord) {
                messages.add(new SimpleFormatter().formatMessage(logRecord));
            }

            @Override
            public void flush() {
                // Nothing is buffered.
            }

            @Override
            public void close() {
                // Nothing to release.
            }
        };
        Level oldLevel = logger.getLevel();
        logger.setLevel(Level.FINE);
        logger.addHandler(handler);
        try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(pdf)) {
            assertThat(renderer.renderPage(1, 72f)).isNotNull();
        } finally {
            logger.removeHandler(handler);
            logger.setLevel(oldLevel);
        }
        assertThat(messages)
                .anySatisfy(message -> assertThat(message)
                        .startsWith("Skipping operator 'Tj' due to: java.lang.ClassCastException")
                        .doesNotContain("{"));
    }

    private static byte[] pdfWithContent(String operators) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document(new Rectangle(PageSize.A6))) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            writer.getDirectContent().setLiteral(operators);
        }
        return out.toByteArray();
    }
}
