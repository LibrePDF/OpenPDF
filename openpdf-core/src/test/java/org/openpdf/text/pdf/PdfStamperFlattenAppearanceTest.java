package org.openpdf.text.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.openpdf.text.Document;
import org.openpdf.text.Rectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Placement of a field appearance when the field is flattened, see ISO 32000-2, 2020, section 12.5.5. The appearance
 * is drawn with a {@code cm} operator followed by {@code Do}; together with the {@code /Matrix} of the form this is
 * the matrix that maps the appearance to the page.
 */
class PdfStamperFlattenAppearanceTest {

    private static final float LEFT = 100f;
    private static final float BOTTOM = 200f;
    private static final BaseFont FONT = font();

    @Test
    void keepsTheRotationThatTheAppearanceDrawsInItsContent() throws Exception {
        // /MK /R 90, as for a field on a page that is rotated by 90 degrees, but the rotation of the signature is a
        // cm instruction inside the appearance, which has no /Matrix of its own
        byte[] document = signatureDocument(90, null, 20, 200);

        float[] matrix = flattenAndGetAppearanceMatrix(document);

        // the 20 x 200 appearance is drawn onto the 20 x 200 rectangle as it is
        assertMatrix(matrix, 1, 0, 0, 1, LEFT, BOTTOM);
    }

    @ParameterizedTest
    @CsvSource({
            "0, 1, 0, 0, 1, 100, 200",
            "90, 0, 0.1, -10, 0, 300, 200",
            "180, -1, 0, 0, -1, 300, 220",
            "270, 0, -0.1, 10, 0, 100, 220",
    })
    void keepsThePlacementOfATextFieldRotatedByTheMatrixOfItsAppearance(int rotation, float a, float b, float c,
            float d, float e, float f) throws Exception {
        // OpenPDF lays a rotated text field out unrotated in a box of the width and height of the rectangle and
        // rotates it with the /Matrix of the appearance. The expected matrices are the placements of that layout.
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        TextField textField = new TextField(writer,
                new Rectangle(LEFT, BOTTOM, LEFT + 200, BOTTOM + 20), "text");
        textField.setRotation(rotation);
        textField.setText("Hello");
        writer.addAnnotation(textField.getTextField());
        document.close();

        float[] matrix = flattenAndGetAppearanceMatrix(out.toByteArray());

        assertMatrix(matrix, a, b, c, d, e, f);
    }

    @Test
    void scalesAnUnrotatedAppearanceIntoTheRectangle() throws Exception {
        // an appearance of 40 x 400 for a rectangle of 20 x 200
        byte[] document = signatureDocument(0, null, 40, 400);

        float[] matrix = flattenAndGetAppearanceMatrix(document);

        assertMatrix(matrix, 0.5f, 0, 0, 0.5f, LEFT, BOTTOM);
    }

    @Test
    void placesAnAppearanceWhoseBoundingBoxDoesNotStartAtTheOriginByTheCornersOfItsBox() throws Exception {
        // the lower-left corner of the /BBox of the appearance is (-10, -20)
        byte[] document = signatureDocument(0, new Rectangle(-10, -20, 10, 180), 20, 200);

        float[] matrix = flattenAndGetAppearanceMatrix(document);

        // the corners of the box are placed onto the corners of the rectangle
        assertMatrix(matrix, 1, 0, 0, 1, LEFT + 10, BOTTOM + 20);
    }

    @Test
    void scalesTheAppearanceOfTheSelectedStateOfACheckBoxIntoTheRectangle() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        RadioCheckField checkBox = new RadioCheckField(writer,
                new Rectangle(LEFT, BOTTOM, LEFT + 20, BOTTOM + 20), "check", "Yes");
        checkBox.setCheckType(RadioCheckField.TYPE_CHECK);
        checkBox.setChecked(true);
        checkBox.setBackgroundColor(Color.WHITE);
        checkBox.setBorderColor(Color.BLACK);
        writer.addAnnotation(checkBox.getFullField());
        document.close();

        PdfReader sourceReader = new PdfReader(out.toByteArray());
        PdfDictionary widget = sourceReader.getPageN(1).getAsArray(PdfName.ANNOTS).getAsDict(0);
        PdfArray bbox = widget.getAsDict(PdfName.AP).getAsDict(PdfName.N)
                .getAsStream(widget.getAsName(PdfName.AS)).getAsArray(PdfName.BBOX);
        float width = bbox.getAsNumber(2).floatValue() - bbox.getAsNumber(0).floatValue();
        float height = bbox.getAsNumber(3).floatValue() - bbox.getAsNumber(1).floatValue();

        float[] matrix = flattenAndGetAppearanceMatrix(out.toByteArray());

        // the appearance of the selected state is scaled into the 20 x 20 rectangle
        assertMatrix(matrix, 20 / width, 0, 0, 20 / height, LEFT, BOTTOM);
        sourceReader.close();
    }

    /**
     * A signature field in a 20 x 200 rectangle whose appearance rotates by a {@code cm} instruction inside its
     * content and has no /Matrix.
     *
     * @param mkRotation  the value of /MK /R of the field
     * @param boundingBox the /BBox of the appearance, or null for a box of the width and height at the origin
     * @param width       the width of the appearance
     * @param height      the height of the appearance
     */
    private static byte[] signatureDocument(int mkRotation, Rectangle boundingBox, float width, float height)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        document.open();
        PdfFormField signature = PdfFormField.createSignature(writer);
        signature.setWidget(new Rectangle(LEFT, BOTTOM, LEFT + 20, BOTTOM + 200), PdfAnnotation.HIGHLIGHT_NONE);
        signature.setFieldName("Signature1");
        signature.setFlags(PdfAnnotation.FLAGS_PRINT);
        signature.setMKRotation(mkRotation);
        PdfAppearance appearance = PdfAppearance.createAppearance(writer, width, height);
        if (boundingBox != null) {
            appearance.setBoundingBox(boundingBox);
        }
        appearance.saveState();
        // the text is laid out along the x axis and rotated afterwards
        appearance.concatCTM(0, 1, -1, 0, width, 0);
        appearance.setFontAndSize(FONT, 10);
        appearance.setTextMatrix(1, 0, 0, 1, 2, 3);
        appearance.showText("Signature");
        appearance.restoreState();
        signature.setAppearance(PdfAnnotation.APPEARANCE_NORMAL, appearance);
        writer.addAnnotation(signature);
        document.close();
        return out.toByteArray();
    }

    /**
     * Flattens the form and returns the matrix that maps the appearance of the field to the page: the operands of the
     * {@code cm} operator in front of the {@code Do} operator of the form, multiplied by the {@code /Matrix} of the
     * form.
     */
    private static float[] flattenAndGetAppearanceMatrix(byte[] document) throws Exception {
        ByteArrayOutputStream flattened = new ByteArrayOutputStream();
        PdfReader reader = new PdfReader(document);
        PdfStamper stamper = new PdfStamper(reader, flattened);
        stamper.setFormFlattening(true);
        stamper.close();
        reader.close();

        PdfReader flattenedReader = new PdfReader(flattened.toByteArray());
        PdfDictionary xObjects = flattenedReader.getPageN(1).getAsDict(PdfName.RESOURCES)
                .getAsDict(PdfName.XOBJECT);
        PdfContentParser parser = new PdfContentParser(new PRTokeniser(flattenedReader.getPageContent(1)));
        List<PdfObject> operands = new ArrayList<>();
        float[] cm = {1, 0, 0, 1, 0, 0};
        while (parser.parse(operands).size() > 0) {
            String operator = operands.getLast().toString();
            if ("cm".equals(operator)) {
                for (int i = 0; i < 6; i++) {
                    cm[i] = ((PdfNumber) operands.get(i)).floatValue();
                }
            } else if ("Do".equals(operator)) {
                PdfDictionary form = (PdfDictionary) PdfReader.getPdfObject(xObjects.get((PdfName) operands.get(0)));
                PdfArray formMatrix = form.getAsArray(PdfName.MATRIX);
                if (formMatrix == null) {
                    return cm;
                }
                float[] m = new float[6];
                for (int i = 0; i < 6; i++) {
                    m[i] = ((PdfNumber) formMatrix.getPdfObject(i)).floatValue();
                }
                return multiply(cm, m);
            }
        }
        throw new AssertionError("The flattened page does not draw a form");
    }

    /**
     * Multiplies two matrices in PDF notation, the right one is applied first.
     */
    private static float[] multiply(float[] left, float[] right) {
        return new float[]{
                left[0] * right[0] + left[2] * right[1],
                left[1] * right[0] + left[3] * right[1],
                left[0] * right[2] + left[2] * right[3],
                left[1] * right[2] + left[3] * right[3],
                left[0] * right[4] + left[2] * right[5] + left[4],
                left[1] * right[4] + left[3] * right[5] + left[5]};
    }

    private static void assertMatrix(float[] actual, float a, float b, float c, float d, float e, float f) {
        Assertions.assertThat(actual)
                .usingComparatorWithPrecision(1e-4f)
                .containsExactly(a, b, c, d, e, f);
    }

    private static BaseFont font() {
        try {
            return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, false);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
