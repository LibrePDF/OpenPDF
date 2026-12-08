package org.openpdf.pdf;

import org.openpdf.resource.XMLResource;
import org.openpdf.text.DocumentException;
import org.openpdf.util.XRRuntimeException;
import org.w3c.dom.Document;

import java.net.URL;

import static java.util.Objects.requireNonNull;

public class Html2Pdf {
    public static byte[] fromClasspathResource(String fileName) {
        URL htmlUrl = requireNonNull(Thread.currentThread().getContextClassLoader().getResource(fileName),
                () -> "Resource not found in classpath: " + fileName);
        return fromUrl(htmlUrl);
    }

    public static byte[] fromUrl(URL html) {
        ITextRenderer renderer = new ITextRenderer();
        renderer.getSharedContext().setMedia("pdf");
        renderer.getSharedContext().setInteractive(false);
        renderer.getSharedContext().getTextRenderer().setSmoothingThreshold(0);

        try {
            Document doc = XMLResource.load(html).getDocument();
            if (doc.getDocumentURI() == null) {
                doc.setDocumentURI(html.toString());
            }
            return renderer.createPDF(doc);
        } catch (DocumentException | XRRuntimeException e) {
            throw new IllegalArgumentException("Failed to parse HTML from " + html, e);
        }
    }
}
