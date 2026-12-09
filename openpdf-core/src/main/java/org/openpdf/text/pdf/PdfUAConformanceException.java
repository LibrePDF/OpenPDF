package org.openpdf.text.pdf;

/**
 * Signals that a document does not meet a requirement of PDF/UA (ISO 14289) that OpenPDF checks.
 *
 * @see PdfWriter#setPDFUAConformance(int)
 */
public class PdfUAConformanceException extends RuntimeException {

    private static final long serialVersionUID = 3417295006281395513L;

    /**
     * Creates a PdfUAConformanceException.
     *
     * @param message the detail message
     */
    public PdfUAConformanceException(String message) {
        super(message);
    }
}
