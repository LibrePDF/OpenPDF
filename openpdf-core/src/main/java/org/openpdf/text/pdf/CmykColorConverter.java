package org.openpdf.text.pdf;

import java.awt.Color;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.awt.image.ColorConvertOp;
import java.awt.image.DataBuffer;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Objects;
import javax.imageio.ImageIO;
import org.openpdf.text.BadElementException;
import org.openpdf.text.DocumentException;
import org.openpdf.text.ExceptionConverter;
import org.openpdf.text.Image;

/**
 * Converts RGB colours and images to the CMYK colour space of a printing condition, with the ICC profile of that
 * condition, for example ISOnewspaper26v4 for newspapers or Coated FOGRA39 for offset printing on coated paper.
 * Print production formats such as PDF/X-4 with a CMYK output intent expect the content in that colour space, see
 * {@link #setOutputIntent(PdfWriter, String, String)}.
 * <p>
 * The conversion uses the colour management of the JDK (Little CMS) with the default rendering intent of the profile,
 * usually perceptual. Colours of images are first converted to sRGB, so images with an embedded ICC profile, such as
 * Adobe RGB, are converted correctly.
 * <pre>{@code
 * CmykColorConverter converter = new CmykColorConverter(ICC_Profile.getInstance(newspaperProfileBytes));
 * writer.setPDFXConformance(PdfWriter.PDFX4);
 * document.open();
 * converter.setOutputIntent(writer, "ISOnewspaper26v4", "ISO 12647-3:2013, Newspaper");
 * document.add(converter.toCmykImage(photoBytes));
 * cb.setColorFill(converter.toCmyk(new Color(200, 30, 30)));
 * }</pre>
 */
public class CmykColorConverter {

    private static final int RGB_COMPONENTS = 3;
    private static final int CMYK_COMPONENTS = 4;
    private static final float MAX_USHORT = 65535f;
    private static final int MAX_BYTE = 255;

    private final ICC_Profile profile;
    private final ICC_ColorSpace cmykColorSpace;
    private final ColorSpace srgb = ColorSpace.getInstance(ColorSpace.CS_sRGB);

    /**
     * Creates a converter to the colour space of a CMYK profile.
     *
     * @param cmykProfile the ICC profile of the printing condition
     * @throws IllegalArgumentException if the profile is not a CMYK profile
     */
    public CmykColorConverter(ICC_Profile cmykProfile) {
        Objects.requireNonNull(cmykProfile, "cmykProfile");
        if (cmykProfile.getColorSpaceType() != ColorSpace.TYPE_CMYK) {
            throw new IllegalArgumentException("The ICC profile is not a CMYK profile.");
        }
        this.profile = cmykProfile;
        this.cmykColorSpace = new ICC_ColorSpace(cmykProfile);
    }

    /**
     * Gets the CMYK profile.
     *
     * @return the ICC profile of the printing condition
     */
    public ICC_Profile getProfile() {
        return profile;
    }

    /**
     * Sets the output intent of the document to the CMYK profile of this converter, so that the converted colours are
     * interpreted for the printing condition. For PDF/X the output intent is a {@code GTS_PDFX} intent, for PDF/A a
     * {@code GTS_PDFA1} intent.
     *
     * @param writer                    the writer
     * @param outputConditionIdentifier the identifier of the printing condition, for example
     *                                  {@code ISOnewspaper26v4} or {@code FOGRA39}
     * @param info                      a description of the printing condition, or {@code null}
     * @throws IOException if the profile cannot be written
     */
    public void setOutputIntent(PdfWriter writer, String outputConditionIdentifier, String info)
            throws IOException {
        writer.setOutputIntents(outputConditionIdentifier, null, "http://www.color.org", info, profile);
    }

    /**
     * Converts a colour to CMYK. The alpha value of the colour is kept.
     *
     * @param color the colour, in sRGB
     * @return the colour in the CMYK colour space of the profile
     */
    public CMYKColor toCmyk(Color color) {
        Objects.requireNonNull(color, "color");
        if (color instanceof CMYKColor cmykColor) {
            return cmykColor;
        }
        WritableRaster rgb = Raster.createInterleavedRaster(DataBuffer.TYPE_USHORT, 1, 1, RGB_COMPONENTS, null);
        rgb.setPixel(0, 0, new int[]{color.getRed() * 257, color.getGreen() * 257, color.getBlue() * 257});
        WritableRaster cmyk = Raster.createInterleavedRaster(DataBuffer.TYPE_USHORT, 1, 1, CMYK_COMPONENTS, null);
        new ColorConvertOp(srgb, cmykColorSpace, null).filter(rgb, cmyk);
        int[] values = cmyk.getPixel(0, 0, (int[]) null);
        return new CMYKColor(values[0] / MAX_USHORT, values[1] / MAX_USHORT, values[2] / MAX_USHORT,
                values[3] / MAX_USHORT, color.getAlpha() / (float) MAX_BYTE);
    }

    /**
     * Reads an image file, for example a PNG or JPEG file, and converts it to CMYK.
     *
     * @param imageFile the bytes of the image file
     * @return the image in the CMYK colour space of the profile, with a soft mask if the image has transparency
     * @throws IOException          if the image cannot be read
     * @throws BadElementException  if the image cannot be created
     */
    public Image toCmykImage(byte[] imageFile) throws IOException, BadElementException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageFile));
        if (image == null) {
            throw new IOException("The image format is not supported.");
        }
        return toCmykImage(image);
    }

    /**
     * Converts an image to CMYK.
     *
     * @param image the image
     * @return the image in the CMYK colour space of the profile, with a soft mask if the image has transparency
     * @throws BadElementException if the image cannot be created
     */
    public Image toCmykImage(java.awt.Image image) throws BadElementException {
        BufferedImage source = toBufferedImage(image);
        int width = source.getWidth();
        int height = source.getHeight();
        int[] argb = source.getRGB(0, 0, width, height, null, 0, width);

        byte[] rgb = new byte[argb.length * RGB_COMPONENTS];
        byte[] alpha = new byte[argb.length];
        boolean transparent = false;
        for (int i = 0; i < argb.length; i++) {
            int pixel = argb[i];
            rgb[i * RGB_COMPONENTS] = (byte) (pixel >> 16);
            rgb[i * RGB_COMPONENTS + 1] = (byte) (pixel >> 8);
            rgb[i * RGB_COMPONENTS + 2] = (byte) pixel;
            alpha[i] = (byte) (pixel >>> 24);
            transparent |= (pixel >>> 24) != MAX_BYTE;
        }

        WritableRaster rgbRaster = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, width, height, RGB_COMPONENTS,
                null);
        rgbRaster.setDataElements(0, 0, width, height, rgb);
        WritableRaster cmykRaster = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, width, height,
                CMYK_COMPONENTS, null);
        new ColorConvertOp(srgb, cmykColorSpace, null).filter(rgbRaster, cmykRaster);
        byte[] cmyk = (byte[]) cmykRaster.getDataElements(0, 0, width, height, null);

        Image result = Image.getInstance(width, height, CMYK_COMPONENTS, 8, cmyk);
        if (transparent && source.getTransparency() != Transparency.OPAQUE) {
            Image mask = Image.getInstance(width, height, 1, 8, alpha);
            try {
                mask.makeMask();
                result.setImageMask(mask);
            } catch (DocumentException e) {
                throw new ExceptionConverter(e);
            }
        }
        return result;
    }

    private static BufferedImage toBufferedImage(java.awt.Image image) {
        Objects.requireNonNull(image, "image");
        if (image instanceof BufferedImage bufferedImage) {
            return bufferedImage;
        }
        int width = image.getWidth(null);
        int height = image.getHeight(null);
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("The image is not loaded or has no size.");
        }
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = buffered.createGraphics();
        try {
            g.drawImage(image, 0, 0, null);
        } finally {
            g.dispose();
        }
        return buffered;
    }
}
