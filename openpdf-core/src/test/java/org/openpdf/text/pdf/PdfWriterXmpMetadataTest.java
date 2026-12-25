package org.openpdf.text.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;

class PdfWriterXmpMetadataTest {

    @Test
    void xmpMetadataIsNullBeforeItIsSetOrCreated() {
        PdfWriter writer = PdfWriter.getInstance(new Document(), new ByteArrayOutputStream());

        assertThat(writer.getXmpMetadata()).isNull();
    }

    @Test
    void createdXmpMetadataCanBeReadAndChanged() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, baos);
        document.addTitle("Original title");
        document.open();
        document.add(new Paragraph("Hello World"));

        writer.createXmpMetadata();
        String created = new String(writer.getXmpMetadata(), StandardCharsets.UTF_8);
        assertThat(created).contains("Original title");

        byte[] changed = created.replace("Original title", "Changed title").getBytes(StandardCharsets.UTF_8);
        writer.setXmpMetadata(changed);
        assertThat(writer.getXmpMetadata()).isEqualTo(changed);
        document.close();

        try (PdfReader reader = new PdfReader(baos.toByteArray())) {
            assertThat(new String(reader.getMetadata(), StandardCharsets.UTF_8)).contains("Changed title");
        }
    }
}
