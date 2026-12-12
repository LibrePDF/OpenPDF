/*
 * Copyright 2026 the OpenPDF contributors.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 */
package org.openpdf.renderer.core;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.TexturePaint;
import java.awt.color.ColorSpace;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.IndexColorModel;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.System.Logger.Level;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.openpdf.text.pdf.CMapAwareDocumentFont;
import org.openpdf.text.pdf.PRIndirectReference;
import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PRTokeniser;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfBoolean;
import org.openpdf.text.pdf.PdfContentParser;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfLiteral;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfNumber;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfString;

/**
 * Renders a single PDF page to a {@link Graphics2D} surface, parsing the page's content stream with
 * {@code openpdf-core}'s {@link PdfContentParser} and dispatching the resulting operators to Java2D drawing calls.
 *
 * <p>This is the {@code openpdf-core}-driven Java2D rasterizer that backs
 * {@link OpenPdfCoreRenderer#renderPage(int, float)}.</p>
 *
 * <h2>Supported operator subset</h2>
 * <ul>
 *   <li>Graphics state: {@code q}, {@code Q}, {@code cm},
 *       {@code gs} (alpha {@code CA}/{@code ca}, line styling
 *       {@code LW}/{@code ML}/{@code LC}/{@code LJ}/{@code D}, stroke-adjust
 *       {@code SA})</li>
 *   <li>Line style: {@code w} (zero-width strokes follow the PDF §8.4.3.2
 *       "one device pixel" hairline rule), {@code J}, {@code j}, {@code M},
 *       {@code d}, {@code i} (flatness, no-op)</li>
 *   <li>Path construction: {@code m}, {@code l}, {@code c}, {@code v}, {@code y},
 *       {@code re}, {@code h}</li>
 *   <li>Path painting: {@code S}, {@code s}, {@code f}, {@code F}, {@code f*},
 *       {@code B}, {@code B*}, {@code b}, {@code b*}, {@code n}</li>
 *   <li>Clipping: {@code W}, {@code W*}</li>
 *   <li>Colors (DeviceGray / DeviceRGB / DeviceCMYK): {@code g}, {@code G},
 *       {@code rg}, {@code RG}, {@code k}, {@code K}, plus color-space-aware
 *       {@code cs}, {@code CS}, {@code sc}, {@code SC}, {@code scn}, {@code SCN}, which also
 *       resolve a named {@code /ColorSpace} resource (ICCBased, CalGray, CalRGB, Lab)</li>
 *   <li>Text state: {@code BT}, {@code ET}, {@code Tf}, {@code Tc}, {@code Tw},
 *       {@code TL}, {@code Tz}, {@code Td}, {@code TD}, {@code Tm}, {@code T*},
 *       {@code Ts} (text rise), {@code Tr} (text rendering mode: fill / stroke /
 *       invisible; clipping modes 4-7 fall back to their non-clipping counterpart)</li>
 *   <li>Text showing: {@code Tj}, {@code TJ}, {@code '}, {@code "}</li>
 *   <li>Marked content / compatibility (no-op): {@code BMC}, {@code BDC},
 *       {@code EMC}, {@code MP}, {@code DP}, {@code BX}, {@code EX}</li>
 *   <li>XObjects ({@code Do}): Form XObjects (recursive content streams with
 *       their own {@code BBox} / {@code Matrix}) and Image XObjects
 *       (JPEG via {@code DCTDecode}, JPEG2000 via {@code JPXDecode} when
 *       supported by {@code ImageIO}, and DeviceGray / DeviceRGB / DeviceCMYK
 *       and Indexed images with 1, 2, 4 or 8 bits per component that are
 *       uncompressed or have Flate, LZW or CCITT fax compression, which
 *       includes the black and white images of scanned documents; Indexed
 *       images are expanded through the palette into their base color space).
 *       An image mask ({@code /ImageMask true}) is painted like a stencil
 *       with the fill color.
 *       An image's {@code /SMask} (soft mask), if present, is decoded as an
 *       8-bit DeviceGray alpha channel and composited onto it. Without a soft
 *       mask, a {@code /Mask} is applied: the pixels in the colour ranges of a
 *       colour key mask, or the pixels that a 1-bit image mask leaves out,
 *       are transparent.</li>
 * </ul>
 *
 * <p>Inline images ({@code BI}/{@code ID}/{@code EI}) are promoted out of the
 * content stream into synthetic Image XObjects during a preprocess pass, then
 * rendered via the same code path as regular Image XObjects. Uncompressed,
 * Flate-decoded and JPEG inline images all work. Shading {@code sh},
 * pattern / shading colors and type 3 font glyph operators are silently
 * ignored. Pages that rely heavily on those features may render with missing
 * content.</p>
 *
 * <h2>Annotations</h2>
 * <p>After the page content stream, each {@code /Annots} entry's normal
 * appearance stream ({@code /AP /N}, resolving an {@code /AS} state name when
 * {@code /N} is a sub-dictionary of states) is rendered at its {@code /Rect}
 * per the PDF §12.5.5 placement algorithm. Hidden/NoView-flagged and Popup
 * annotations, and annotations with no usable appearance stream, are
 * skipped &mdash; no default appearance is synthesized.</p>
 *
 * <h2>Text rendering</h2>
 * <p>For each {@code Tf}-selected font, the renderer pulls the embedded font
 * program ({@code FontFile2}, {@code FontFile3} or {@code FontFile} on the
 * FontDescriptor) out via {@code openpdf-core}'s {@code PdfReader} and hands
 * the bytes to {@link java.awt.Font#createFont}. The resulting AWT font is
 * cached and used to draw glyphs, so subsetted / embedded TrueType fonts
 * render with their own glyph shapes. When no font program is embedded (or
 * loading it fails), the renderer falls back to a generic Java2D family
 * picked by PostScript-name heuristics &mdash; correct shape only by
 * accident, but the glyph widths from the PDF font are still respected.</p>
 *
 * <p>A Type 0 font with the {@code Identity-H} CMap is shown code by code: each
 * two-byte code is a CID, its glyph is placed by the width the PDF font gives
 * it, and for a {@code CIDFontType2} font the glyph is drawn by its index in the
 * embedded TrueType program, found through the {@code CIDToGIDMap}. The tables
 * that a subset leaves out and that Java needs to load the program are added
 * first by {@link TrueTypeTables}.</p>
 *
 * <h2>Coordinates</h2>
 * <p>The PDF user space has its origin at the bottom-left and Y growing up;
 * the {@link Graphics2D} target has its origin at the top-left and Y growing
 * down. The renderer applies an initial transform that flips Y and scales
 * by {@code dpi / 72} so that calling code receives a correctly-oriented
 * image of the requested resolution.</p>
 */
final class OpenPdfCorePageRenderer {

    private static final System.Logger LOG = System.getLogger(OpenPdfCorePageRenderer.class.getName());

    /**
     * Default user-space resolution of a PDF, in DPI.
     */
    private static final float PDF_USER_SPACE_DPI = 72f;

    // ExtGState dictionary keys not pre-defined as PdfName constants in openpdf-core.
    private static final PdfName EXTGS_LW = new PdfName("LW");
    private static final PdfName EXTGS_ML = new PdfName("ML");
    private static final PdfName EXTGS_LC = new PdfName("LC");
    private static final PdfName EXTGS_LJ = new PdfName("LJ");
    private static final PdfName EXTGS_D = new PdfName("D");
    private static final PdfName EXTGS_SA = new PdfName("SA");

    // FontDescriptor entries that may hold an embedded font program, in preference order:
    // FontFile2 (TrueType) is by far the most common in modern PDFs; FontFile3 holds CFF /
    // OpenType subsets which TYPE-1-flagged AWT Font.createFont also accepts in many cases;
    // FontFile is legacy Type 1 (rarely loadable as TRUETYPE_FONT but worth trying).
    private static final List<PdfName> EMBEDDED_FONT_KEYS = List.of(
            PdfName.FONTFILE2, PdfName.FONTFILE3, PdfName.FONTFILE);

    // Color-space identifiers used by imageComponents() and colorSpaceFromName().
    private static final PdfName CS_ICC_BASED = new PdfName("ICCBased");
    private static final PdfName CS_CAL_GRAY = new PdfName("CalGray");
    private static final PdfName CS_CAL_RGB = new PdfName("CalRGB");
    private static final PdfName CS_LAB = new PdfName("Lab");
    private static final PdfName CS_INDEXED = new PdfName("Indexed");
    private static final PdfName CS_N = new PdfName("N");
    private static final Set<PdfName> DEVICE_GRAY_NAMES = Set.of(
            PdfName.DEVICEGRAY, new PdfName("G"), CS_CAL_GRAY);
    private static final Set<PdfName> DEVICE_RGB_NAMES = Set.of(
            PdfName.DEVICERGB, new PdfName("RGB"), CS_CAL_RGB);
    private static final Set<PdfName> DEVICE_CMYK_NAMES = Set.of(
            PdfName.DEVICECMYK, new PdfName("CMYK"));

    private static final int ANNOTATION_FLAG_HIDDEN = 1 << 1; // PDF §12.5.3, bit position 2
    private static final int ANNOTATION_FLAG_NOVIEW = 1 << 5; // PDF §12.5.3, bit position 6
    // Sentinel for "no explicit Lab /WhitePoint" -- callers fall back to a default D50 white
    // point. Using an empty array rather than null avoids null-array returns/fields.
    private static final float[] NO_LAB_WHITE_POINT = new float[0];
    // D50, the reference white point PDF's Lab color space conventionally assumes when a
    // /Lab color space definition omits /WhitePoint (which is technically required, but not
    // every PDF producer bothers to include it).
    private static final float[] DEFAULT_LAB_WHITE_POINT = {0.9642f, 1.0f, 0.8249f};
    private static final ColorSpace CIE_SRGB = ColorSpace.getInstance(ColorSpace.CS_sRGB);

    /**
     * Synthetic XObject-name prefix used for inline images that have been promoted out
     * of the content stream into {@link #inlineImages}. Keeping a clearly distinctive
     * prefix avoids collisions with real {@code /XObject} resource names.
     */
    private static final String INLINE_IMAGE_PREFIX = "__inline_image__";

    /**
     * The number of Form XObjects that can be drawn inside each other. Real documents nest a few
     * levels deep; the limit keeps a long chain of forms from overflowing the stack.
     */
    private static final int MAX_FORM_DEPTH = 32;

    /**
     * The amount of work that is spent on one page: an operator counts as one unit and drawing
     * a Form XObject as {@link #FORM_WORK} units. Forms can draw each other many times, so that
     * a few small forms describe more work than any computer can do. Rendering of a page stops
     * when the limit is reached. A page of a real document stays far below it.
     */
    static final long MAX_PAGE_WORK = 20_000_000L;

    /**
     * The work that drawing a Form XObject counts for, on top of the operators in it.
     */
    private static final int FORM_WORK = 64;

    /**
     * The largest cell of a tiling pattern that is drawn, in pixels. A larger cell is drawn at a
     * lower resolution.
     */
    private static final int MAX_TILE_PIXELS = 4_000_000;

    /**
     * The number of pixels of pattern cells that are kept for one page, so that a pattern that is
     * used again does not have to be drawn again.
     */
    private static final long MAX_CACHED_TILE_PIXELS = 16_000_000L;

    /**
     * The pixels of a pattern cell that count as one unit of work.
     */
    private static final int TILE_PIXELS_PER_WORK = 256;

    private static final Set<String> FILL_COLOR_OPERATORS = Set.of("g", "rg", "k", "cs", "sc", "scn");
    private static final Set<String> STROKE_COLOR_OPERATORS = Set.of("G", "RG", "K", "CS", "SC", "SCN");
    private static final PdfName LENGTH2 = new PdfName("Length2");

    /**
     * The largest JPEG or JPEG 2000 image that is decoded, in pixels. The size of such an image
     * is in its own header, and a file of a few hundred bytes can announce any size. 100 million
     * pixels is a scan of an A3 page at 600 dpi with room to spare, and takes 300 MB as an RGB image.
     */
    static final long MAX_ENCODED_IMAGE_PIXELS = 100_000_000L;

    private final Graphics2D g2;
    private final PdfDictionary resources;
    private final Map<String, CMapAwareDocumentFont> fontCache = new HashMap<>();
    /**
     * Embedded-font program cache keyed by the FontDescriptor's identity. Re-parsing a
     * TrueType program for every {@code Tj} call would be wasteful; a single page can
     * reference the same font hundreds of times. Shared with the nested renderers.
     */
    private final Map<PdfDictionary, Font> awtFontCache;
    /**
     * Decoded inline images, keyed by the synthetic XObject name we substitute into
     * the content stream in place of the original {@code BI...EI} block.
     */
    private final Map<String, BufferedImage> inlineImages = new HashMap<>();
    /**
     * The Form XObjects and appearance streams that are being drawn right now, from the page
     * down to this renderer. Shared with the nested renderers, so that a form that draws itself,
     * directly or through other forms, is not entered again.
     */
    private final Set<PRStream> formsInProgress;
    /**
     * What the renderer of a page and the renderers of its forms have in common.
     */
    private final PageState page;
    /**
     * The transform of the graphics when this renderer started: the coordinate space of the page,
     * form, pattern cell or glyph that it draws. Patterns are placed in this space, whatever the
     * current transformation matrix is when they are used.
     */
    private final AffineTransform baseTransform;
    /**
     * Whether this renderer draws a glyph of a Type 3 font.
     */
    private boolean glyphRenderer;
    /**
     * Whether colour operators are skipped: in a glyph that says it has no colour of its own
     * ({@code d1}) and in the cell of an uncoloured tiling pattern.
     */
    private boolean ignoreColors;

    private final Deque<GState> stateStack = new ArrayDeque<>();
    private final Deque<AffineTransform> ctmStack = new ArrayDeque<>();
    // LinkedList because the PDF clip may be null (no clip), which ArrayDeque rejects.
    private final Deque<Shape> clipStack = new LinkedList<>();
    private GState state;

    private Path2D.Float currentPath = new Path2D.Float();
    // These fields maintain path state across consecutive dispatch() calls and cannot be local.
    @SuppressWarnings("PMD.SingularField")
    private float pathStartX;
    @SuppressWarnings("PMD.SingularField")
    private float pathStartY;
    @SuppressWarnings("PMD.SingularField")
    private float pathCurX;
    @SuppressWarnings("PMD.SingularField")
    private float pathCurY;

    /**
     * Text object state (between {@code BT} and {@code ET}).
     */
    private boolean inTextObject;
    private AffineTransform textMatrix;
    private AffineTransform textLineMatrix;

    private OpenPdfCorePageRenderer(Graphics2D g2, PdfDictionary resources) {
        this(g2, resources, new PageState());
    }

    private OpenPdfCorePageRenderer(Graphics2D g2, PdfDictionary resources, PageState page) {
        this.g2 = g2;
        this.resources = resources;
        this.page = page;
        this.formsInProgress = page.formsInProgress;
        this.awtFontCache = page.awtFonts;
        this.baseTransform = g2.getTransform();
        this.state = new GState();
    }

    /**
     * The state that the renderer of a page shares with the renderers of the forms on it.
     */
    private static final class PageState {

        private final Set<PRStream> formsInProgress = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Map<PdfDictionary, Font> awtFonts = new HashMap<>();
        /**
         * The fonts of the page and its forms by object number, {@code null} for a font that cannot be read.
         */
        private final Map<Integer, CMapAwareDocumentFont> fonts = new HashMap<>();
        /**
         * The Type 3 fonts by object number, {@code null} for a font of another type.
         */
        private final Map<Integer, Type3Font> type3Fonts = new HashMap<>();
        /**
         * The Type 0 fonts with the Identity-H CMap by object number, {@code null} for a font of another kind.
         */
        private final Map<Integer, CidFont> cidFonts = new HashMap<>();
        /**
         * The cells of the coloured tiling patterns that have been drawn.
         */
        private final Map<PRStream, TexturePaint> tiles = new IdentityHashMap<>();
        private long cachedTilePixels;
        private long work;

        /**
         * Counts work against the limit of the page.
         *
         * @param units the amount of work that is about to be done
         * @return {@code false} if the page has used up its work and rendering has to stop
         */
        private boolean spend(int units) {
            if (work > MAX_PAGE_WORK) {
                return false;
            }
            work += units;
            if (work > MAX_PAGE_WORK) {
                LOG.log(Level.WARNING, "Stopped rendering a page that needs more than {0} operations",
                        MAX_PAGE_WORK);
                return false;
            }
            return true;
        }
    }

    /**
     * Renders the given page to {@code g2}, sized to {@code targetWidth x targetHeight} pixels at the requested DPI.
     *
     * @param reader       the open PDF
     * @param pageNumber   1-based page number
     * @param g2           the destination graphics; will be transformed
     * @param targetWidth  destination width in pixels
     * @param targetHeight destination height in pixels
     * @param dpi          target resolution
     * @throws IOException if the page content cannot be read
     */
    static void render(PdfReader reader, int pageNumber, Graphics2D g2,
            int targetWidth, int targetHeight, float dpi) throws IOException {

        PdfDictionary pageDict = reader.getPageN(pageNumber);
        PdfDictionary resources = pageDict == null ? null : pageDict.getAsDict(PdfName.RESOURCES);

        // Background: opaque white, matching legacy behavior.
        g2.setComposite(AlphaComposite.SrcOver);
        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, targetWidth, targetHeight);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        // Snap path coordinates to integer device pixels before stroking. Critical for
        // crisp table borders and other thin axis-aligned hairlines: without it, a
        // 0.5pt border landing at a fractional pixel boundary smears across two rows
        // of antialiased pixels and looks fuzzy / grey.
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,
                RenderingHints.VALUE_STROKE_NORMALIZE);

        // Map PDF user space (origin bottom-left, Y up) to image pixels (origin top-left, Y down),
        // applying page rotation and DPI scaling.
        org.openpdf.text.Rectangle pageSize = reader.getPageSizeWithRotation(pageNumber);
        if (pageSize == null) {
            throw new IOException("Cannot determine the size of page " + pageNumber + ": page does not exist");
        }
        float scale = dpi / PDF_USER_SPACE_DPI;
        int rotation = reader.getPageRotation(pageNumber) % 360;
        if (rotation < 0) {
            rotation += 360;
        }

        AffineTransform initial = new AffineTransform();
        initial.scale(scale, scale);
        // Place origin at bottom-left of the (rotated) page and flip Y so that
        // PDF user space (Y up) maps onto image pixel space (Y down).
        switch (rotation) {
            case 90 -> {
                initial.translate(pageSize.getHeight(), pageSize.getWidth());
                initial.scale(1, -1);
                initial.rotate(Math.toRadians(90));
            }
            case 180 -> {
                initial.translate(pageSize.getWidth(), 0);
                initial.scale(-1, 1);
                initial.translate(0, pageSize.getHeight());
                initial.scale(1, -1);
            }
            case 270 -> {
                initial.rotate(Math.toRadians(-90));
                initial.scale(1, -1);
            }
            default -> {
                initial.translate(0, pageSize.getHeight());
                initial.scale(1, -1);
            }
        }
        g2.transform(initial);

        OpenPdfCorePageRenderer renderer = new OpenPdfCorePageRenderer(g2, resources);
        renderer.processContent(reader.getPageContent(pageNumber));

        // Annotation /Rect coordinates are defined in the same page space "initial" maps to
        // device space. A malformed content stream with unbalanced q/Q (or a top-level cm) can
        // leave g2's transform/clip in an arbitrary state after processContent returns, so reset
        // both explicitly rather than assuming the content stream cleaned up after itself.
        g2.setTransform(initial);
        g2.setClip(null);
        renderer.renderAnnotations(pageDict);
    }

    private void processContent(byte[] contentBytes) throws IOException {
        byte[] sanitized = preprocessInlineImages(contentBytes);
        PdfContentParser parser = new PdfContentParser(new PRTokeniser(sanitized));
        List<PdfObject> operands = new ArrayList<>();
        while (true) {
            List<PdfObject> parsed;
            try {
                parsed = parser.parse(operands);
            } catch (IOException | RuntimeException e) {
                // Malformed token sequence (e.g. unbalanced dict, unknown construct).
                // Stop processing rather than abort the whole page rendering.
                LOG.log(Level.DEBUG, "Aborting content stream early due to: {0}", e.toString());
                return;
            }
            if (parsed.isEmpty() || !page.spend(1)) {
                return;
            }
            PdfLiteral op = (PdfLiteral) parsed.getLast();
            try {
                dispatch(op.toString(), parsed);
            } catch (RuntimeException e) {
                // A malformed operator must not abort the whole page; log for diagnostics.
                LOG.log(Level.DEBUG, "Skipping operator ''{0}'' due to: {1}", op, e);
            }
        }
    }

    /**
     * Walks {@code content} looking for inline-image blocks ({@code BI ... ID ... EI})
     * and rewrites each one into a synthetic {@code /name Do} invocation, with the decoded
     * pixel data stashed in {@link #inlineImages}. Blocks that can't be decoded are
     * dropped from the stream so the rest of the page still parses.
     *
     * <p>{@code PdfContentParser} has no native inline-image handling: the raw image
     * bytes between {@code ID} and {@code EI} would derail tokenization. Promoting them
     * to synthetic XObjects keeps the parser on a well-defined token grammar and lets
     * the rest of the renderer treat them exactly like any other image XObject.</p>
     */
    private byte[] preprocessInlineImages(byte[] content) {
        if (content == null || content.length == 0) {
            return content;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(content.length);
        int i = 0;
        while (i < content.length) {
            int biStart = findToken(content, i, 'B', 'I');
            if (biStart < 0) {
                out.write(content, i, content.length - i);
                break;
            }
            out.write(content, i, biStart - i);
            int idStart = findToken(content, biStart + 2, 'I', 'D');
            if (idStart < 0) {
                break;
            }
            // Dictionary tokens sit between "BI" (exclusive) and "ID" (exclusive).
            byte[] header = Arrays.copyOfRange(content, biStart + 2, idStart);
            int dataStart = idStart + 3; // skip "ID" + one whitespace byte
            int dataEnd = locateInlineImageDataEnd(content, dataStart, header);
            int eiEnd;
            if (dataEnd < 0) {
                // Couldn't locate a valid data end (e.g. malformed JPEG). Drop the
                // rest of the stream rather than risk a runaway parser.
                break;
            }
            // dataEnd points at the whitespace byte before "EI"; advance past "EI".
            eiEnd = dataEnd + 3;
            byte[] data = dataEnd > dataStart
                    ? Arrays.copyOfRange(content, dataStart, dataEnd)
                    : new byte[0];
            String synthName = registerInlineImage(header, data);
            if (synthName != null) {
                String invocation = " /" + synthName + " Do ";
                byte[] subst = invocation.getBytes(StandardCharsets.ISO_8859_1);
                out.write(subst, 0, subst.length);
            }
            i = eiEnd;
        }
        return out.toByteArray();
    }

    /**
     * Parses an inline-image header and decodes the image data, registering the result in
     * {@link #inlineImages}. Returns the synthetic XObject name to substitute into the
     * content stream, or {@code null} if the image couldn't be decoded.
     */
    private String registerInlineImage(byte[] header, byte[] data) {
        try {
            InlineImageHeader hdr = InlineImageHeader.parse(header);
            if (hdr.width <= 0 || hdr.height <= 0) {
                return null;
            }
            // For non-JPEG paths we need a known component count to size the raster;
            // JPEG decode goes through ImageIO which figures it out from the stream.
            if (!hdr.isJpeg() && hdr.components <= 0) {
                return null;
            }
            byte[] decoded = decodeInlineImageData(data, hdr);
            if (decoded == null) {
                return null;
            }
            BufferedImage img = buildImageForComponents(decoded, hdr.width, hdr.height, hdr.components);
            if (img == null) {
                return null;
            }
            String name = INLINE_IMAGE_PREFIX + inlineImages.size();
            inlineImages.put(name, img);
            return name;
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping inline image: {0}", e.toString());
            return null;
        }
    }

    private static byte[] decodeInlineImageData(byte[] data, InlineImageHeader hdr) throws IOException {
        if (hdr.isJpeg()) {
            // ImageIO consumes the JPEG end-to-end; let the caller route via buildJpegInline.
            return data;
        }
        if (hdr.isFlate()) {
            return PdfReader.FlateDecode(data);
        }
        if (hdr.filter == null) {
            return data;
        }
        return null; // Unsupported filter (CCITT, LZW, ...) -- skip.
    }

    private BufferedImage buildImageForComponents(byte[] decoded, int width, int height, int components)
            throws IOException {
        // Synthetic JPEG path: hdr told us to defer to ImageIO.
        if (components == 0) {
            return readEncodedImage(decoded);
        }
        if (!holdsRaster(decoded, width, height, components)) {
            return null;
        }
        return switch (components) {
            case 1 -> buildGrayImage(decoded, width, height);
            case 3 -> buildRgbImage(decoded, width, height);
            case 4 -> buildCmykImage(decoded, width, height);
            default -> null;
        };
    }

    /**
     * Parsed form of an inline-image header dictionary. Only the entries the renderer
     * needs are extracted; everything else is ignored.
     */
    private static final class InlineImageHeader {
        int width;
        int height;
        int bitsPerComponent = 8;
        int components;
        String filter; // null = no filter
        boolean jpeg;

        boolean isJpeg() {
            return jpeg;
        }

        boolean isFlate() {
            return "FlateDecode".equals(filter) || "Fl".equals(filter);
        }

        static InlineImageHeader parse(byte[] header) {
            InlineImageHeader h = new InlineImageHeader();
            List<String> tokens = tokenizeHeader(header);
            for (int i = 0; i + 1 < tokens.size(); i += 2) {
                String key = tokens.get(i);
                String value = tokens.get(i + 1);
                if (!key.startsWith("/")) {
                    return h;
                }
                applyHeaderEntry(h, key.substring(1), value);
            }
            return h;
        }

        private static void applyHeaderEntry(InlineImageHeader h, String key, String value) {
            switch (key) {
                case "W", "Width" -> h.width = parseIntSafe(value);
                case "H", "Height" -> h.height = parseIntSafe(value);
                case "BPC", "BitsPerComponent" -> h.bitsPerComponent = parseIntSafe(value);
                case "CS", "ColorSpace" -> h.components = componentsForAbbreviatedColorSpace(value);
                case "F", "Filter" -> {
                    h.filter = stripLeadingSlash(value);
                    if ("DCT".equals(h.filter) || "DCTDecode".equals(h.filter)
                            || "JPXDecode".equals(h.filter)) {
                        h.jpeg = true;
                        h.components = 0; // signals "let ImageIO decide"
                    }
                }
                default -> {
                    // Ignored: Decode, Mask, ImageMask, Interpolate, DecodeParms, ...
                }
            }
        }

        private static int parseIntSafe(String s) {
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException _) {
                return 0;
            }
        }

        private static String stripLeadingSlash(String s) {
            return s.startsWith("/") ? s.substring(1) : s;
        }

        private static int componentsForAbbreviatedColorSpace(String value) {
            String name = stripLeadingSlash(value);
            return switch (name) {
                case "G", "DeviceGray", "CalGray" -> 1;
                case "RGB", "DeviceRGB", "CalRGB" -> 3;
                case "CMYK", "DeviceCMYK" -> 4;
                default -> 0;
            };
        }
    }

    /**
     * Splits an inline-image header dictionary into whitespace-separated tokens.
     * Arrays in the source (rare but legal) are kept as single bracketed tokens so the
     * key/value pairing stays consistent.
     */
    private static List<String> tokenizeHeader(byte[] header) {
        List<String> tokens = new ArrayList<>();
        int i = 0;
        while (i < header.length) {
            while (i < header.length && isPdfWhitespace(header[i])) {
                i++;
            }
            if (i >= header.length) {
                break;
            }
            int start = i;
            if (header[i] == '[') {
                while (i < header.length && header[i] != ']') {
                    i++;
                }
                if (i < header.length) {
                    i++;
                }
            } else {
                while (i < header.length && !isPdfWhitespace(header[i])) {
                    i++;
                }
            }
            tokens.add(new String(header, start, i - start, StandardCharsets.ISO_8859_1));
        }
        return tokens;
    }

    /**
     * Finds the offset of a two-byte token (e.g. {@code "BI"}) bounded by whitespace.
     */
    private static int findToken(byte[] buf, int from, char c1, char c2) {
        for (int i = from; i < buf.length - 1; i++) {
            if (buf[i] != c1 || buf[i + 1] != c2) {
                continue;
            }
            boolean leftOk = i == 0 || isPdfWhitespace(buf[i - 1]);
            boolean rightOk = i + 2 >= buf.length || isPdfWhitespace(buf[i + 2]);
            if (leftOk && rightOk) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns the index of the whitespace byte preceding the closing {@code EI} for the
     * inline image whose data starts at {@code dataStart}, using filter-aware framing.
     * For JPEG inline images (Filter = DCT / DCTDecode) we scan for the JPEG end-of-image
     * marker {@code FFD9} rather than a whitespace-bounded {@code EI}, since the JPEG
     * payload routinely contains byte sequences that look like {@code EI} by accident.
     * For everything else we fall back to whitespace-bounded {@code EI} search.
     * Returns -1 when no usable end can be found.
     */
    private static int locateInlineImageDataEnd(byte[] buf, int dataStart, byte[] header) {
        if (isJpegInlineHeader(header)) {
            int eoi = findJpegEndOfImage(buf, dataStart);
            if (eoi >= 0) {
                // After FFD9 there should be a single whitespace byte and then "EI".
                int p = eoi + 2;
                while (p < buf.length && isPdfWhitespace(buf[p])) {
                    p++;
                }
                if (p + 1 < buf.length && buf[p] == 'E' && buf[p + 1] == 'I') {
                    return eoi + 2;
                }
                // EI marker not found right after EOI; still treat EOI as end of data.
                return eoi + 2;
            }
        }
        int eiEnd = findEndInlineImage(buf, dataStart);
        return eiEnd < 0 ? -1 : eiEnd - 3;
    }

    /**
     * Cheaply inspects an already-extracted inline-image header for a DCT filter entry
     * without going through the full token parser. Used by the framing detector before
     * we commit to a decode strategy.
     */
    private static boolean isJpegInlineHeader(byte[] header) {
        String s = new String(header, StandardCharsets.ISO_8859_1);
        return s.contains("/DCT") || s.contains("/DCTDecode") || s.contains("/JPXDecode");
    }

    /**
     * Returns the index of the {@code FF} byte of the JPEG end-of-image marker
     * ({@code FFD9}) at or after {@code from}, or -1 if not found.
     */
    private static int findJpegEndOfImage(byte[] buf, int from) {
        for (int i = from; i < buf.length - 1; i++) {
            if (buf[i] == (byte) 0xFF && buf[i + 1] == (byte) 0xD9) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns the index just past the closing {@code EI} of an inline image starting after {@code BI}.
     */
    private static int findEndInlineImage(byte[] buf, int from) {
        for (int i = from; i < buf.length - 1; i++) {
            if (buf[i] != 'E' || buf[i + 1] != 'I') {
                continue;
            }
            boolean leftOk = i > 0 && isPdfWhitespace(buf[i - 1]);
            boolean rightOk = i + 2 >= buf.length || isPdfWhitespace(buf[i + 2]);
            if (leftOk && rightOk) {
                return i + 2;
            }
        }
        return -1;
    }

    private static boolean isPdfWhitespace(byte b) {
        return b == ' ' || b == '\t' || b == '\n' || b == '\r' || b == '\f' || b == 0;
    }

    /**
     * Dispatches one operator. Operands include the trailing operator literal at index size-1.
     */
    private void dispatch(String op, List<PdfObject> operands) {
        if (FILL_COLOR_OPERATORS.contains(op)) {
            if (ignoreColors) {
                return;
            }
            state.fillPattern = null;
        } else if (STROKE_COLOR_OPERATORS.contains(op)) {
            if (ignoreColors) {
                return;
            }
            state.strokePattern = null;
        }
        switch (op) {
            // --- Graphics state ---
            case "q" -> {
                stateStack.push(state);
                ctmStack.push(g2.getTransform());
                clipStack.push(g2.getClip());
                state = new GState(state);
            }
            case "Q" -> {
                if (!stateStack.isEmpty()) {
                    state = stateStack.pop();
                    g2.setTransform(ctmStack.pop());
                    g2.setClip(clipStack.pop());
                }
            }
            case "cm" -> {
                concatCtm(num(operands, 0), num(operands, 1), num(operands, 2),
                        num(operands, 3), num(operands, 4), num(operands, 5));
            }

            // --- Line style ---
            case "w" -> state.lineWidth = num(operands, 0);
            case "J" -> state.lineCap = (int) num(operands, 0);
            case "j" -> state.lineJoin = (int) num(operands, 0);
            case "M" -> state.miterLimit = Math.max(num(operands, 0), 1f);
            case "d" -> applyDashPattern((PdfArray) operands.getFirst(), num(operands, 1));
            case "i" -> {
                // Flatness tolerance: Java2D handles flattening internally.
            }

            // --- Extended graphics state ---
            case "gs" -> {
                if (operands.getFirst() instanceof PdfName extName) {
                    applyExtGState(extName.toString().substring(1));
                }
            }

            // --- Colors ---
            case "g" -> {
                state.fillColorSpace = ColorSpaceKind.GRAY;
                state.fillColor = applyAlpha(gray(num(operands, 0)), state.fillAlpha);
            }
            case "G" -> {
                state.strokeColorSpace = ColorSpaceKind.GRAY;
                state.strokeColor = applyAlpha(gray(num(operands, 0)), state.strokeAlpha);
            }
            case "rg" -> {
                state.fillColorSpace = ColorSpaceKind.RGB;
                state.fillColor = applyAlpha(
                        rgb(num(operands, 0), num(operands, 1), num(operands, 2)), state.fillAlpha);
            }
            case "RG" -> {
                state.strokeColorSpace = ColorSpaceKind.RGB;
                state.strokeColor = applyAlpha(
                        rgb(num(operands, 0), num(operands, 1), num(operands, 2)), state.strokeAlpha);
            }
            case "k" -> {
                state.fillColorSpace = ColorSpaceKind.CMYK;
                state.fillColor = applyAlpha(
                        cmyk(num(operands, 0), num(operands, 1), num(operands, 2), num(operands, 3)),
                        state.fillAlpha);
            }
            case "K" -> {
                state.strokeColorSpace = ColorSpaceKind.CMYK;
                state.strokeColor = applyAlpha(
                        cmyk(num(operands, 0), num(operands, 1), num(operands, 2), num(operands, 3)),
                        state.strokeAlpha);
            }
            case "cs" -> {
                ColorSpaceInfo info = colorSpaceFromName(operands.getFirst());
                state.fillColorSpace = info.kind();
                state.fillLabWhitePoint = info.labWhitePoint();
                state.fillColor = applyAlpha(defaultColorFor(state.fillColorSpace), state.fillAlpha);
            }
            case "CS" -> {
                ColorSpaceInfo info = colorSpaceFromName(operands.getFirst());
                state.strokeColorSpace = info.kind();
                state.strokeLabWhitePoint = info.labWhitePoint();
                state.strokeColor = applyAlpha(defaultColorFor(state.strokeColorSpace), state.strokeAlpha);
            }
            case "sc", "scn" -> {
                state.fillColor = applyAlpha(
                        colorFromOperands(state.fillColorSpace, state.fillLabWhitePoint, operands), state.fillAlpha);
                state.fillPattern = patternFromOperands(operands);
            }
            case "SC", "SCN" -> {
                state.strokeColor = applyAlpha(
                        colorFromOperands(state.strokeColorSpace, state.strokeLabWhitePoint, operands),
                        state.strokeAlpha);
                state.strokePattern = patternFromOperands(operands);
            }

            // --- Path construction ---
            case "m" -> {
                pathCurX = num(operands, 0);
                pathCurY = num(operands, 1);
                pathStartX = pathCurX;
                pathStartY = pathCurY;
                currentPath.moveTo(pathCurX, pathCurY);
            }
            case "l" -> {
                pathCurX = num(operands, 0);
                pathCurY = num(operands, 1);
                currentPath.lineTo(pathCurX, pathCurY);
            }
            case "c" -> {
                currentPath.curveTo(num(operands, 0), num(operands, 1),
                        num(operands, 2), num(operands, 3),
                        num(operands, 4), num(operands, 5));
                pathCurX = num(operands, 4);
                pathCurY = num(operands, 5);
            }
            case "v" -> {
                currentPath.curveTo(pathCurX, pathCurY,
                        num(operands, 0), num(operands, 1),
                        num(operands, 2), num(operands, 3));
                pathCurX = num(operands, 2);
                pathCurY = num(operands, 3);
            }
            case "y" -> {
                currentPath.curveTo(num(operands, 0), num(operands, 1),
                        num(operands, 2), num(operands, 3),
                        num(operands, 2), num(operands, 3));
                pathCurX = num(operands, 2);
                pathCurY = num(operands, 3);
            }
            case "re" -> {
                float x = num(operands, 0);
                float y = num(operands, 1);
                float w = num(operands, 2);
                float h = num(operands, 3);
                currentPath.moveTo(x, y);
                currentPath.lineTo(x + w, y);
                currentPath.lineTo(x + w, y + h);
                currentPath.lineTo(x, y + h);
                currentPath.closePath();
                pathStartX = x;
                pathStartY = y;
                pathCurX = x;
                pathCurY = y;
            }
            case "h" -> {
                currentPath.closePath();
                pathCurX = pathStartX;
                pathCurY = pathStartY;
            }

            // --- Path painting ---
            case "S" -> {
                strokePath();
                resetPath();
            }
            case "s" -> {
                currentPath.closePath();
                strokePath();
                resetPath();
            }
            case "f", "F" -> {
                fillPath(Path2D.WIND_NON_ZERO);
                resetPath();
            }
            case "f*" -> {
                fillPath(Path2D.WIND_EVEN_ODD);
                resetPath();
            }
            case "B" -> {
                fillPath(Path2D.WIND_NON_ZERO);
                strokePath();
                resetPath();
            }
            case "B*" -> {
                fillPath(Path2D.WIND_EVEN_ODD);
                strokePath();
                resetPath();
            }
            case "b" -> {
                currentPath.closePath();
                fillPath(Path2D.WIND_NON_ZERO);
                strokePath();
                resetPath();
            }
            case "b*" -> {
                currentPath.closePath();
                fillPath(Path2D.WIND_EVEN_ODD);
                strokePath();
                resetPath();
            }
            case "n" -> resetPath();

            // --- Clipping ---
            case "W" -> {
                state.pendingClipRule = Path2D.WIND_NON_ZERO;
                state.hasPendingClip = true;
            }
            case "W*" -> {
                state.pendingClipRule = Path2D.WIND_EVEN_ODD;
                state.hasPendingClip = true;
            }

            // --- Text state ---
            case "BT" -> {
                inTextObject = true;
                textMatrix = new AffineTransform();
                textLineMatrix = new AffineTransform();
            }
            case "ET" -> {
                inTextObject = false;
                textMatrix = null;
                textLineMatrix = null;
            }
            case "Tf" -> {
                PdfObject nameOperand = operands.getFirst();
                if (nameOperand instanceof PdfName name) {
                    String fontKey = name.toString().substring(1); // strip leading '/'
                    state.type3Font = lookupType3Font(name);
                    state.font = state.type3Font == null ? lookupFont(fontKey) : null;
                    state.cidFont = state.font == null ? null : lookupCidFont(name);
                }
                state.fontSize = num(operands, 1);
            }
            case "Tc" -> state.charSpacing = num(operands, 0);
            case "Tw" -> state.wordSpacing = num(operands, 0);
            case "TL" -> state.leading = num(operands, 0);
            case "Tz" -> state.horizontalScaling = num(operands, 0) / 100f;
            case "Ts" -> state.textRise = num(operands, 0);
            case "Tr" -> state.renderMode = (int) num(operands, 0);
            case "Td" -> textMoveTo(num(operands, 0), num(operands, 1));
            case "TD" -> {
                state.leading = -num(operands, 1);
                textMoveTo(num(operands, 0), num(operands, 1));
            }
            case "Tm" -> {
                if (textMatrix != null) {
                    textMatrix.setTransform(num(operands, 0), num(operands, 1),
                            num(operands, 2), num(operands, 3),
                            num(operands, 4), num(operands, 5));
                    textLineMatrix.setTransform(textMatrix);
                }
            }
            case "T*" -> textMoveTo(0, -state.leading);

            // --- Text showing ---
            case "Tj" -> showString((PdfString) operands.getFirst());
            case "TJ" -> showTextArray((PdfArray) operands.getFirst());
            case "'" -> {
                textMoveTo(0, -state.leading);
                showString((PdfString) operands.getFirst());
            }
            case "\"" -> {
                state.wordSpacing = num(operands, 0);
                state.charSpacing = num(operands, 1);
                textMoveTo(0, -state.leading);
                showString((PdfString) operands.get(2));
            }

            // --- XObject invocation ---
            case "Do" -> {
                if (operands.getFirst() instanceof PdfName xobjName) {
                    doXObject(xobjName.toString().substring(1));
                }
            }

            // --- Shading ---
            case "sh" -> {
                if (operands.getFirst() instanceof PdfName shadingName) {
                    paintShading(shadingName);
                }
            }

            // --- Glyphs of Type 3 fonts ---
            case "d0" -> {
                // nothing to do
            }
            case "d1" -> {
                // the glyph only describes a shape, which is drawn in the colour of the text
                ignoreColors = glyphRenderer;
            }

            // --- Marked content / compatibility (parsed, no rendering effect) ---
            case "BMC", "BDC", "EMC", "MP", "DP", "BX", "EX" -> {
                // nothing to do
            }

            default -> {
                // Unsupported operator: ignore quietly so partial pages still render.
            }
        }
    }

    // ---------- Path painting helpers ----------

    private void strokePath() {
        BasicStroke stroke = new BasicStroke(
                effectiveLineWidth(),
                state.lineCap, state.lineJoin, state.miterLimit,
                state.dashPattern, state.dashPhase);
        if (state.strokePattern != null) {
            fillWithPattern(stroke.createStrokedShape(currentPath), state.strokePattern, state.strokeAlpha);
            return;
        }
        g2.setColor(state.strokeColor);
        g2.setStroke(stroke);
        g2.draw(currentPath);
    }

    /**
     * Resolves the stroke width to feed to {@link BasicStroke}, honoring the PDF
     * spec rule that {@code w 0} means "one device pixel wide" (§8.4.3.2). A
     * literal {@code 0f} fed to {@code BasicStroke} would draw nothing useful
     * once the CTM scales it up, and very thin user-space widths similarly
     * collapse to nothing after the inverse pixel transform.
     *
     * <p>The minimum width is computed from the current CTM so that the
     * resulting stroke is approximately one device pixel regardless of the
     * page DPI &mdash; without this, table borders rendered with {@code 0 w}
     * would disappear at any reasonable rendering resolution.</p>
     */
    private float effectiveLineWidth() {
        if (state.lineWidth > 0f) {
            return state.lineWidth;
        }
        AffineTransform ctm = g2.getTransform();
        // Use the larger of the X/Y scale factors so that a 1-device-pixel width
        // is preserved under non-uniform scaling. The scaling we care about is
        // |det|^(1/2) for general transforms, but for the common rectilinear
        // case the max of the diagonal magnitudes is the cheap, correct answer.
        double sx = Math.hypot(ctm.getScaleX(), ctm.getShearY());
        double sy = Math.hypot(ctm.getShearX(), ctm.getScaleY());
        double scale = Math.max(sx, sy);
        if (scale <= 0 || Double.isNaN(scale) || Double.isInfinite(scale)) {
            return 1f;
        }
        return (float) (1.0 / scale);
    }

    private void fillPath(int windingRule) {
        Path2D.Float p = (Path2D.Float) currentPath.clone();
        p.setWindingRule(windingRule);
        fillShape(p);
    }

    /**
     * Fills a shape with the fill colour or the fill pattern.
     */
    private void fillShape(Shape shape) {
        if (state.fillPattern != null) {
            fillWithPattern(shape, state.fillPattern, state.fillAlpha);
            return;
        }
        g2.setColor(state.fillColor);
        g2.fill(shape);
    }

    // ---------- Patterns and shadings ----------

    /**
     * A pattern that is used as a colour: the paint in the coordinate space of the pattern, and the
     * transform from that space to the device.
     */
    private record PatternPaint(Paint paint, AffineTransform toDevice) {

    }

    /**
     * Fills a shape with a pattern. The paint is defined in the space of the pattern, which does not
     * depend on the current transformation matrix, so the shape is taken to that space and filled there.
     */
    private void fillWithPattern(Shape shape, PatternPaint pattern, float alpha) {
        AffineTransform saved = g2.getTransform();
        Composite savedComposite = g2.getComposite();
        try {
            Shape onDevice = saved.createTransformedShape(shape);
            Shape inPatternSpace = pattern.toDevice().createInverse().createTransformedShape(onDevice);
            g2.setTransform(pattern.toDevice());
            if (alpha < 1f) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clamp01(alpha)));
            }
            g2.setPaint(pattern.paint());
            g2.fill(inPatternSpace);
        } catch (NoninvertibleTransformException _) {
            LOG.log(Level.DEBUG, "Skipping a pattern whose matrix cannot be inverted");
        } finally {
            g2.setComposite(savedComposite);
            g2.setTransform(saved);
        }
    }

    /**
     * Finds the pattern that the operands of {@code scn} or {@code SCN} name, if they name one.
     *
     * @return the pattern, or {@code null} if the operands are a plain colour or the pattern cannot be drawn
     */
    private PatternPaint patternFromOperands(List<PdfObject> operands) {
        if (operands.size() < 2 || !(operands.get(operands.size() - 2) instanceof PdfName name)
                || resources == null) {
            return null;
        }
        PdfDictionary patterns = resources.getAsDict(PdfName.PATTERN);
        if (patterns == null || !(resolveIndirect(patterns.get(name)) instanceof PdfDictionary pattern)) {
            return null;
        }
        PdfNumber type = pattern.getAsNumber(PdfName.PATTERNTYPE);
        if (type == null) {
            return null;
        }
        AffineTransform toDevice = new AffineTransform(baseTransform);
        toDevice.concatenate(formMatrixOf(pattern));
        Paint paint = null;
        if (type.intValue() == 2) {
            if (resolveIndirect(pattern.get(PdfName.SHADING)) instanceof PdfDictionary shading) {
                paint = ShadingPaints.paintFor(shading);
            }
        } else if (type.intValue() == 1 && pattern instanceof PRStream cell) {
            // an uncoloured pattern gets its colour from the numbers in front of its name
            Color color = colorFromOperandCountOnly(countNumericOperands(operands), operands);
            paint = tilePaint(cell, toDevice, color);
        }
        return paint == null ? null : new PatternPaint(paint, toDevice);
    }

    /**
     * Draws the cell of a tiling pattern into an image and makes a paint that repeats it.
     *
     * @param cell     the pattern
     * @param toDevice the transform from the space of the pattern to the device, which sets the resolution
     * @param color    the colour of an uncoloured pattern
     * @return the paint, or {@code null} if the pattern cannot be drawn
     */
    private Paint tilePaint(PRStream cell, AffineTransform toDevice, Color color) {
        PdfNumber paintType = cell.getAsNumber(PdfName.PAINTTYPE);
        boolean uncolored = paintType != null && paintType.intValue() == 2;
        if (!uncolored && page.tiles.containsKey(cell)) {
            return page.tiles.get(cell);
        }
        PdfArray bbox = cell.getAsArray(PdfName.BBOX);
        PdfNumber xStepNumber = cell.getAsNumber(PdfName.XSTEP);
        PdfNumber yStepNumber = cell.getAsNumber(PdfName.YSTEP);
        if (bbox == null || bbox.size() < 4 || xStepNumber == null || yStepNumber == null) {
            return null;
        }
        float x = Math.min(floatAt(bbox, 0), floatAt(bbox, 2));
        float y = Math.min(floatAt(bbox, 1), floatAt(bbox, 3));
        float boxWidth = Math.abs(floatAt(bbox, 2) - floatAt(bbox, 0));
        float boxHeight = Math.abs(floatAt(bbox, 3) - floatAt(bbox, 1));
        float xStep = Math.abs(xStepNumber.floatValue());
        float yStep = Math.abs(yStepNumber.floatValue());
        double deviceWidth = xStep * Math.hypot(toDevice.getScaleX(), toDevice.getShearY());
        double deviceHeight = yStep * Math.hypot(toDevice.getShearX(), toDevice.getScaleY());
        // written so that a value that is not a number fails the test
        if (!(xStep > 0f && yStep > 0f && boxWidth > 0f && boxHeight > 0f
                && deviceWidth > 0 && deviceHeight > 0
                && deviceWidth < Float.MAX_VALUE && deviceHeight < Float.MAX_VALUE)) {
            return null;
        }
        double reduction = Math.min(1.0, Math.sqrt(MAX_TILE_PIXELS / (deviceWidth * deviceHeight)));
        int width = (int) Math.clamp(Math.ceil(deviceWidth * reduction), 1.0, MAX_TILE_PIXELS);
        // the width is at most MAX_TILE_PIXELS, so the upper limit for the height is at least 1
        int height = (int) Math.clamp(Math.ceil(deviceHeight * reduction), 1.0, (double) MAX_TILE_PIXELS / width);
        if (!page.spend(width * height / TILE_PIXELS_PER_WORK)) {
            return null;
        }
        BufferedImage tile = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D tileGraphics = tile.createGraphics();
        try {
            tileGraphics.setRenderingHints(g2.getRenderingHints());
            tileGraphics.scale(width / xStep, height / yStep);
            tileGraphics.translate(-x, -y);
            tileGraphics.clip(new Rectangle2D.Float(x, y, boxWidth, boxHeight));
            GState initial = new GState();
            if (uncolored) {
                initial.fillColor = color;
                initial.strokeColor = color;
            }
            PdfDictionary cellResources = cell.getAsDict(PdfName.RESOURCES);
            if (!drawContentStream(tileGraphics, cell, cellResources != null ? cellResources : resources,
                    initial, false, uncolored)) {
                return null;
            }
        } finally {
            tileGraphics.dispose();
        }
        TexturePaint paint = new TexturePaint(tile, new Rectangle2D.Float(x, y, xStep, yStep));
        if (!uncolored && page.cachedTilePixels + (long) width * height <= MAX_CACHED_TILE_PIXELS) {
            page.cachedTilePixels += (long) width * height;
            page.tiles.put(cell, paint);
        }
        return paint;
    }

    /**
     * Runs the content stream of a pattern cell or of a glyph with a renderer of its own. The stream
     * counts against the work of the page and cannot be drawn inside itself, like a Form XObject.
     *
     * @param target          the graphics to draw on, with the transform for the stream in place
     * @param stream          the content stream
     * @param streamResources the resources for the stream
     * @param initial         the graphics state to start with
     * @param glyph           whether the stream is a glyph of a Type 3 font
     * @param fixedColors     whether the colour operators of the stream are skipped
     * @return {@code true} if the stream was drawn
     */
    private boolean drawContentStream(Graphics2D target, PRStream stream, PdfDictionary streamResources,
            GState initial, boolean glyph, boolean fixedColors) {
        if (!page.spend(FORM_WORK)) {
            return false;
        }
        if (formsInProgress.size() >= MAX_FORM_DEPTH || !formsInProgress.add(stream)) {
            LOG.log(Level.DEBUG, "Skipping a pattern or glyph that draws itself or is nested too deeply");
            return false;
        }
        try {
            OpenPdfCorePageRenderer nested = new OpenPdfCorePageRenderer(target, streamResources, page);
            nested.state = initial;
            nested.glyphRenderer = glyph;
            nested.ignoreColors = fixedColors;
            nested.processContent(PdfReader.getStreamBytes(stream));
            return true;
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping a pattern or glyph due to: {0}", e.toString());
            return false;
        } finally {
            formsInProgress.remove(stream);
        }
    }

    /**
     * Paints a shading over the whole clipping region, for the {@code sh} operator.
     */
    private void paintShading(PdfName name) {
        PdfDictionary shadings = resources == null ? null : resources.getAsDict(PdfName.SHADING);
        if (shadings == null || !(resolveIndirect(shadings.get(name)) instanceof PdfDictionary shading)) {
            return;
        }
        Paint paint = ShadingPaints.paintFor(shading);
        if (paint == null) {
            return;
        }
        Shape area = g2.getClip();
        if (area == null) {
            // no clipping region: everything, which the graphics cuts down to the image
            area = new Rectangle2D.Float(-1e6f, -1e6f, 2e6f, 2e6f);
        }
        Composite savedComposite = g2.getComposite();
        try {
            if (state.fillAlpha < 1f) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clamp01(state.fillAlpha)));
            }
            g2.setPaint(paint);
            g2.fill(area);
        } finally {
            g2.setComposite(savedComposite);
        }
    }

    private void resetPath() {
        if (state.hasPendingClip) {
            Path2D.Float clip = (Path2D.Float) currentPath.clone();
            clip.setWindingRule(state.pendingClipRule);
            Shape existing = g2.getClip();
            if (existing == null) {
                g2.setClip(clip);
            } else {
                g2.clip(clip);
            }
            state.hasPendingClip = false;
        }
        currentPath = new Path2D.Float();
    }

    private void applyDashPattern(PdfArray array, float phase) {
        if (array == null || array.size() == 0) {
            state.dashPattern = null;
            state.dashPhase = 0f;
            return;
        }
        float[] dash = new float[array.size()];
        boolean allZero = true;
        for (int i = 0; i < array.size(); i++) {
            PdfObject e = array.getPdfObject(i);
            dash[i] = e instanceof PdfNumber n ? Math.max(n.floatValue(), 0f) : 0f;
            if (dash[i] > 0f) {
                allZero = false;
            }
        }
        if (allZero) {
            state.dashPattern = null;
            state.dashPhase = 0f;
        } else {
            state.dashPattern = dash;
            state.dashPhase = phase;
        }
    }

    private void applyExtGState(String name) {
        PdfDictionary dict = resolveExtGStateDict(name);
        if (dict == null) {
            return;
        }
        applyExtGStateAlpha(dict);
        applyExtGStateLineStyle(dict);
    }

    private PdfDictionary resolveExtGStateDict(String name) {
        if (resources == null) {
            return null;
        }
        PdfDictionary gsResources = resources.getAsDict(PdfName.EXTGSTATE);
        if (gsResources == null) {
            return null;
        }
        PdfObject obj = gsResources.get(new PdfName(name));
        PdfObject direct = obj instanceof PRIndirectReference ref ? PdfReader.getPdfObject(ref) : obj;
        return direct instanceof PdfDictionary d ? d : null;
    }

    private void applyExtGStateAlpha(PdfDictionary dict) {
        PdfNumber ca = dict.getAsNumber(PdfName.ca);
        if (ca != null) {
            state.fillAlpha = clamp01(ca.floatValue());
            state.fillColor = applyAlpha(state.fillColor, state.fillAlpha);
        }
        PdfNumber upperCA = dict.getAsNumber(PdfName.CA);
        if (upperCA != null) {
            state.strokeAlpha = clamp01(upperCA.floatValue());
            state.strokeColor = applyAlpha(state.strokeColor, state.strokeAlpha);
        }
    }

    private void applyExtGStateLineStyle(PdfDictionary dict) {
        PdfNumber lw = dict.getAsNumber(EXTGS_LW);
        if (lw != null) {
            state.lineWidth = lw.floatValue();
        }
        PdfNumber ml = dict.getAsNumber(EXTGS_ML);
        if (ml != null) {
            state.miterLimit = Math.max(ml.floatValue(), 1f);
        }
        PdfNumber lc = dict.getAsNumber(EXTGS_LC);
        if (lc != null) {
            state.lineCap = lc.intValue();
        }
        PdfNumber lj = dict.getAsNumber(EXTGS_LJ);
        if (lj != null) {
            state.lineJoin = lj.intValue();
        }
        // /D in an ExtGState dictionary is a two-element array: [dashArray dashPhase].
        // Mirrors the inline `d` operator path.
        PdfArray dashEntry = dict.getAsArray(EXTGS_D);
        if (dashEntry != null && dashEntry.size() == 2) {
            PdfObject pattern = dashEntry.getPdfObject(0);
            PdfObject phase = dashEntry.getPdfObject(1);
            if (pattern instanceof PdfArray patternArray && phase instanceof PdfNumber phaseNum) {
                applyDashPattern(patternArray, phaseNum.floatValue());
            }
        }
        // /SA is the stroke-adjustment flag (PDF spec §8.4.3.4). We don't act on it
        // beyond recording it: Java2D's KEY_STROKE_CONTROL = VALUE_STROKE_NORMALIZE
        // hint is set globally for the page, which is what stroke adjustment does in
        // practice (snap thin axis-aligned strokes to integer device pixels).
        PdfObject sa = dict.get(EXTGS_SA);
        if (sa != null) {
            state.strokeAdjust = sa.toString().equalsIgnoreCase("true");
        }
    }

    private void concatCtm(float a, float b, float c, float d, float e, float f) {
        AffineTransform m = new AffineTransform(a, b, c, d, e, f);
        g2.transform(m);
    }

    // ---------- XObject helpers ----------

    /**
     * Resolves an XObject by its resource name and dispatches to the right
     * sub-renderer (Form or Image). Unknown subtypes are silently ignored.
     */
    private void doXObject(String name) {
        BufferedImage inline = inlineImages.get(name);
        if (inline != null) {
            drawUnitSquareImage(inline);
            return;
        }
        if (resources == null) {
            return;
        }
        PdfDictionary xobjects = resources.getAsDict(PdfName.XOBJECT);
        if (xobjects == null) {
            return;
        }
        PdfObject ref = xobjects.get(new PdfName(name));
        PdfObject resolved = ref instanceof PRIndirectReference ind
                ? PdfReader.getPdfObject(ind) : ref;
        if (!(resolved instanceof PRStream stream)) {
            return;
        }
        PdfName subtype = stream.getAsName(PdfName.SUBTYPE);
        if (PdfName.FORM.equals(subtype)) {
            renderForm(stream);
        } else if (PdfName.IMAGE.equals(subtype)) {
            renderImage(stream);
        }
    }

    /**
     * Renders a Form XObject by parsing its content stream recursively, with
     * the form's own resources (falling back to the parent page's) and any
     * {@code /Matrix} entry applied on top of the current CTM. The current
     * graphics state and CTM are saved and restored around the call so the
     * form's content can't leak out.
     *
     * <p>A form that is already being drawn is skipped, and so is a form that is nested more
     * than {@link #MAX_FORM_DEPTH} levels deep. A form that draws itself would never end.</p>
     */
    private void renderForm(PRStream form) {
        if (!page.spend(FORM_WORK)) {
            return;
        }
        if (formsInProgress.size() >= MAX_FORM_DEPTH || !formsInProgress.add(form)) {
            LOG.log(Level.DEBUG, "Skipping Form XObject that draws itself or is nested too deeply");
            return;
        }
        AffineTransform savedTx = g2.getTransform();
        Shape savedClip = g2.getClip();
        GState savedState = state;
        try {
            state = new GState(state);
            g2.transform(formMatrixOf(form));
            PdfArray bbox = form.getAsArray(PdfName.BBOX);
            if (bbox != null && bbox.size() >= 4) {
                float x = floatAt(bbox, 0);
                float y = floatAt(bbox, 1);
                float w = floatAt(bbox, 2) - x;
                float h = floatAt(bbox, 3) - y;
                if (w > 0 && h > 0) {
                    g2.clip(new Rectangle2D.Float(x, y, w, h));
                }
            }
            PdfDictionary formResources = form.getAsDict(PdfName.RESOURCES);
            PdfDictionary effective = formResources != null ? formResources : resources;
            OpenPdfCorePageRenderer nested = new OpenPdfCorePageRenderer(g2, effective, page);
            nested.state = state;
            byte[] body = PdfReader.getStreamBytes(form);
            nested.processContent(body);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping Form XObject due to: {0}", e.toString());
        } finally {
            formsInProgress.remove(form);
            state = savedState;
            g2.setTransform(savedTx);
            g2.setClip(savedClip);
        }
    }

    /**
     * Reads a stream's {@code /Matrix} entry (a Form XObject or annotation appearance stream),
     * or the identity transform if absent/malformed.
     */
    private static AffineTransform formMatrixOf(PdfDictionary form) {
        PdfArray matrix = form.getAsArray(PdfName.MATRIX);
        if (matrix == null || matrix.size() < 6) {
            return new AffineTransform();
        }
        return new AffineTransform(
                floatAt(matrix, 0), floatAt(matrix, 1),
                floatAt(matrix, 2), floatAt(matrix, 3),
                floatAt(matrix, 4), floatAt(matrix, 5));
    }

    // ---------- Annotation appearance streams ----------

    /**
     * Renders each page annotation's normal appearance stream ({@code /AP /N}), positioned per
     * PDF §12.5.5's Rect/BBox/Matrix algorithm. Annotations without a usable appearance stream
     * (no {@code /AP}, or a missing {@code /AS} into a sub-dictionary of states) are skipped
     * rather than synthesized &mdash; e.g. a checkbox's "Off" vs "Yes" appearance, or a Link's
     * usually-invisible default border, are exactly what {@code /AP} is meant to capture, so
     * there's no reasonable fallback to draw when it's absent.
     */
    private void renderAnnotations(PdfDictionary pageDict) {
        PdfArray annots = pageDict == null ? null : pageDict.getAsArray(PdfName.ANNOTS);
        if (annots == null) {
            return;
        }
        for (PdfObject annotObj : annots.getElements()) {
            PdfObject direct = annotObj instanceof PRIndirectReference ref
                    ? PdfReader.getPdfObject(ref) : annotObj;
            if (direct instanceof PdfDictionary annotDict) {
                renderAnnotation(annotDict);
            }
        }
    }

    private void renderAnnotation(PdfDictionary annot) {
        if (isHiddenOrNoView(annot) || PdfName.POPUP.equals(annot.getAsName(PdfName.SUBTYPE))) {
            return;
        }
        PRStream appearance = normalAppearanceOf(annot);
        if (appearance == null) {
            return;
        }
        PdfArray rect = annot.getAsArray(PdfName.RECT);
        if (rect == null || rect.size() < 4) {
            return;
        }
        AffineTransform placement = appearancePlacementTransform(appearance, rect);
        if (placement == null) {
            return;
        }
        AffineTransform savedTx = g2.getTransform();
        Shape savedClip = g2.getClip();
        try {
            g2.transform(placement);
            renderForm(appearance);
        } catch (RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping annotation appearance due to: {0}", e.toString());
        } finally {
            g2.setTransform(savedTx);
            g2.setClip(savedClip);
        }
    }

    private static boolean isHiddenOrNoView(PdfDictionary annot) {
        PdfNumber flags = annot.getAsNumber(PdfName.F);
        if (flags == null) {
            return false;
        }
        int f = flags.intValue();
        return (f & ANNOTATION_FLAG_HIDDEN) != 0 || (f & ANNOTATION_FLAG_NOVIEW) != 0;
    }

    /**
     * Resolves an annotation's {@code /AP /N} entry to a concrete appearance stream. {@code /N}
     * is either directly a stream (the common case) or a sub-dictionary of named appearance
     * states (e.g. a checkbox's {@code /Yes} / {@code /Off}), selected by the annotation's
     * {@code /AS} name.
     */
    private static PRStream normalAppearanceOf(PdfDictionary annot) {
        PdfDictionary apDict = annot.getAsDict(PdfName.AP);
        if (apDict == null) {
            return null;
        }
        PdfObject direct = resolveIndirect(apDict.get(PdfName.N));
        if (direct instanceof PRStream stream) {
            return stream;
        }
        if (!(direct instanceof PdfDictionary states)) {
            return null;
        }
        PdfName stateName = annot.getAsName(PdfName.AS);
        if (stateName == null) {
            return null;
        }
        PdfObject state = resolveIndirect(states.get(stateName));
        return state instanceof PRStream stream ? stream : null;
    }

    private static PdfObject resolveIndirect(PdfObject obj) {
        return obj instanceof PRIndirectReference ref ? PdfReader.getPdfObject(ref) : obj;
    }

    /**
     * Computes the transform that positions an annotation's appearance stream per PDF §12.5.5:
     * the stream's own {@code /BBox} corners are mapped through its {@code /Matrix} and reduced
     * to their axis-aligned bounding box, which is then scaled/translated (independently in X
     * and Y, no rotation) to align with the annotation's {@code /Rect}. {@link #renderForm}
     * applies {@code /Matrix} itself when it subsequently renders the stream, so this transform
     * only supplies that alignment step, not {@code /Matrix} again.
     *
     * @return the placement transform, or {@code null} if the stream has no usable {@code /BBox}
     */
    private static AffineTransform appearancePlacementTransform(PRStream appearance, PdfArray rect) {
        PdfArray bbox = appearance.getAsArray(PdfName.BBOX);
        if (bbox == null || bbox.size() < 4) {
            return null;
        }
        double[] corners = {
                floatAt(bbox, 0), floatAt(bbox, 1),
                floatAt(bbox, 2), floatAt(bbox, 1),
                floatAt(bbox, 2), floatAt(bbox, 3),
                floatAt(bbox, 0), floatAt(bbox, 3),
        };
        formMatrixOf(appearance).transform(corners, 0, corners, 0, 4);
        double tx0 = Math.min(Math.min(corners[0], corners[2]), Math.min(corners[4], corners[6]));
        double tx1 = Math.max(Math.max(corners[0], corners[2]), Math.max(corners[4], corners[6]));
        double ty0 = Math.min(Math.min(corners[1], corners[3]), Math.min(corners[5], corners[7]));
        double ty1 = Math.max(Math.max(corners[1], corners[3]), Math.max(corners[5], corners[7]));

        float rx0 = Math.min(floatAt(rect, 0), floatAt(rect, 2));
        float ry0 = Math.min(floatAt(rect, 1), floatAt(rect, 3));
        float rx1 = Math.max(floatAt(rect, 0), floatAt(rect, 2));
        float ry1 = Math.max(floatAt(rect, 1), floatAt(rect, 3));

        double sx = tx1 != tx0 ? (rx1 - rx0) / (tx1 - tx0) : 1;
        double sy = ty1 != ty0 ? (ry1 - ry0) / (ty1 - ty0) : 1;

        AffineTransform placement = new AffineTransform();
        placement.translate(rx0, ry0);
        placement.scale(sx, sy);
        placement.translate(-tx0, -ty0);
        return placement;
    }

    /**
     * Renders an Image XObject under the current CTM. The image occupies the
     * unit square (0,0)-(1,1) in user space, per the PDF spec, with the CTM
     * supplying the actual placement/size.
     */
    private void renderImage(PRStream image) {
        BufferedImage img = decodeImage(image);
        if (img == null) {
            return;
        }
        drawUnitSquareImage(reduceBilevelImage(img));
    }

    /**
     * Makes an image of one bit per pixel smaller when it is drawn at less than half its size, which is how a
     * scanned page of 300 or 600 dpi is shown on a screen. Every pixel of the result is the average of the block
     * of pixels that it stands for, so thin lines and small text become grey and stay readable. Java2D would pick
     * one pixel of every block, which drops lines and breaks up letters.
     */
    private BufferedImage reduceBilevelImage(BufferedImage img) {
        if (img.getType() != BufferedImage.TYPE_BYTE_BINARY || img.getColorModel().getPixelSize() != 1) {
            return img;
        }
        // the image fills the unit square, so these are its width and height on the device
        AffineTransform transform = g2.getTransform();
        double deviceWidth = Math.hypot(transform.getScaleX(), transform.getShearY());
        double deviceHeight = Math.hypot(transform.getShearX(), transform.getScaleY());
        int width = img.getWidth();
        int height = img.getHeight();
        int factor = (int) Math.min(width / Math.max(deviceWidth, 1d), height / Math.max(deviceHeight, 1d));
        if (factor < 2) {
            return img;
        }
        int zero = img.getColorModel().getRGB(0);
        int one = img.getColorModel().getRGB(1);
        int outWidth = (width + factor - 1) / factor;
        int outHeight = (height + factor - 1) / factor;
        BufferedImage out = new BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_ARGB);
        byte[] bits = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        int rowBytes = (width + 7) / 8;
        int[] ones = new int[outWidth];
        for (int outY = 0; outY < outHeight; outY++) {
            Arrays.fill(ones, 0);
            int rows = Math.min(factor, height - outY * factor);
            for (int y = outY * factor; y < outY * factor + rows; y++) {
                int row = y * rowBytes;
                for (int x = 0; x < width; x++) {
                    ones[x / factor] += (bits[row + (x >> 3)] >> (7 - (x & 7))) & 1;
                }
            }
            for (int outX = 0; outX < outWidth; outX++) {
                int total = rows * Math.min(factor, width - outX * factor);
                out.setRGB(outX, outY, blend(zero, one, ones[outX] / (float) total));
            }
        }
        return out;
    }

    /**
     * Mixes two colours with alpha.
     *
     * @param share the share of the second colour, from 0 to 1
     */
    private static int blend(int first, int second, float share) {
        float firstAlpha = (first >>> 24) * (1f - share);
        float secondAlpha = (second >>> 24) * share;
        float alpha = firstAlpha + secondAlpha;
        if (alpha <= 0f) {
            return 0;
        }
        int argb = Math.round(alpha) << 24;
        for (int shift = 16; shift >= 0; shift -= 8) {
            float channel = (((first >> shift) & 0xFF) * firstAlpha + ((second >> shift) & 0xFF) * secondAlpha) / alpha;
            argb |= Math.round(channel) << shift;
        }
        return argb;
    }

    /**
     * Draws a decoded image into the standard PDF image area: the (0,0)-(1,1) unit
     * square in user space, with the CTM supplying placement/size. Honors the current
     * fill alpha; saves and restores the {@link Graphics2D} transform.
     */
    private void drawUnitSquareImage(BufferedImage img) {
        AffineTransform saved = g2.getTransform();
        try {
            // PDF images map (0,0)-(1,1) in user space to the full image, with Y running up.
            // Java2D draws top-to-bottom, so we translate up by 1 and flip Y back.
            g2.translate(0, 1);
            g2.scale(1.0 / img.getWidth(), -1.0 / img.getHeight());
            Composite saveComposite = null;
            if (state.fillAlpha < 1f) {
                saveComposite = g2.getComposite();
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, state.fillAlpha));
            }
            try {
                g2.drawImage(img, 0, 0, null);
            } finally {
                if (saveComposite != null) {
                    g2.setComposite(saveComposite);
                }
            }
        } finally {
            g2.setTransform(saved);
        }
    }

    private BufferedImage decodeImage(PRStream stream) {
        PdfNumber widthN = stream.getAsNumber(PdfName.WIDTH);
        PdfNumber heightN = stream.getAsNumber(PdfName.HEIGHT);
        if (widthN == null || heightN == null) {
            return null;
        }
        int width = widthN.intValue();
        int height = heightN.intValue();
        if (width <= 0 || height <= 0) {
            return null;
        }
        BufferedImage base = decodeBaseImage(stream, width, height);
        if (base == null) {
            return null;
        }
        return applyMasks(base, stream);
    }

    /**
     * Makes the masked parts of an image transparent. An image has at most one mask that is used: a
     * {@code /SMask} (soft mask) takes the place of a {@code /Mask} (PDF §8.9.6.1). A {@code /Mask}
     * is an array of colour ranges (colour key masking, §8.9.6.4) or an image mask of one bit per
     * pixel (explicit masking, §8.9.6.3). Returns {@code base} unchanged when the image has no mask,
     * or the mask cannot be read.
     */
    private BufferedImage applyMasks(BufferedImage base, PRStream imageStream) {
        if (direct(imageStream.get(PdfName.SMASK)) instanceof PRStream) {
            return applySoftMask(base, imageStream);
        }
        PdfObject mask = direct(imageStream.get(PdfName.MASK));
        try {
            if (mask instanceof PdfArray ranges) {
                return applyColorKeyMask(base, imageStream, ranges);
            }
            if (mask instanceof PRStream maskStream) {
                return applyStencilMask(base, maskStream);
            }
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping Mask due to: {0}", e.toString());
        }
        return base;
    }

    private static PdfObject direct(PdfObject object) {
        return object instanceof PRIndirectReference ref ? PdfReader.getPdfObject(ref) : object;
    }

    /**
     * Colour key masking (PDF §8.9.6.4): {@code ranges} holds a minimum and a maximum for every
     * colour component, and a pixel whose components are all in their range is not painted. The
     * ranges are compared with the samples of the image as they are stored, before they are
     * converted to a colour, so for an Indexed image they are a range of palette indices. This
     * supports the images whose samples are read here: 1, 2, 4 or 8 bits per component, not JPEG or
     * JPEG 2000, whose samples are changed by the compression and which the PDF specification
     * advises against for this kind of mask.
     */
    private BufferedImage applyColorKeyMask(BufferedImage base, PRStream imageStream, PdfArray ranges)
            throws IOException {
        PdfObject filterObj = imageStream.get(PdfName.FILTER);
        int bpc = readBitsPerComponent(imageStream);
        if (hasFilter(filterObj, PdfName.DCTDECODE) || hasFilter(filterObj, PdfName.JPXDECODE)
                || (bpc != 8 && !isPackedDepth(bpc))) {
            return base;
        }
        PdfObject colorSpace = imageStream.get(PdfName.COLORSPACE);
        int components = asIndexedColorSpace(colorSpace) != null ? 1 : imageComponents(colorSpace);
        int width = base.getWidth();
        int height = base.getHeight();
        if (components <= 0 || ranges.size() != 2 * components) {
            return base;
        }
        int[] limits = new int[2 * components];
        for (int i = 0; i < limits.length; i++) {
            if (!(ranges.getDirectObject(i) instanceof PdfNumber limit)) {
                return base;
            }
            limits[i] = limit.intValue();
        }
        byte[] samples = PdfReader.getStreamBytes(imageStream);
        if (bpc != 8) {
            // the ranges are compared with the samples as they are stored, so they are not scaled
            samples = unpackSamples(samples, width, height, components, bpc, false);
        }
        if (samples == null || !holdsRaster(samples, width, height, components)) {
            return base;
        }
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int offset = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean masked = isInRanges(samples, offset, components, limits);
                offset += components;
                out.setRGB(x, y, masked ? 0 : 0xFF000000 | base.getRGB(x, y));
            }
        }
        return out;
    }

    private static boolean isInRanges(byte[] samples, int offset, int components, int[] limits) {
        for (int c = 0; c < components; c++) {
            int sample = samples[offset + c] & 0xFF;
            if (sample < limits[2 * c] || sample > limits[2 * c + 1]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Explicit masking (PDF §8.9.6.3): {@code maskStream} is an image mask of one bit per pixel, with
     * rows that start at a byte boundary. A pixel of the image is painted where the mask has a 0 and
     * is not painted where it has a 1, or the other way round with a {@code /Decode} array of
     * {@code [1 0]}. The mask need not have the size of the image; it is scaled to it with the
     * nearest neighbour. A mask with a compression that {@link PdfReader#getStreamBytes(PRStream)}
     * does not read, which is JBIG2, is not applied.
     */
    private BufferedImage applyStencilMask(BufferedImage base, PRStream maskStream) throws IOException {
        PdfNumber maskWidthN = maskStream.getAsNumber(PdfName.WIDTH);
        PdfNumber maskHeightN = maskStream.getAsNumber(PdfName.HEIGHT);
        PdfNumber bpcN = maskStream.getAsNumber(PdfName.BITSPERCOMPONENT);
        // the bits per component of an image mask is 1, also when the entry is left out
        if (maskWidthN == null || maskHeightN == null || (bpcN != null && bpcN.intValue() != 1)) {
            return base;
        }
        int maskWidth = maskWidthN.intValue();
        int maskHeight = maskHeightN.intValue();
        if (maskWidth <= 0 || maskHeight <= 0) {
            return base;
        }
        byte[] bits = PdfReader.getStreamBytes(maskStream);
        long rowBytes = ((long) maskWidth + 7) / 8;
        // the size in the dictionary is checked against the data, which is what was really read
        if (rowBytes * maskHeight > bits.length) {
            return base;
        }
        // with the default /Decode [0 1] a sample of 1 is masked out; [1 0] turns this around
        int maskedBit = 1;
        PdfArray decode = maskStream.getAsArray(PdfName.DECODE);
        if (decode != null && decode.size() == 2 && decode.getDirectObject(0) instanceof PdfNumber first
                && first.intValue() == 1) {
            maskedBit = 0;
        }
        int width = base.getWidth();
        int height = base.getHeight();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            int my = maskHeight == height ? y : (int) ((long) y * maskHeight / height);
            int row = (int) (my * rowBytes);
            for (int x = 0; x < width; x++) {
                int mx = maskWidth == width ? x : (int) ((long) x * maskWidth / width);
                int bit = (bits[row + (mx >> 3)] >> (7 - (mx & 7))) & 1;
                out.setRGB(x, y, bit == maskedBit ? 0 : 0xFF000000 | base.getRGB(x, y));
            }
        }
        return out;
    }

    private BufferedImage decodeBaseImage(PRStream stream, int width, int height) {
        PdfObject filterObj = stream.get(PdfName.FILTER);
        if (hasFilter(filterObj, PdfName.DCTDECODE) || hasFilter(filterObj, PdfName.JPXDECODE)) {
            return decodeViaImageIO(stream);
        }
        if (isImageMask(stream)) {
            return decodeStencilImage(stream, width, height);
        }
        PdfArray indexedCs = asIndexedColorSpace(stream.get(PdfName.COLORSPACE));
        if (indexedCs != null) {
            return decodeIndexedImage(stream, width, height, indexedCs);
        }
        return decodeRawRaster(stream, width, height);
    }

    private static boolean isImageMask(PRStream stream) {
        PdfBoolean imageMask = stream.getAsBoolean(PdfName.IMAGEMASK);
        return imageMask != null && imageMask.booleanValue();
    }

    /**
     * Tells whether the {@code /Decode} array of an image with one component turns its samples around, which is
     * {@code [1 0]}.
     */
    private static boolean isDecodeInverted(PRStream stream) {
        PdfArray decode = stream.getAsArray(PdfName.DECODE);
        return decode != null && decode.size() == 2 && decode.getDirectObject(0) instanceof PdfNumber first
                && first.intValue() == 1;
    }

    /**
     * Decodes an image mask (PDF §8.9.6.2), an image of one bit per pixel that is painted like a stencil: the
     * current fill colour goes where the mask has a 0, or a 1 with a {@code /Decode} array of {@code [1 0]}, and
     * the rest of the page is left as it is. Scanned text is often stored like this.
     */
    private BufferedImage decodeStencilImage(PRStream stream, int width, int height) {
        try {
            PdfNumber bpc = stream.getAsNumber(PdfName.BITSPERCOMPONENT);
            if (bpc != null && bpc.intValue() != 1) {
                return null;
            }
            // the alpha of the fill colour is applied when the image is drawn
            int paint = 0xFF000000 | state.fillColor.getRGB();
            boolean inverted = isDecodeInverted(stream);
            return buildBilevelImage(PdfReader.getStreamBytes(stream), width, height,
                    inverted ? 0 : paint, inverted ? paint : 0);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping image mask due to: {0}", e.toString());
            return null;
        }
    }

    /**
     * Builds an image from samples of one bit, in rows that start at a byte boundary, without unpacking them.
     *
     * @param zero the colour of a 0 bit, with alpha
     * @param one  the colour of a 1 bit, with alpha
     * @return the image, or {@code null} if the data is smaller than the size says
     */
    private static BufferedImage buildBilevelImage(byte[] packed, int width, int height, int zero, int one) {
        if (!holdsPackedRaster(packed, width, height, 1, 1)) {
            return null;
        }
        IndexColorModel colors = new IndexColorModel(1, 2, new int[]{zero, one}, 0, true, -1,
                DataBuffer.TYPE_BYTE);
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY, colors);
        byte[] target = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        System.arraycopy(packed, 0, target, 0, Math.min(target.length, packed.length));
        return img;
    }

    /**
     * Tells whether image data with less than 8 bits per component holds the pixels of the declared size, and the
     * size is one that is unpacked. The rows start at a byte boundary.
     */
    static boolean holdsPackedRaster(byte[] data, int width, int height, int components, int bpc) {
        if (width <= 0 || height <= 0 || components <= 0 || components > 4
                || (long) width * height > MAX_ENCODED_IMAGE_PIXELS) {
            return false;
        }
        long rowBytes = ((long) width * components * bpc + 7) / 8;
        return rowBytes * height <= data.length;
    }

    /**
     * Unpacks samples of 1, 2 or 4 bits into one byte per sample.
     *
     * @param scale true to scale the samples to the range of a byte, so that the largest sample is 255, and false
     *              to keep their values, for the indices of a palette
     * @return the samples, or {@code null} if the data is smaller than the size says
     */
    static byte[] unpackSamples(byte[] packed, int width, int height, int components, int bpc, boolean scale) {
        if (!holdsPackedRaster(packed, width, height, components, bpc)) {
            return null;
        }
        int rowSamples = width * components;
        int rowBytes = (rowSamples * bpc + 7) / 8;
        int max = (1 << bpc) - 1;
        byte[] samples = new byte[Math.multiplyExact(rowSamples, height)];
        for (int y = 0, out = 0; y < height; y++) {
            int row = y * rowBytes;
            for (int i = 0; i < rowSamples; i++, out++) {
                int bit = i * bpc;
                int sample = ((packed[row + (bit >> 3)] & 0xFF) >> (8 - bpc - (bit & 7))) & max;
                samples[out] = (byte) (scale ? sample * 255 / max : sample);
            }
        }
        return samples;
    }

    private static boolean isPackedDepth(int bpc) {
        return bpc == 1 || bpc == 2 || bpc == 4;
    }

    /**
     * If {@code imageStream} declares a {@code /SMask} (PDF §11.6.5.3 soft mask &mdash; the
     * mechanism behind transparent PNGs / logos embedded in a PDF), decodes it as an 8-bit
     * DeviceGray alpha channel and composites it onto {@code base}. Falls back to returning
     * {@code base} unchanged when there is no soft mask, or it can't be decoded.
     */
    private BufferedImage applySoftMask(BufferedImage base, PRStream imageStream) {
        PdfObject smaskObj = imageStream.get(PdfName.SMASK);
        PdfObject direct = smaskObj instanceof PRIndirectReference ref
                ? PdfReader.getPdfObject(ref) : smaskObj;
        if (!(direct instanceof PRStream smaskStream)) {
            return base;
        }
        try {
            return compositeSoftMask(base, smaskStream);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping SMask due to: {0}", e.toString());
            return base;
        }
    }

    /**
     * Combines {@code base} with the alpha channel decoded from {@code smaskStream}, producing a
     * new {@link BufferedImage#TYPE_INT_ARGB} image. The soft mask's own {@code /Width}/{@code
     * /Height} need not match the base image (PDF §11.6.5.3); a mismatch is handled with nearest-
     * neighbor resampling to the base image's dimensions.
     */
    private BufferedImage compositeSoftMask(BufferedImage base, PRStream smaskStream) throws IOException {
        PdfNumber maskWidthN = smaskStream.getAsNumber(PdfName.WIDTH);
        PdfNumber maskHeightN = smaskStream.getAsNumber(PdfName.HEIGHT);
        if (maskWidthN == null || maskHeightN == null) {
            return base;
        }
        int maskWidth = maskWidthN.intValue();
        int maskHeight = maskHeightN.intValue();
        if (maskWidth <= 0 || maskHeight <= 0) {
            return base;
        }
        GrayRaster mask = readSoftMaskGray(smaskStream, maskWidth, maskHeight);
        if (mask == null) {
            return base;
        }
        // a JPEG encoded mask has the size that its data says, not the size that the dictionary says
        maskWidth = mask.width();
        maskHeight = mask.height();
        byte[] maskGray = mask.data();
        int width = base.getWidth();
        int height = base.getHeight();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            int my = maskHeight == height ? y : y * maskHeight / height;
            for (int x = 0; x < width; x++) {
                int mx = maskWidth == width ? x : x * maskWidth / width;
                int alpha = maskGray[my * maskWidth + mx] & 0xFF;
                out.setRGB(x, y, (alpha << 24) | (base.getRGB(x, y) & 0x00FFFFFF));
            }
        }
        return out;
    }

    /**
     * Decodes a soft-mask stream's pixel data into a flat 8-bit gray byte array (one byte per
     * pixel, row-major). Soft masks are DeviceGray by definition (PDF §11.6.5.3); this supports
     * the same JPEG / Flate / uncompressed encodings as the base image raster path, with 1, 2, 4
     * or 8 bits per pixel.
     */
    private GrayRaster readSoftMaskGray(PRStream smaskStream, int width, int height) throws IOException {
        PdfObject filterObj = smaskStream.get(PdfName.FILTER);
        if (hasFilter(filterObj, PdfName.DCTDECODE) || hasFilter(filterObj, PdfName.JPXDECODE)) {
            BufferedImage decoded = decodeViaImageIO(smaskStream);
            if (decoded == null) {
                return null;
            }
            // The mask is scaled to the image it belongs to when it is applied. It is not scaled to the
            // size in its dictionary first, which can be far larger than the data.
            return new GrayRaster(grayBytesFrom(decoded, decoded.getWidth(), decoded.getHeight()),
                    decoded.getWidth(), decoded.getHeight());
        }
        int bpc = readBitsPerComponent(smaskStream);
        if (bpc != 8 && !isPackedDepth(bpc)) {
            return null;
        }
        byte[] decoded = PdfReader.getStreamBytes(smaskStream);
        if (bpc != 8) {
            decoded = unpackSamples(decoded, width, height, 1, bpc, true);
        }
        if (decoded == null || !holdsRaster(decoded, width, height, 1)) {
            return null;
        }
        int expected = width * height;
        return new GrayRaster(decoded.length == expected ? decoded : Arrays.copyOf(decoded, expected), width, height);
    }

    /**
     * The pixels of a soft mask, one byte per pixel and row by row.
     */
    private static final class GrayRaster {

        private final byte[] data;
        private final int width;
        private final int height;

        private GrayRaster(byte[] data, int width, int height) {
            this.data = data;
            this.width = width;
            this.height = height;
        }

        private byte[] data() {
            return data;
        }

        private int width() {
            return width;
        }

        private int height() {
            return height;
        }
    }

    /**
     * Resamples {@code img} to {@code width x height} (nearest-neighbor) and reduces it to a flat
     * 8-bit gray byte array, used when a soft mask is JPEG/JPX-encoded and its decoded size
     * doesn't already match the request.
     */
    private static byte[] grayBytesFrom(BufferedImage img, int width, int height) {
        byte[] out = new byte[width * height];
        for (int y = 0; y < height; y++) {
            int sy = img.getHeight() == height ? y : y * img.getHeight() / height;
            for (int x = 0; x < width; x++) {
                int sx = img.getWidth() == width ? x : x * img.getWidth() / width;
                int rgb = img.getRGB(sx, sy);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                out[y * width + x] = (byte) ((r + g + b) / 3);
            }
        }
        return out;
    }

    /**
     * Returns the {@code [/Indexed base hival lookup]} array if {@code csObj} (possibly
     * indirect) is an indexed color space; {@code null} otherwise.
     */
    private static PdfArray asIndexedColorSpace(PdfObject csObj) {
        PdfObject direct = csObj instanceof PRIndirectReference ind
                ? PdfReader.getPdfObject(ind) : csObj;
        if (!(direct instanceof PdfArray arr) || arr.size() < 4) {
            return null;
        }
        PdfObject head = arr.getDirectObject(0);
        return CS_INDEXED.equals(head) ? arr : null;
    }

    /**
     * Decodes an Indexed image XObject: each pixel is a 1-byte palette index, expanded
     * via the lookup table into pixel values in the base color space. Supports indices of
     * 1, 2, 4 and 8 bits and DeviceGray / DeviceRGB / DeviceCMYK base color spaces (the
     * overwhelming majority of indexed images produced by PNG-to-PDF conversion).
     */
    private BufferedImage decodeIndexedImage(PRStream stream, int width, int height, PdfArray indexedCs) {
        try {
            return decodeIndexedImageOrThrow(stream, width, height, indexedCs);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping indexed image due to: {0}", e.toString());
            return null;
        }
    }

    private BufferedImage decodeIndexedImageOrThrow(PRStream stream, int width, int height,
            PdfArray indexedCs) throws IOException {
        int bpc = readBitsPerComponent(stream);
        if (bpc != 8 && !isPackedDepth(bpc)) {
            return null;
        }
        int baseComponents = imageComponents(indexedCs.getDirectObject(1));
        byte[] lookup = readIndexedLookup(indexedCs.getDirectObject(3));
        if ((baseComponents != 1 && baseComponents != 3 && baseComponents != 4)
                || lookup == null || lookup.length == 0) {
            return null;
        }
        byte[] indices = PdfReader.getStreamBytes(stream);
        if (bpc != 8) {
            // a palette of 2, 4 or 16 colours, as in a PNG with few colours
            indices = unpackSamples(indices, width, height, 1, bpc, false);
        }
        if (indices == null || !holdsRaster(indices, width, height, 1)) {
            return null;
        }
        int pixels = width * height;
        byte[] expanded = expandIndexedPalette(indices, lookup, pixels, baseComponents);
        return buildImageForBaseComponents(expanded, width, height, baseComponents);
    }

    private static int readBitsPerComponent(PRStream stream) {
        PdfNumber bpcN = stream.getAsNumber(PdfName.BITSPERCOMPONENT);
        return bpcN == null ? 8 : bpcN.intValue();
    }

    /**
     * Expands one index per pixel into {@code baseComponents} palette bytes per pixel by
     * looking up each index in {@code lookup}. Indices whose palette entry would extend
     * past the end of the lookup table are clamped to the last valid entry rather than
     * throwing &mdash; malformed PDFs do happen.
     */
    private static byte[] expandIndexedPalette(byte[] indices, byte[] lookup, int pixels, int baseComponents) {
        byte[] expanded = new byte[Math.multiplyExact(pixels, baseComponents)];
        int maxLookupIdx = Math.max(lookup.length - baseComponents, 0);
        for (int p = 0; p < pixels; p++) {
            int paletteOffset = Math.min((indices[p] & 0xFF) * baseComponents, maxLookupIdx);
            System.arraycopy(lookup, paletteOffset, expanded, p * baseComponents, baseComponents);
        }
        return expanded;
    }

    private static BufferedImage buildImageForBaseComponents(byte[] data, int width, int height,
            int baseComponents) {
        return switch (baseComponents) {
            case 1 -> buildGrayImage(data, width, height);
            case 3 -> buildRgbImage(data, width, height);
            case 4 -> buildCmykImage(data, width, height);
            default -> null;
        };
    }

    /**
     * Reads the lookup table of an Indexed color space, which may appear as either a
     * {@code PdfString} (containing the raw palette bytes) or a {@code PRStream} (whose
     * decoded content is the palette).
     */
    private static byte[] readIndexedLookup(PdfObject lookupObj) throws IOException {
        if (lookupObj instanceof PdfString s) {
            return s.getBytes();
        }
        if (lookupObj instanceof PRStream stream) {
            return PdfReader.getStreamBytes(stream);
        }
        return null;
    }

    private static boolean hasFilter(PdfObject filterObj, PdfName name) {
        if (filterObj == null) {
            return false;
        }
        if (filterObj instanceof PdfName n) {
            return n.equals(name);
        }
        if (filterObj instanceof PdfArray arr) {
            for (PdfObject e : arr.getElements()) {
                PdfObject direct = e instanceof PRIndirectReference ref
                        ? PdfReader.getPdfObject(ref) : e;
                if (name.equals(direct)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Decodes DCT/JPX-encoded image streams via the JRE's {@link ImageIO}.
     */
    private BufferedImage decodeViaImageIO(PRStream stream) {
        try {
            byte[] raw = PdfReader.getStreamBytesRaw(stream);
            BufferedImage img = readEncodedImage(raw);
            if (img != null) {
                return img;
            }
            // Some PDFs apply additional filters before DCTDecode; fall back to fully decoded bytes.
            byte[] decoded = PdfReader.getStreamBytes(stream);
            return readEncodedImage(decoded);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping JPEG/JPX image XObject due to: {0}", e.toString());
            return null;
        }
    }

    /**
     * Decodes the data of a DCT or JPX encoded image. Unlike {@link ImageIO#read(java.io.InputStream)},
     * this only uses a reader for JPEG or JPEG 2000, whatever the data looks like, and it reads
     * the size from the header of the image before it decodes it. The memory for the decoded
     * image is reserved for that size, so an image that announces more than
     * {@link #MAX_ENCODED_IMAGE_PIXELS} pixels is not decoded.
     *
     * @param data the encoded image
     * @return the image, or {@code null} if the data is not a JPEG or JPEG 2000 image that can be decoded
     * @throws IOException if the image is too large or cannot be read
     */
    static BufferedImage readEncodedImage(byte[] data) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (input == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            while (readers.hasNext()) {
                ImageReader reader = readers.next();
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.contains("jpeg") && !format.contains("jp2")) {
                    reader.dispose();
                    continue;
                }
                try {
                    reader.setInput(input, true, true);
                    long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                    if (pixels > MAX_ENCODED_IMAGE_PIXELS) {
                        throw new IOException("The image has " + pixels + " pixels, more than the "
                                + MAX_ENCODED_IMAGE_PIXELS + " that are decoded");
                    }
                    return reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
            return null;
        }
    }

    /**
     * Decodes an image XObject whose samples {@link PdfReader#getStreamBytes(PRStream)} reads, which
     * are uncompressed or have Flate, LZW or CCITT fax compression, into a {@link BufferedImage}.
     * Supports DeviceGray, DeviceRGB and DeviceCMYK with 1, 2, 4 or 8 bits per component; bit depths
     * and color spaces outside that set yield {@code null}.
     */
    private BufferedImage decodeRawRaster(PRStream stream, int width, int height) {
        try {
            int bpc = readBitsPerComponent(stream);
            int components = imageComponents(stream.get(PdfName.COLORSPACE));
            if (components <= 0 || (bpc != 8 && !isPackedDepth(bpc))) {
                return null;
            }
            byte[] decoded = PdfReader.getStreamBytes(stream);
            if (bpc == 1 && components == 1) {
                // black and white, which is what a scanned page is: 0 is black
                boolean inverted = isDecodeInverted(stream);
                return buildBilevelImage(decoded, width, height,
                        inverted ? 0xFFFFFFFF : 0xFF000000, inverted ? 0xFF000000 : 0xFFFFFFFF);
            }
            if (bpc != 8) {
                decoded = unpackSamples(decoded, width, height, components, bpc, true);
            }
            if (decoded == null || !holdsRaster(decoded, width, height, components)) {
                return null;
            }
            return switch (components) {
                case 1 -> buildGrayImage(decoded, width, height);
                case 3 -> buildRgbImage(decoded, width, height);
                case 4 -> buildCmykImage(decoded, width, height);
                default -> null;
            };
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Skipping raw image XObject due to: {0}", e.toString());
            return null;
        }
    }

    /**
     * Returns the number of color components for a {@code /ColorSpace} entry, or 0 if unsupported.
     */
    private static int imageComponents(PdfObject csObj) {
        PdfObject direct = csObj instanceof PRIndirectReference ind ? PdfReader.getPdfObject(ind) : csObj;
        if (direct instanceof PdfName n) {
            return componentsForNamedColorSpace(n);
        }
        if (direct instanceof PdfArray arr) {
            return componentsForArrayColorSpace(arr);
        }
        return 0;
    }

    private static int componentsForNamedColorSpace(PdfName name) {
        if (DEVICE_GRAY_NAMES.contains(name)) {
            return 1;
        }
        if (DEVICE_RGB_NAMES.contains(name)) {
            return 3;
        }
        if (DEVICE_CMYK_NAMES.contains(name)) {
            return 4;
        }
        return 0;
    }

    private static int componentsForArrayColorSpace(PdfArray arr) {
        if (arr.size() < 1) {
            return 0;
        }
        PdfObject head = arr.getDirectObject(0);
        if (CS_ICC_BASED.equals(head)) {
            return iccBasedComponents(arr);
        }
        if (CS_CAL_GRAY.equals(head)) {
            return 1;
        }
        if (CS_CAL_RGB.equals(head) || CS_LAB.equals(head)) {
            return 3;
        }
        return 0;
    }

    private static int iccBasedComponents(PdfArray arr) {
        if (arr.size() < 2) {
            return 0;
        }
        PdfObject paramsObj = arr.getDirectObject(1);
        if (!(paramsObj instanceof PdfDictionary params)) {
            return 0;
        }
        PdfNumber n = params.getAsNumber(CS_N);
        return n == null ? 0 : n.intValue();
    }

    /**
     * Checks that image data holds a raster of the size that the image declares. The size is
     * calculated without overflow: the width and height come from the file, and their product
     * does not have to fit in an {@code int}. An image is only created for a raster that passes
     * this check, so that the memory for it is in proportion to the data that is there.
     *
     * @param data       the decoded image data, one byte per component
     * @param width      the declared width in pixels
     * @param height     the declared height in pixels
     * @param components the number of components per pixel
     * @return {@code true} if the data has at least {@code width * height * components} bytes
     */
    static boolean holdsRaster(byte[] data, int width, int height, int components) {
        if (width <= 0 || height <= 0 || components <= 0 || components > 4) {
            return false;
        }
        // the product of two int values fits in a long; multiplying it by the components might not
        return (long) width * height <= data.length / components;
    }

    private static BufferedImage buildGrayImage(byte[] data, int width, int height) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        byte[] target = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        System.arraycopy(data, 0, target, 0, Math.min(target.length, data.length));
        return img;
    }

    private static BufferedImage buildRgbImage(byte[] data, int width, int height) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        // PDF DeviceRGB stores R,G,B; BufferedImage.TYPE_3BYTE_BGR stores B,G,R.
        // Swap on the fly while copying so the image displays with correct colors.
        WritableRaster raster = img.getRaster();
        byte[] dst = ((DataBufferByte) raster.getDataBuffer()).getData();
        int pixels = width * height;
        for (int p = 0, di = 0, si = 0; p < pixels; p++, di += 3, si += 3) {
            dst[di] = data[si + 2];     // B
            dst[di + 1] = data[si + 1]; // G
            dst[di + 2] = data[si];     // R
        }
        return img;
    }

    private static BufferedImage buildCmykImage(byte[] data, int width, int height) {
        // Build an sRGB BufferedImage and approximate CMYK -> RGB per pixel,
        // since Java2D can't natively draw a 4-component CMYK raster.
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        byte[] dst = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        int pixels = width * height;
        for (int p = 0, di = 0, si = 0; p < pixels; p++, di += 3, si += 4) {
            float c = (data[si] & 0xFF) / 255f;
            float m = (data[si + 1] & 0xFF) / 255f;
            float y = (data[si + 2] & 0xFF) / 255f;
            float k = (data[si + 3] & 0xFF) / 255f;
            float oneMinusK = 1f - k;
            dst[di] = (byte) Math.round((1f - y) * oneMinusK * 255f); // B
            dst[di + 1] = (byte) Math.round((1f - m) * oneMinusK * 255f); // G
            dst[di + 2] = (byte) Math.round((1f - c) * oneMinusK * 255f); // R
        }
        return img;
    }

    static float floatAt(PdfArray arr, int idx) {
        PdfObject obj = arr.getPdfObject(idx);
        return obj instanceof PdfNumber n ? n.floatValue() : 0f;
    }

    // ---------- Text helpers ----------

    private void textMoveTo(float tx, float ty) {
        if (textLineMatrix == null) {
            return;
        }
        AffineTransform m = new AffineTransform(textLineMatrix);
        m.translate(tx, ty);
        textLineMatrix = m;
        textMatrix = new AffineTransform(m);
    }

    private void showText(String text) {
        if (!inTextObject || text == null || text.isEmpty()) {
            return;
        }
        if (!isInvisibleRenderMode(state.renderMode)) {
            AffineTransform saved = g2.getTransform();
            try {
                enterTextSpace();
                drawGlyphs(text);
            } finally {
                g2.setTransform(saved);
            }
        }

        // Advance text matrix using actual PDF font widths + char/word spacing.
        float advance = computeTextAdvance(text);
        AffineTransform adv = new AffineTransform(textMatrix);
        adv.translate(advance, 0);
        textMatrix = adv;
    }

    /**
     * Moves the graphics to the start of the next glyph in text space. The text matrix maps
     * text space to user space; the Y-flip is needed because Graphics2D's font baseline is drawn
     * in image-Y orientation.
     */
    private void enterTextSpace() {
        g2.transform(textMatrix);
        g2.scale(state.horizontalScaling, 1.0);
        if (state.textRise != 0f) {
            g2.translate(0, state.textRise);
        }
        g2.scale(1, -1);
    }

    /**
     * Draws {@code text} at the origin of the (already positioned) current transform,
     * honoring the active PDF §9.3.3 text rendering mode ({@code Tr}).
     *
     * <p>Fill-only text (the common case, mode 0) uses {@link Graphics2D#drawString}
     * directly. Stroke modes (1, 2, 5, 6) need the glyph outlines so they can be
     * stroked with the current line width / dash / join settings, so those go through
     * {@link Font#createGlyphVector}. Modes 4-7 (add to clipping path) fall back to
     * their non-clipping counterpart since text clipping isn't implemented.</p>
     */
    private void drawGlyphs(String text) {
        Font awtFont = mapFont(state.font, state.fontSize);
        if (fillsOnly()) {
            g2.setFont(awtFont);
            g2.setColor(state.fillColor);
            g2.drawString(text, 0f, 0f);
            return;
        }
        paintGlyphOutline(awtFont.createGlyphVector(g2.getFontRenderContext(), text).getOutline(0f, 0f));
    }

    /**
     * Draws glyphs that are already placed, honoring the text rendering mode like
     * {@link #drawGlyphs(String)}.
     *
     * @param glyphs the glyphs
     * @param x      where the glyphs start on the baseline
     */
    private void paintGlyphs(GlyphVector glyphs, float x) {
        if (fillsOnly()) {
            g2.setColor(state.fillColor);
            g2.drawGlyphVector(glyphs, x, 0f);
            return;
        }
        paintGlyphOutline(glyphs.getOutline(x, 0f));
    }

    /**
     * Whether the text rendering mode only fills the glyphs, with a plain colour.
     */
    private boolean fillsOnly() {
        return fillsRenderMode(state.renderMode) && !strokesRenderMode(state.renderMode)
                && state.fillPattern == null;
    }

    private void paintGlyphOutline(Shape outline) {
        boolean fill = fillsRenderMode(state.renderMode);
        boolean stroke = strokesRenderMode(state.renderMode);
        if (fill) {
            fillShape(outline);
        }
        if (stroke) {
            BasicStroke outlineStroke = new BasicStroke(
                    effectiveLineWidth(),
                    state.lineCap, state.lineJoin, state.miterLimit,
                    state.dashPattern, state.dashPhase);
            if (state.strokePattern != null) {
                fillWithPattern(outlineStroke.createStrokedShape(outline), state.strokePattern,
                        state.strokeAlpha);
            } else {
                g2.setColor(state.strokeColor);
                g2.setStroke(outlineStroke);
                g2.draw(outline);
            }
        }
    }

    /**
     * Shows a string with the current font.
     */
    private void showString(PdfString string) {
        if (state.type3Font != null) {
            showType3Text(string.getBytes());
        } else if (state.cidFont != null) {
            showCidText(string.getBytes());
        } else {
            showText(decodeString(string));
        }
    }

    /**
     * Shows a string of a Type 0 font with the {@code Identity-H} CMap. Every two bytes are a
     * CID; each glyph is placed by the width that the PDF font gives its CID, as PDF 32000-1,
     * section 9.4.4 says, so the text lines up whatever font draws it.
     */
    private void showCidText(byte[] codes) {
        int count = codes.length / 2;
        if (!inTextObject || count == 0) {
            return;
        }
        int[] cids = new int[count];
        float[] positions = new float[count];
        float position = 0f;
        for (int i = 0; i < count; i++) {
            cids[i] = ((codes[2 * i] & 0xff) << 8) | (codes[2 * i + 1] & 0xff);
            positions[i] = position;
            position += state.font.getWidthOfCode(cids[i]) / 1000f * state.fontSize + state.charSpacing;
        }
        if (!isInvisibleRenderMode(state.renderMode)) {
            AffineTransform saved = g2.getTransform();
            try {
                enterTextSpace();
                drawCidGlyphs(codes, cids, positions);
            } finally {
                g2.setTransform(saved);
            }
        }
        AffineTransform advanced = new AffineTransform(textMatrix);
        advanced.translate(position * state.horizontalScaling, 0);
        textMatrix = advanced;
    }

    /**
     * Draws the glyphs of CIDs at their positions on the baseline: by glyph index from the
     * embedded TrueType program of a {@code CIDFontType2} font, and otherwise by the Unicode
     * text of each code in the font that {@link #mapFont} picks.
     */
    private void drawCidGlyphs(byte[] codes, int[] cids, float[] positions) {
        float pointSize = Math.max(state.fontSize, 0.1f);
        Font program = state.cidFont.isTrueType() ? embeddedFontFor(state.cidFont.descriptor(), true) : null;
        if (program != null) {
            Font font = program.deriveFont(pointSize);
            int glyphCount = font.getNumGlyphs();
            int[] glyphs = new int[cids.length];
            for (int i = 0; i < cids.length; i++) {
                int glyph = state.cidFont.glyphIndex(cids[i]);
                glyphs[i] = glyph < glyphCount ? glyph : 0;
            }
            GlyphVector vector = font.createGlyphVector(g2.getFontRenderContext(), glyphs);
            for (int i = 0; i < glyphs.length; i++) {
                vector.setGlyphPosition(i, new Point2D.Float(positions[i], 0f));
            }
            paintGlyphs(vector, 0f);
            return;
        }
        Font font = state.cidFont.isTrueType() ? mapFontByName(state.font).deriveFont(pointSize)
                : mapFont(state.cidFont.descriptor(), state.font, state.fontSize);
        for (int i = 0; i < cids.length; i++) {
            String text = decodeCode(codes, 2 * i);
            if (!text.isEmpty()) {
                paintGlyphs(font.createGlyphVector(g2.getFontRenderContext(), text), positions[i]);
            }
        }
    }

    private String decodeCode(byte[] codes, int offset) {
        try {
            return state.font.decode(codes, offset, 2);
        } catch (RuntimeException _) {
            return "";
        }
    }

    /**
     * Shows a string with a Type 3 font: every character code is a content stream, which is run
     * with the text matrix, the font size and the font matrix in place.
     */
    private void showType3Text(byte[] codes) {
        if (!inTextObject) {
            return;
        }
        Type3Font font = state.type3Font;
        for (byte character : codes) {
            int code = character & 0xFF;
            PRStream glyph = font.glyph(code);
            if (glyph != null && !isInvisibleRenderMode(state.renderMode)) {
                AffineTransform saved = g2.getTransform();
                Shape savedClip = g2.getClip();
                try {
                    g2.transform(textMatrix);
                    g2.translate(0, state.textRise);
                    g2.scale(state.fontSize * state.horizontalScaling, state.fontSize);
                    g2.transform(font.fontMatrix());
                    PdfDictionary glyphResources = font.resources() != null ? font.resources() : resources;
                    drawContentStream(g2, glyph, glyphResources, new GState(state), true, false);
                } finally {
                    g2.setTransform(saved);
                    g2.setClip(savedClip);
                }
            }
            float advance = (font.width(code) * state.fontSize + state.charSpacing
                    + (code == ' ' ? state.wordSpacing : 0f)) * state.horizontalScaling;
            AffineTransform moved = new AffineTransform(textMatrix);
            moved.translate(advance, 0);
            textMatrix = moved;
        }
    }

    /**
     * Finds a Type 3 font in the resources.
     *
     * @return the font, or {@code null} if there is no font with this name or it is of another type
     */
    private Type3Font lookupType3Font(PdfName name) {
        PdfDictionary fonts = resources == null ? null : resources.getAsDict(PdfName.FONT);
        if (fonts == null) {
            return null;
        }
        PdfObject entry = fonts.get(name);
        if (!(entry instanceof PRIndirectReference reference)) {
            return entry instanceof PdfDictionary direct ? Type3Font.of(direct) : null;
        }
        if (!page.type3Fonts.containsKey(reference.getNumber())) {
            PdfObject font = PdfReader.getPdfObject(reference);
            page.type3Fonts.put(reference.getNumber(),
                    font instanceof PdfDictionary dictionary ? Type3Font.of(dictionary) : null);
        }
        return page.type3Fonts.get(reference.getNumber());
    }

    private CidFont lookupCidFont(PdfName name) {
        PdfDictionary fonts = resources == null ? null : resources.getAsDict(PdfName.FONT);
        if (fonts == null) {
            return null;
        }
        PdfObject entry = fonts.get(name);
        if (!(entry instanceof PRIndirectReference reference)) {
            return entry instanceof PdfDictionary direct ? CidFont.of(direct) : null;
        }
        if (!page.cidFonts.containsKey(reference.getNumber())) {
            PdfObject font = PdfReader.getPdfObject(reference);
            page.cidFonts.put(reference.getNumber(),
                    font instanceof PdfDictionary dictionary ? CidFont.of(dictionary) : null);
        }
        return page.cidFonts.get(reference.getNumber());
    }

    /**
     * PDF §9.3.3 text rendering modes 3 and 7 render nothing (7 only adds the glyphs to
     * the clipping path, which we don't implement, so it degrades to fully invisible).
     */
    private static boolean isInvisibleRenderMode(int mode) {
        return mode == 3 || mode == 7;
    }

    private static boolean fillsRenderMode(int mode) {
        return mode == 0 || mode == 2 || mode == 4 || mode == 6;
    }

    private static boolean strokesRenderMode(int mode) {
        return mode == 1 || mode == 2 || mode == 5 || mode == 6;
    }

    private void showTextArray(PdfArray array) {
        for (PdfObject obj : array.getElements()) {
            if (obj instanceof PdfString s) {
                showString(s);
            } else if (obj instanceof PdfNumber n) {
                // Negative number = leftward shift in thousandths of font size.
                float adj = n.floatValue();
                float shift = -adj / 1000f * state.fontSize * state.horizontalScaling;
                AffineTransform m = new AffineTransform(textMatrix);
                m.translate(shift, 0);
                textMatrix = m;
            }
        }
    }

    private String decodeString(PdfString raw) {
        if (state.font != null) {
            try {
                byte[] bytes = raw.getBytes();
                return state.font.decode(bytes, 0, bytes.length);
            } catch (RuntimeException _) {
                // Fall through to unicode fallback.
            }
        }
        return raw.toUnicodeString();
    }

    private float computeTextAdvance(String text) {
        float fontAdvance;
        if (state.font != null) {
            // Use the PDF font's own width table so inter-character spacing is accurate.
            fontAdvance = state.font.getWidthPoint(text, state.fontSize);
        } else {
            // No PDF font info: fall back to Java2D measurement (less accurate).
            return (float) g2.getFontMetrics().getStringBounds(text, g2).getWidth();
        }
        int spaces = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') {
                spaces++;
            }
        }
        // PDF spec: tx = (fontWidth + Tc * n + Tw * spaces) * Th
        return (fontAdvance + state.charSpacing * text.length() + state.wordSpacing * spaces)
                * state.horizontalScaling;
    }

    private Font mapFont(CMapAwareDocumentFont docFont, float size) {
        return mapFont(docFont == null ? null : docFont.getFontDescriptor(), docFont, size);
    }

    private Font mapFont(PdfDictionary descriptor, CMapAwareDocumentFont docFont, float size) {
        float pointSize = Math.max(size, 0.1f);
        Font embedded = embeddedFontFor(descriptor, false);
        if (embedded != null) {
            return embedded.deriveFont(pointSize);
        }
        return mapFontByName(docFont).deriveFont(pointSize);
    }

    /**
     * Tries to load the font program embedded in the PDF and turn it into a Java AWT
     * {@link Font}. Returns {@code null} for fonts that don't embed a TrueType / OpenType
     * program, or for which the program fails to parse &mdash; callers should fall back
     * to {@link #mapFontByName(CMapAwareDocumentFont)}.
     *
     * @param descriptor   the font descriptor that holds the program
     * @param byGlyphIndex whether the font is drawn by glyph index, so that a TrueType program
     *                     without a {@code cmap} table can be used
     */
    private Font embeddedFontFor(PdfDictionary descriptor, boolean byGlyphIndex) {
        if (descriptor == null) {
            return null;
        }
        if (awtFontCache.containsKey(descriptor)) {
            return awtFontCache.get(descriptor); // may be null = previously failed to load
        }
        // Try TrueType first (FontFile2), then OpenType / CFF (FontFile3), then Type1 (FontFile).
        PRStream program = fontProgramStream(descriptor);
        if (program == null) {
            awtFontCache.put(descriptor, null);
            return null;
        }
        try {
            byte[] bytes = PdfReader.getStreamBytes(program);
            Font font;
            if (resolveIndirect(descriptor.get(PdfName.FONTFILE)) == program) {
                PdfNumber length1 = program.getAsNumber(PdfName.LENGTH1);
                PdfNumber length2 = program.getAsNumber(LENGTH2);
                byte[] pfb = toPfb(bytes, length1 == null ? 0 : length1.intValue(),
                        length2 == null ? 0 : length2.intValue());
                font = Font.createFont(Font.TYPE1_FONT, new ByteArrayInputStream(pfb));
            } else {
                PdfName fontName = descriptor.getAsName(PdfName.FONTNAME);
                byte[] complete = TrueTypeTables.complete(bytes, fontName == null ? null : fontName.toString(),
                        byGlyphIndex);
                font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(complete));
            }
            awtFontCache.put(descriptor, font);
            return font;
        } catch (FontFormatException | IOException | RuntimeException e) {
            LOG.log(Level.DEBUG, "Falling back from embedded font program due to: {0}", e.toString());
            awtFontCache.put(descriptor, null);
            return null;
        }
    }

    /**
     * Wraps a Type 1 font program from a PDF file in the PFB format that Java reads. A PDF file
     * holds the three parts of the program one after the other: the clear text, the encrypted
     * part in binary form and the trailer. PFB puts a header with a type and a length in front
     * of each part.
     *
     * @param data    the font program
     * @param length1 the length of the clear text part, from {@code /Length1}
     * @param length2 the length of the encrypted part, from {@code /Length2}
     * @return the font program in PFB format; the data as it is if it is in PFB format already
     *         or its parts cannot be told apart
     */
    static byte[] toPfb(byte[] data, int length1, int length2) {
        if (data.length == 0 || (data[0] & 0xFF) == 0x80) {
            return data;
        }
        int clear = length1;
        int encrypted = length2;
        if (clear <= 0 || clear > data.length || encrypted < 0 || encrypted > data.length - clear) {
            // the lengths are missing or wrong: the clear text ends after the word eexec
            clear = endOfClearText(data);
            if (clear < 0) {
                return data;
            }
            encrypted = data.length - clear;
        }
        int trailer = data.length - clear - encrypted;
        ByteArrayOutputStream pfb = new ByteArrayOutputStream(data.length + 20);
        writePfbSegment(pfb, 1, data, 0, clear);
        writePfbSegment(pfb, 2, data, clear, encrypted);
        if (trailer > 0) {
            writePfbSegment(pfb, 1, data, clear + encrypted, trailer);
        }
        pfb.write(0x80);
        pfb.write(3);
        return pfb.toByteArray();
    }

    private static void writePfbSegment(ByteArrayOutputStream pfb, int type, byte[] data, int offset, int length) {
        pfb.write(0x80);
        pfb.write(type);
        pfb.write(length);
        pfb.write(length >> 8);
        pfb.write(length >> 16);
        pfb.write(length >> 24);
        pfb.write(data, offset, length);
    }

    private static int endOfClearText(byte[] data) {
        byte[] word = "eexec".getBytes(StandardCharsets.ISO_8859_1);
        for (int start = 0; start + word.length <= data.length; start++) {
            if (Arrays.equals(data, start, start + word.length, word, 0, word.length)) {
                int end = start + word.length;
                if (end < data.length && data[end] == '\r') {
                    end++;
                }
                if (end < data.length && data[end] == '\n') {
                    end++;
                }
                return end;
            }
        }
        return -1;
    }

    private static PRStream fontProgramStream(PdfDictionary descriptor) {
        for (PdfName key : EMBEDDED_FONT_KEYS) {
            PdfObject raw = descriptor.get(key);
            PdfObject direct = raw instanceof PRIndirectReference ref
                    ? PdfReader.getPdfObject(ref) : raw;
            if (direct instanceof PRStream stream) {
                return stream;
            }
        }
        return null;
    }

    /**
     * Maps a PDF font to a generic Java2D font family using the PostScript font name as
     * a hint. This is the last-resort path used when the PDF doesn't embed a font program
     * or the program can't be loaded.
     */
    private static Font mapFontByName(CMapAwareDocumentFont docFont) {
        String family = Font.SERIF;
        int style = Font.PLAIN;
        if (docFont != null) {
            String name = docFont.getPostscriptFontName();
            if (name != null) {
                String lower = name.toLowerCase();
                family = detectFontFamily(lower, family);
                style = detectStyles(lower, style);
            }
        }
        return new Font(family, style, 1);
    }

    private static int detectStyles(String lower, int style) {
        if (lower.contains("bold")) {
            style |= Font.BOLD;
        }
        if (lower.contains("italic") || lower.contains("oblique")) {
            style |= Font.ITALIC;
        }
        return style;
    }

    private static String detectFontFamily(String lower, String family) {
        if (lower.contains("mono") || lower.contains("courier")) {
            family = Font.MONOSPACED;
        } else if (lower.contains("sans") || lower.contains("helvetica")
                || lower.contains("arial")) {
            family = Font.SANS_SERIF;
        }
        return family;
    }

    private CMapAwareDocumentFont lookupFont(String name) {
        if (resources == null) {
            return null;
        }
        CMapAwareDocumentFont cached = fontCache.get(name);
        if (cached != null) {
            return cached;
        }
        PdfDictionary fontDict = resources.getAsDict(PdfName.FONT);
        if (fontDict == null) {
            return null;
        }
        PdfObject ref = fontDict.get(new PdfName(name));
        if (!(ref instanceof PRIndirectReference indirect)) {
            return null;
        }
        // a form that is drawn many times gets a new renderer every time, so the fonts are kept for the page
        if (page.fonts.containsKey(indirect.getNumber())) {
            CMapAwareDocumentFont known = page.fonts.get(indirect.getNumber());
            if (known != null) {
                fontCache.put(name, known);
            }
            return known;
        }
        try {
            CMapAwareDocumentFont font = new CMapAwareDocumentFont(indirect);
            page.fonts.put(indirect.getNumber(), font);
            fontCache.put(name, font);
            return font;
        } catch (RuntimeException _) {
            page.fonts.put(indirect.getNumber(), null);
            return null;
        }
    }

    // ---------- Operand helpers ----------

    private static float num(List<PdfObject> operands, int index) {
        return ((PdfNumber) operands.get(index)).floatValue();
    }

    static Color gray(float v) {
        float c = clamp01(v);
        return new Color(c, c, c);
    }

    static Color rgb(float r, float g, float b) {
        return new Color(clamp01(r), clamp01(g), clamp01(b));
    }

    /**
     * Naive CMYK to sRGB approximation: r = (1-c)(1-k), g = (1-m)(1-k), b = (1-y)(1-k).
     */
    static Color cmyk(float c, float m, float y, float k) {
        float cc = clamp01(c);
        float mm = clamp01(m);
        float yy = clamp01(y);
        float kk = clamp01(k);
        float r = (1f - cc) * (1f - kk);
        float gg = (1f - mm) * (1f - kk);
        float b = (1f - yy) * (1f - kk);
        return new Color(r, gg, b);
    }

    private static Color applyAlpha(Color color, float alpha) {
        int a = Math.round(clamp01(alpha) * 255f);
        if (a == color.getAlpha()) {
            return color;
        }
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), a);
    }

    /**
     * Classifies a {@code cs}/{@code CS} color-space operand. Literal device names
     * ({@code /DeviceGray}, {@code /DeviceRGB}, {@code /DeviceCMYK} and their abbreviations)
     * resolve directly; anything else is looked up by name in the page's {@code /ColorSpace}
     * resource dictionary (PDF §8.6.3) and classified from its definition &mdash; the common
     * case being a named {@code ICCBased} color space (classified by its stream's {@code /N}
     * component count), {@code CalGray}, {@code CalRGB} or {@code Lab}. Color spaces this
     * renderer doesn't specifically understand (Separation, DeviceN, Indexed, Pattern, ...)
     * come back as {@link ColorSpaceKind#UNKNOWN}, in which case {@link #colorFromOperands}
     * falls back to inferring gray/RGB/CMYK from the {@code sc}/{@code scn} operand count.
     */
    private ColorSpaceInfo colorSpaceFromName(PdfObject operand) {
        if (!(operand instanceof PdfName name)) {
            return ColorSpaceInfo.UNKNOWN;
        }
        ColorSpaceKind literal = literalDeviceColorSpace(name);
        if (literal != ColorSpaceKind.UNKNOWN) {
            return new ColorSpaceInfo(literal, NO_LAB_WHITE_POINT);
        }
        return classifyColorSpaceDefinition(resolveColorSpaceResource(name));
    }

    private static ColorSpaceKind literalDeviceColorSpace(PdfName name) {
        if (DEVICE_GRAY_NAMES.contains(name)) {
            return ColorSpaceKind.GRAY;
        }
        if (DEVICE_RGB_NAMES.contains(name)) {
            return ColorSpaceKind.RGB;
        }
        if (DEVICE_CMYK_NAMES.contains(name)) {
            return ColorSpaceKind.CMYK;
        }
        return ColorSpaceKind.UNKNOWN;
    }

    /**
     * Resolves a {@code cs}/{@code CS} name operand through the page's {@code /ColorSpace}
     * resource dictionary, following one level of indirection. Returns {@code null} if there
     * are no resources, no {@code /ColorSpace} dictionary, or no entry under {@code name}.
     */
    private PdfObject resolveColorSpaceResource(PdfName name) {
        if (resources == null) {
            return null;
        }
        PdfDictionary csResources = resources.getAsDict(PdfName.COLORSPACE);
        if (csResources == null) {
            return null;
        }
        PdfObject obj = csResources.get(name);
        return obj instanceof PRIndirectReference ref ? PdfReader.getPdfObject(ref) : obj;
    }

    private static ColorSpaceInfo classifyColorSpaceDefinition(PdfObject direct) {
        if (direct instanceof PdfName name) {
            return new ColorSpaceInfo(literalDeviceColorSpace(name), NO_LAB_WHITE_POINT);
        }
        if (!(direct instanceof PdfArray arr) || arr.size() < 1) {
            return ColorSpaceInfo.UNKNOWN;
        }
        PdfObject head = arr.getDirectObject(0);
        if (CS_ICC_BASED.equals(head)) {
            return new ColorSpaceInfo(kindForComponentCount(iccBasedComponents(arr)), NO_LAB_WHITE_POINT);
        }
        if (CS_CAL_GRAY.equals(head)) {
            return new ColorSpaceInfo(ColorSpaceKind.GRAY, NO_LAB_WHITE_POINT);
        }
        if (CS_CAL_RGB.equals(head)) {
            return new ColorSpaceInfo(ColorSpaceKind.RGB, NO_LAB_WHITE_POINT);
        }
        if (CS_LAB.equals(head)) {
            return new ColorSpaceInfo(ColorSpaceKind.LAB, labWhitePointFrom(arr));
        }
        return ColorSpaceInfo.UNKNOWN;
    }

    private static ColorSpaceKind kindForComponentCount(int n) {
        return switch (n) {
            case 1 -> ColorSpaceKind.GRAY;
            case 3 -> ColorSpaceKind.RGB;
            case 4 -> ColorSpaceKind.CMYK;
            default -> ColorSpaceKind.UNKNOWN;
        };
    }

    /**
     * Reads the {@code /WhitePoint} of a {@code [/Lab dict]} color-space array, or
     * {@link #NO_LAB_WHITE_POINT} if absent/malformed (callers fall back to a default D50 white
     * point).
     */
    private static float[] labWhitePointFrom(PdfArray labArray) {
        if (labArray.size() < 2 || !(labArray.getDirectObject(1) instanceof PdfDictionary dict)) {
            return NO_LAB_WHITE_POINT;
        }
        PdfArray wp = dict.getAsArray(PdfName.WHITEPOINT);
        if (wp == null || wp.size() < 3) {
            return NO_LAB_WHITE_POINT;
        }
        return new float[]{floatAt(wp, 0), floatAt(wp, 1), floatAt(wp, 2)};
    }

    private static Color defaultColorFor(ColorSpaceKind kind) {
        return kind == ColorSpaceKind.CMYK ? cmyk(0, 0, 0, 1f) : Color.BLACK;
    }

    /**
     * Picks numeric operands matching the active color space; non-numeric operands (e.g. pattern names) yield default.
     */
    private static Color colorFromOperands(ColorSpaceKind kind, float[] labWhitePoint, List<PdfObject> operands) {
        int numericCount = countNumericOperands(operands);
        switch (kind) {
            case GRAY -> {
                return numericCount >= 1 ? gray(num(operands, 0)) : defaultColorFor(kind);
            }
            case RGB -> {
                return numericCount >= 3
                        ? rgb(num(operands, 0), num(operands, 1), num(operands, 2)) : defaultColorFor(kind);
            }
            case CMYK -> {
                return numericCount >= 4
                        ? cmyk(num(operands, 0), num(operands, 1), num(operands, 2), num(operands, 3))
                        : defaultColorFor(kind);
            }
            case LAB -> {
                return numericCount >= 3
                        ? labToRgb(labWhitePoint, num(operands, 0), num(operands, 1), num(operands, 2))
                        : defaultColorFor(kind);
            }
            default -> {
                // Color space is unknown / unsupported: infer from operand count instead.
                return colorFromOperandCountOnly(numericCount, operands);
            }
        }
    }

    private static int countNumericOperands(List<PdfObject> operands) {
        int numericCount = 0;
        for (int i = 0; i < operands.size() - 1; i++) {
            if (operands.get(i) instanceof PdfNumber) {
                numericCount++;
            }
        }
        return numericCount;
    }

    private static Color colorFromOperandCountOnly(int numericCount, List<PdfObject> operands) {
        if (numericCount >= 4) {
            return cmyk(num(operands, 0), num(operands, 1), num(operands, 2), num(operands, 3));
        }
        if (numericCount == 3) {
            return rgb(num(operands, 0), num(operands, 1), num(operands, 2));
        }
        if (numericCount == 1) {
            return gray(num(operands, 0));
        }
        return defaultColorFor(ColorSpaceKind.UNKNOWN);
    }

    /**
     * Converts a CIE L*a*b* color (PDF §8.6.5.4) to sRGB via CIEXYZ, using {@code whitePoint}
     * (fewer than 3 elements, e.g. {@link #NO_LAB_WHITE_POINT}, defaults to D50). Lab components
     * are not directly comparable to RGB/gray (L is 0-100, a and b are roughly -100..100), so
     * treating them as raw RGB &mdash; the previous fallback behavior for an unrecognized color
     * space &mdash; produced wrong colors; this does the standard inverse Lab transform instead.
     */
    static Color labToRgb(float[] whitePoint, float lStar, float aStar, float bStar) {
        float[] white = whitePoint.length >= 3 ? whitePoint : DEFAULT_LAB_WHITE_POINT;
        float fy = (lStar + 16f) / 116f;
        float fx = fy + aStar / 500f;
        float fz = fy - bStar / 200f;
        float[] xyz = {
                white[0] * labInverseF(fx),
                white[1] * labInverseF(fy),
                white[2] * labInverseF(fz)
        };
        float[] srgb = CIE_SRGB.fromCIEXYZ(xyz);
        return rgb(clamp01(srgb[0]), clamp01(srgb[1]), clamp01(srgb[2]));
    }

    private static float labInverseF(float t) {
        return t >= 6f / 29f ? t * t * t : 3f * (6f / 29f) * (6f / 29f) * (t - 4f / 29f);
    }

    private static float clamp01(float v) {
        if (v < 0f) {
            return 0f;
        }
        if (v > 1f) {
            return 1f;
        }
        return v;
    }

    private enum ColorSpaceKind { GRAY, RGB, CMYK, LAB, UNKNOWN }

    /**
     * Result of resolving a {@code cs}/{@code CS} operand: the classified {@link ColorSpaceKind}
     * plus, for {@link ColorSpaceKind#LAB}, the color space's {@code /WhitePoint} (or an empty
     * array to use the default) needed to later convert {@code sc}/{@code scn} operands.
     */
    private record ColorSpaceInfo(ColorSpaceKind kind, float[] labWhitePoint) {
        static final ColorSpaceInfo UNKNOWN = new ColorSpaceInfo(ColorSpaceKind.UNKNOWN, NO_LAB_WHITE_POINT);

        // Records generate equals()/hashCode()/toString() from component identity by default,
        // which for an array component compares references rather than content; override
        // explicitly so two infos with equal white points compare equal.
        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof ColorSpaceInfo other)) {
                return false;
            }
            return kind == other.kind && Arrays.equals(labWhitePoint, other.labWhitePoint);
        }

        @Override
        public int hashCode() {
            return 31 * kind.hashCode() + Arrays.hashCode(labWhitePoint);
        }

        @Override
        public String toString() {
            return "ColorSpaceInfo[kind=" + kind + ", labWhitePoint=" + Arrays.toString(labWhitePoint) + "]";
        }
    }

    /**
     * Mutable per-graphics-state snapshot. Not thread-safe.
     */
    private static final class GState {

        Color fillColor = Color.BLACK;
        Color strokeColor = Color.BLACK;
        ColorSpaceKind fillColorSpace = ColorSpaceKind.GRAY;
        ColorSpaceKind strokeColorSpace = ColorSpaceKind.GRAY;
        // Set alongside fillColorSpace/strokeColorSpace whenever a `cs`/`CS` resolves to a Lab
        // color space; NO_LAB_WHITE_POINT (default D50) otherwise. Only meaningful when the
        // paired ColorSpaceKind is LAB.
        float[] fillLabWhitePoint = NO_LAB_WHITE_POINT;
        float[] strokeLabWhitePoint = NO_LAB_WHITE_POINT;
        float fillAlpha = 1.0f;
        float strokeAlpha = 1.0f;

        float lineWidth = 1.0f;
        int lineCap = BasicStroke.CAP_BUTT;
        int lineJoin = BasicStroke.JOIN_MITER;
        float miterLimit = 10.0f;
        float[] dashPattern;
        float dashPhase;
        // PDF §8.4.3.4 stroke-adjustment flag from ExtGState /SA. Tracked for fidelity
        // through q/Q nesting; the actual pixel-snap behavior is provided globally via
        // KEY_STROKE_CONTROL = VALUE_STROKE_NORMALIZE.
        boolean strokeAdjust;

        boolean hasPendingClip;
        int pendingClipRule = Path2D.WIND_NON_ZERO;

        // A pattern that is the fill or stroke colour (set with scn / SCN); null for a plain colour.
        PatternPaint fillPattern;
        PatternPaint strokePattern;

        CMapAwareDocumentFont font;
        // Set instead of font when the current font is a Type 3 font.
        Type3Font type3Font;
        // Set with font when the current font is a Type 0 font with the Identity-H CMap.
        CidFont cidFont;
        float fontSize;
        float charSpacing;
        float wordSpacing;
        float leading;
        float horizontalScaling = 1.0f;
        float textRise;
        // PDF §9.3.3 text rendering mode (Tr): 0=fill, 1=stroke, 2=fill+stroke, 3=invisible,
        // 4-7 add the glyphs to the clipping path in addition to the 0-3 behavior. Clipping
        // is not implemented; modes 4-7 fall back to their 0-3 counterpart (see
        // fillsRenderMode/strokesRenderMode/isInvisibleRenderMode).
        int renderMode;

        GState() {
        }

        GState(GState other) {
            this.fillColor = other.fillColor;
            this.strokeColor = other.strokeColor;
            this.fillColorSpace = other.fillColorSpace;
            this.strokeColorSpace = other.strokeColorSpace;
            this.fillLabWhitePoint = other.fillLabWhitePoint;
            this.strokeLabWhitePoint = other.strokeLabWhitePoint;
            this.fillAlpha = other.fillAlpha;
            this.strokeAlpha = other.strokeAlpha;
            this.lineWidth = other.lineWidth;
            this.lineCap = other.lineCap;
            this.lineJoin = other.lineJoin;
            this.miterLimit = other.miterLimit;
            this.dashPattern = other.dashPattern == null ? null : other.dashPattern.clone();
            this.dashPhase = other.dashPhase;
            this.strokeAdjust = other.strokeAdjust;
            this.fillPattern = other.fillPattern;
            this.strokePattern = other.strokePattern;
            this.font = other.font;
            this.type3Font = other.type3Font;
            this.cidFont = other.cidFont;
            this.fontSize = other.fontSize;
            this.charSpacing = other.charSpacing;
            this.wordSpacing = other.wordSpacing;
            this.leading = other.leading;
            this.horizontalScaling = other.horizontalScaling;
            this.textRise = other.textRise;
            this.renderMode = other.renderMode;
            // hasPendingClip / pendingClipRule are intentionally not copied:
            // the W / W* operators apply to the current path before any q/Q boundary.
            this.hasPendingClip = false;
        }
    }
}

