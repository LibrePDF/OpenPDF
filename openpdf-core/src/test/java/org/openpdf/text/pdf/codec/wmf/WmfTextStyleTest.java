package org.openpdf.text.pdf.codec.wmf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.Document;
import org.openpdf.text.FontFactory;
import org.openpdf.text.FontFactoryImp;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Text in a WMF image keeps its bold and italic style when the registered font family has only a regular font.
 */
class WmfTextStyleTest {

    private FontFactoryImp fontFactory;

    @BeforeEach
    void registerRegularFontOnly() {
        fontFactory = FontFactory.getFontImp();
        FontFactory.setFontImp(new FontFactoryImp());
        FontFactory.register(getClass().getResource("/fonts/Sarabun/Sarabun-Regular.ttf").toExternalForm());
    }

    @AfterEach
    void restoreFonts() {
        FontFactory.setFontImp(fontFactory);
    }

    @ParameterizedTest
    @CsvSource({"400, 0, false, false", "700, 0, true, false", "400, 1, false, true", "700, 1, true, true"})
    void missingStylesShouldBeSimulated(int weight, int italic, boolean stroked, boolean skewed) throws Exception {
        String content = draw(weight, italic);

        assertThat(content).contains("(Hi)Tj");
        assertThat(content.contains("2 Tr")).as("bold").isEqualTo(stroked);
        assertThat(content.contains("1 0 0.21256 1 ")).as("italic").isEqualTo(skewed);
    }

    private static String draw(int weight, int italic) throws Exception {
        try (Document document = new Document()) {
            PdfWriter writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
            document.open();
            document.newPage();
            PdfTemplate template = writer.getDirectContent().createTemplate(100, 100);
            new MetaDo(new ByteArrayInputStream(wmf(weight, italic)), template).readAll();
            writer.getDirectContent().addTemplate(template, 0, 0);
            writer.setPageEmpty(false);
            return new String(template.getInternalBuffer().toByteArray(), StandardCharsets.ISO_8859_1);
        }
    }

    private static byte[] wmf(int weight, int italic) throws Exception {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        // placeable header
        MetaDo.writeDWord(os, 0x9AC6CDD7);
        for (int word : new int[]{0, 0, 0, 1000, 1000, 1000, 0, 0, 0}) {
            MetaDo.writeWord(os, word);
        }
        // metafile header
        os.write(new byte[18]);
        MetaDo.writeDWord(os, 28);
        MetaDo.writeWord(os, MetaDo.META_CREATEFONTINDIRECT);
        // height, width, escapement, orientation and weight
        for (int word : new int[]{100, 0, 0, 0, weight}) {
            MetaDo.writeWord(os, word);
        }
        os.write(italic);
        os.write(new byte[7]);
        byte[] face = new byte[32];
        byte[] name = "Sarabun".getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(name, 0, face, 0, name.length);
        os.write(face);
        MetaDo.writeDWord(os, 4);
        MetaDo.writeWord(os, MetaDo.META_SELECTOBJECT);
        MetaDo.writeWord(os, 0);
        MetaDo.writeDWord(os, 7);
        MetaDo.writeWord(os, MetaDo.META_TEXTOUT);
        MetaDo.writeWord(os, 2);
        os.write("Hi".getBytes(StandardCharsets.ISO_8859_1));
        MetaDo.writeWord(os, 500);
        MetaDo.writeWord(os, 100);
        // end of file
        MetaDo.writeDWord(os, 3);
        MetaDo.writeWord(os, 0);
        return os.toByteArray();
    }
}
