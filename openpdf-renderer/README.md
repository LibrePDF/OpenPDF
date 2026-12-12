# OpenPDF-renderer

OpenPDF-renderer is a pure Java library for rendering PDF files as images using Java2D.
It provides a lightweight way to convert PDF pages into BufferedImage objects suitable for
display in Swing applications or saving to image files.
Since 3.0.5 it uses `openpdf-core` (`com.github.librepdf:openpdf`) as its PDF parser.

## Features

- 🎨 **Pure Java PDF Rendering** - No native dependencies required
- 📄 **PDF 1.4 Support** - Renders subset of PDF 1.4 specification
- 🖼️ **Multiple Image Formats** - Convert to PNG, JPEG, or any ImageIO-supported format
- 🎯 **Swing Integration** - Direct rendering to Swing components
- 🔤 **Font Support** - Embedded TrueType, OpenType and Type 1 fonts, Type 3 fonts, and the fonts of the platform for the others
- 🎨 **Patterns & Shadings** - Tiling patterns, shading patterns, and axial and radial shadings
- 🌈 **Color Spaces** - RGB, CMYK, Gray, Indexed, Lab and ICC-based color spaces
- 📝 **Annotations** - Appearance streams of annotations

## Maven Dependency

Add OpenPDF Renderer to your project:

```xml
<dependency>
    <groupId>com.github.librepdf</groupId>
    <artifactId>openpdf-renderer</artifactId>
    <version>3.0.1-SNAPSHOT</version>
</dependency>
```

## Migration to openpdf-core parser

Starting in **3.0.5**, `openpdf-renderer` depends on `openpdf-core`
(`com.github.librepdf:openpdf`) and exposes a new bridge entry point,
[`org.openpdf.renderer.core.OpenPdfCoreRenderer`](src/main/java/org/openpdf/renderer/core/OpenPdfCoreRenderer.java),
which uses `org.openpdf.text.pdf.PdfReader` to parse PDF documents.

The parser that came with the renderer, and everything that was built on it, was deprecated
in 3.0.5 and is removed in **4.0.0**. This is the `org.openpdf.renderer` package and its
subpackages, apart from `org.openpdf.renderer.core`: `PDFFile`, `PDFPage`, `PDFParser`,
`PDFRenderer`, `decode.PDFDecoder` and the classes for fonts, color spaces, functions, patterns,
annotations and actions that they used. OpenPDF 3.0.x still has them. See
[Migrating from `PDFFile` and `PDFPage`](#migrating-from-pdffile-and-pdfpage) below.

### Why?

- **Consistency** &mdash; identical PDF interpretation between the core library
  and the renderer.
- **Maintenance** &mdash; one parser to fix bugs and apply security patches in.
- **Reliability** &mdash; leverages the battle-tested parsing engine in
  `openpdf-core`.
- **Focus** &mdash; rendering development can concentrate on the Java2D / Swing
  integration rather than re-implementing PDF parsing.

### Recommended new usage

```java
import org.openpdf.renderer.core.OpenPdfCoreRenderer;
import javax.imageio.ImageIO;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;

try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(new File("document.pdf"))) {
    int pages          = renderer.getNumPages();
    Rectangle2D size   = renderer.getPageSize(1);     // 1-based
    int rotation       = renderer.getPageRotation(1);
    Map<String,String> metadata = renderer.getMetadata();
    String title       = renderer.getMetadata("Title");
    String pageText    = renderer.getTextFromPage(1);  // openpdf-core text extraction

    BufferedImage img  = renderer.renderPage(1, 150f); // 150 DPI, ARGB
    ImageIO.write(img, "png", new File("page1.png"));
}
```

### Status

`openpdf-renderer` now uses `openpdf-core` for **all** PDF parsing, including
the per-operator content-stream walking that drives Java2D rasterization.

| Capability | Backend |
|---|---|
| Open file / `Path` / `InputStream` / `byte[]` | `openpdf-core` (`PdfReader`) |
| Page count, page size, rotation | `openpdf-core` (`PdfReader`) |
| Document metadata (`getMetadata`) | `openpdf-core` (`PdfReader#getInfo`) |
| Page text extraction (`getTextFromPage`) | `openpdf-core` (`PdfTextExtractor`) |
| Decoded page content stream (`getPageContent`) | `openpdf-core` (`PdfReader#getPageContent`) |
| Content-stream operator listing (`getContentOperators`) | `openpdf-core` (`PdfContentParser`) |
| Page rasterization (`renderPage`) | `openpdf-core` (`PdfContentParser`) → Java2D via `OpenPdfCorePageRenderer` |

The Java2D rasterizer (`OpenPdfCorePageRenderer`) supports a broad subset of
PDF content-stream operators &mdash; sufficient for typical text + vector PDFs:

| Category | Operators |
|---|---|
| Graphics state | `q`, `Q`, `cm`, `gs` (alpha `CA`/`ca`, line styling `LW`/`ML`/`LC`/`LJ`/`D`, stroke-adjust `SA`) |
| Line style | `w` (including the PDF §8.4.3.2 zero-width hairline rule), `J`, `j`, `M`, `d`, `i` |
| Path construction | `m`, `l`, `c`, `v`, `y`, `re`, `h` |
| Path painting | `S`, `s`, `f`, `F`, `f*`, `B`, `B*`, `b`, `b*`, `n` |
| Clipping | `W`, `W*` |
| Colors (Device + ICCBased/CalGray/CalRGB/Lab) | `g`, `G`, `rg`, `RG`, `k`, `K`, `cs`, `CS`, `sc`, `SC`, `scn`, `SCN` |
| Text state | `BT`, `ET`, `Tf`, `Tc`, `Tw`, `TL`, `Tz`, `Td`, `TD`, `Tm`, `T*`, `Ts`, `Tr` |
| Text showing | `Tj`, `TJ`, `'`, `"` |
| XObjects | `Do` (see below) |

| Marked content / compatibility (no-op) | `BMC`, `BDC`, `EMC`, `MP`, `DP`, `BX`, `EX` |

XObject coverage:

- Form XObjects render recursively, applying their own `/Matrix` and `/BBox`
  under the current CTM with full state save/restore.
- Image XObjects decode via `ImageIO` for JPEG (`DCTDecode`) and JPEG 2000
  (`JPXDecode`, where the runtime supports it), and via a manual raster
  builder for DeviceGray, DeviceRGB and DeviceCMYK streams with 1, 2, 4 or
  8 bits per component that are uncompressed or have Flate, LZW or CCITT
  fax compression (CMYK approximated to sRGB on the fly). Indexed color
  images with 1, 2, 4 or 8 bits per pixel are expanded through their palette
  into the base color space (DeviceGray / DeviceRGB / DeviceCMYK).
- Scanned documents: black and white images with CCITT Group 3 or Group 4
  compression (`CCITTFaxDecode`) are drawn, and so are image masks
  (`/ImageMask true`), which are painted like a stencil with the fill color.
  An image of one bit per pixel that is drawn at less than half its size,
  such as a 300 dpi scan on a screen, is averaged to gray, so thin lines and
  small text stay readable. JBIG2 compression is not supported yet, and
  neither are inline images with less than 8 bits per component.
- An image's `/SMask` (soft mask, PDF §11.6.5.3) is decoded as an 8-bit
  DeviceGray alpha channel and composited onto it &mdash; the mechanism behind
  transparent-background PNGs (logos, product photos, ...) embedded in a PDF.
  The soft mask may be JPEG/JPX, Flate-decoded or uncompressed, and its own
  `/Width`/`/Height` need not match the base image (resampled with nearest-
  neighbor when they differ).
- An image's `/Mask` is applied when it has no soft mask. With color key
  masking (an array of color ranges, PDF §8.9.6.4) the pixels whose samples
  are in the ranges are transparent, for images with 8 bits per component
  that are not JPEG or JPEG 2000, and for an Indexed image the ranges are
  palette indices. With explicit masking (a 1-bit image mask, PDF §8.9.6.3)
  the pixels that the mask leaves out are transparent, and the mask is
  scaled to the image when their sizes differ. An image mask with JBIG2
  compression is not read, and the image is drawn without it.

Color spaces: `cs`/`CS` resolve literal device names (`/DeviceGray`,
`/DeviceRGB`, `/DeviceCMYK`) directly, and also resolve any other name
through the page's `/ColorSpace` resource dictionary (PDF §8.6.3) &mdash;
the common case being a named `ICCBased` color space (classified by its
stream's `/N` component count into gray/RGB/CMYK), `CalGray`, `CalRGB`,
or `Lab` (converted via the standard CIE L\*a\*b\* &rarr; XYZ &rarr; sRGB
transform, using the color space's own `/WhitePoint` when present, D50
otherwise). Color spaces this renderer doesn't specifically understand
(Separation, DeviceN, Indexed, Pattern, ...) fall back to inferring
gray/RGB/CMYK from the `sc`/`scn` operand count, which is usually right
for those color spaces' most common shapes but not guaranteed.

Text rendering: for each `Tf`-selected font, the renderer pulls the
embedded font program (`FontFile2`/`FontFile3`/`FontFile`) out of the
FontDescriptor and loads it via `java.awt.Font.createFont`. Embedded
TrueType fonts therefore render with their own glyph shapes. When a
font isn't embedded (or the embedded program can't be loaded), the
renderer falls back to a generic Java2D family picked by PostScript-name
heuristics &mdash; glyph widths from the PDF font are still respected,
but shapes are only approximate.

The text rendering mode (`Tr`, PDF §9.3.3) is honored: mode 0 fills glyphs
(the default), mode 1 strokes their outlines in the current stroke color/line
style, mode 2 fills then strokes, and modes 3 and 7 are invisible &mdash; the
glyphs are not painted at all, which is exactly what scanned-PDF / OCR
workflows rely on to lay an invisible, searchable text layer over a page-image
XObject. Modes 4-6 (which additionally add the glyphs to the clipping path)
render using their 0-2 fill/stroke behavior but do not affect the clip, since
text-based clipping paths are not implemented.

Tables: `OpenPdfCorePageRenderer` honors the PDF §8.4.3.2 zero-width hairline
rule (`w 0` strokes are rendered as one device pixel rather than collapsing to
nothing under the page CTM), reads dash patterns and the stroke-adjust flag
from ExtGState (`D`, `SA`), and enables Java2D `KEY_STROKE_CONTROL =
VALUE_STROKE_NORMALIZE` so that 0.5pt table borders snap to integer device
pixels instead of smearing across two rows of antialiased pixels. Full
`PdfPTable` output (cell-background fills, colored borders, header rows and
cell text) is exercised by the renderer's test suite.

Inline images (`BI`/`ID`/`EI`) are now rendered: a preprocess pass promotes
each inline image into a synthetic Image XObject (with JPEG framing detected
by the JPEG `FFD9` end-of-image marker when the filter is `DCTDecode` to
sidestep the ambiguous whitespace-bounded `EI` heuristic), then the rest of
the renderer treats it like any other XObject. Uncompressed, Flate-decoded
and JPEG inline images are supported. Shading (`sh`), pattern / shading
colors and type 3 font glyph operators are silently ignored. Pages that
rely heavily on those features may render with missing content. Adding more
operators is a localized change in `OpenPdfCorePageRenderer`.

Annotations: after the page content stream, each entry in `/Annots` has its
normal appearance stream (`/AP /N` &mdash; directly a stream, or a
sub-dictionary of named states selected by `/AS`, e.g. a checkbox's
`/Yes`/`/Off`) rendered at its `/Rect`, per the PDF §12.5.5 placement
algorithm (the appearance's `/BBox` is mapped through its own `/Matrix`,
then fitted to `/Rect` by independent X/Y scale + translate). This covers
stamps, highlights, free text callouts, square/circle markup, and filled-in
form field appearances &mdash; anything a PDF producer already baked into an
appearance stream. Annotations flagged Hidden or NoView (`/F` bits 2/6),
Popup annotations, and annotations with no usable `/AP` (or an `/AS` that
doesn't resolve to a state) are skipped; the renderer doesn't synthesize an
appearance (e.g. a Link's default invisible border) when one isn't present.

Patterns, shadings and fonts:

- **Shadings** (`sh`, and shading patterns): axial (type 2) and radial (type 3) shadings, with sampled
  (type 0), exponential (type 2) and stitching (type 3) functions. A radial shading whose circles have
  different centres is an approximation. Function-based shadings (type 1), mesh shadings (types 4 to 7)
  and PostScript calculator functions (type 4) are not drawn.
- **Patterns** (`/Pattern` colour space with `scn` / `SCN`): coloured and uncoloured tiling patterns and
  shading patterns, for fills, strokes and text. The cell of a tiling pattern is drawn once at the
  resolution of the page, with at most 4 million pixels, and then repeated.
- **Type 3 fonts**: the content stream of every glyph is drawn, in the colour of the text for glyphs
  that declare themselves uncoloured (`d1`).
- **Embedded fonts**: TrueType (`/FontFile2`), OpenType (`/FontFile3`) and Type 1 (`/FontFile`) programs
  are loaded. A bare CFF program (`/FontFile3` with `/Type1C` or `/CIDFontType0C`) is not; such a font
  and a font that is not embedded are drawn with a font of the platform.

The renderer that was removed in 4.0.0 drew some of what is still missing here. If you need that,
stay on OpenPDF 3.0.x for now.

## Quick Start

### Basic PDF to Image Conversion

`org.openpdf.renderer.core.OpenPdfCoreRenderer` is the recommended entry point.
It uses `openpdf-core` (`PdfReader`) for parsing and Java2D for rasterization.

```java
import org.openpdf.renderer.core.OpenPdfCoreRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

public class PdfToImageExample {

    public static void main(String[] args) throws IOException {
        try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(new File("document.pdf"))) {
            // Render the first page (1-based) at 150 DPI as TYPE_INT_ARGB.
            BufferedImage page = renderer.renderPage(1, 150f);
            ImageIO.write(page, "png", new File("output.png"));
            System.out.println("PDF page rendered successfully!");
        }
    }
}
```

### Document inspection

```java
try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(new File("document.pdf"))) {
    int pages         = renderer.getNumPages();
    var size          = renderer.getPageSize(1);     // 1-based
    int rotation      = renderer.getPageRotation(1);
    var metadata      = renderer.getMetadata();      // unmodifiable Map<String,String>
    String title      = renderer.getMetadata("Title");
    String pageText   = renderer.getTextFromPage(1); // openpdf-core text extraction
    // List<String>, e.g. [q, BT, Tf, Td, Tj, ET, Q]
    var operators     = renderer.getContentOperators(1);
}
```

### Rendering directly to a `Graphics2D`

Avoid the intermediate `BufferedImage` when the caller already has a target
surface (Swing component, printer, SVG-backed graphics, ...):

```java
try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(new File("document.pdf"))) {
    BufferedImage out = new BufferedImage(800, 1000, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g2 = out.createGraphics();
    try {
        renderer.renderPage(1, g2, 800, 1000); // fit page to the box, preserve aspect
    } finally {
        g2.dispose();
    }
}
```

### Batch rendering

```java
try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(new File("document.pdf"))) {
    List<BufferedImage> pages = renderer.renderAllPages(150f);
    for (int i = 0; i < pages.size(); i++) {
        ImageIO.write(pages.get(i), "png", new File("page-" + (i + 1) + ".png"));
    }
}
```

## Migrating from `PDFFile` and `PDFPage`

`PDFFile`, `PDFPage` and the other classes of the old renderer are removed in 4.0.0.
Use `OpenPdfCoreRenderer` instead:

| Removed API | Replacement on `OpenPdfCoreRenderer` |
|---|---|
| `new PDFFile(ByteBuffer)` | `new OpenPdfCoreRenderer(File \| Path \| InputStream \| byte[])` |
| `pdf.getNumPages()` | `renderer.getNumPages()` |
| `pdf.getPage(n).getBBox()` | `renderer.getPageSize(n)` |
| `page.getImage(w, h, rect, ...)` | `renderer.renderPage(n, dpi)` |
| Manual DPI scaling via `getBBox()` | Pass `dpi` directly to `renderPage` |
| (no equivalent) | `renderer.getMetadata()`, `getTextFromPage(n)`, `getContentOperators(n)` |

## Examples

For complete working examples, see
[OpenPdfCoreRendererTest.java](https://github.com/LibrePDF/OpenPDF/blob/master/openpdf-renderer/src/test/java/org/openpdf/renderer/core/OpenPdfCoreRendererTest.java).

## Building and Testing

### Build the Project

```bash
mvn clean install
```

### Run Tests

```bash
mvn test
```

### Generate Javadoc

```bash
mvn javadoc:javadoc
```

## Important Notes

- **Package Naming**: Classes have been renamed from `com.sun.pdfview` to `org.openpdf.renderer`
- **Encryption**: PDF decryption features have been removed from this module
- **Page Indexing**: Page numbers are 1-based (first page is index 1, not 0)
- **Thread Safety**: An `OpenPdfCoreRenderer` is not thread-safe; synchronize access if needed
- **Removed APIs**: `PDFFile`, `PDFPage`, `PDFParser`, `org.openpdf.renderer.decode.PDFDecoder` and the
  other classes of the old renderer are removed in 4.0.0. Use `org.openpdf.renderer.core.OpenPdfCoreRenderer`.

## Supported PDF Features

| Feature | Support Level |
|---------|---------------|
| PDF 1.4 Specification | ✅ Partial |
| Basic Text Rendering | ✅ Full |
| Embedded TrueType, OpenType and Type 1 Fonts | ✅ Full |
| Type 3 Fonts | ✅ Full |
| Bare CFF Fonts and Fonts That Are Not Embedded | ⚠️ Drawn with a font of the platform |
| Tiling and Shading Patterns | ✅ Full |
| Axial and Radial Shadings | ✅ Partial |
| Mesh and Function-Based Shadings | ❌ Not drawn |
| RGB Color Space | ✅ Full |
| CMYK Color Space | ✅ Full |
| ICC Profiles | ✅ Full |
| Images (JPEG, PNG) | ✅ Full |
| Transparency | ✅ Partial |
| Annotations | ⚠️ Appearance streams only (no synthesized default appearances) |
| Forms | ⚠️ Limited |
| Encryption | ❌ Removed |

## Troubleshooting

### Common Issues

**Issue**: Font rendering issues
```
Solution: Fonts that are not embedded as TrueType, OpenType or Type 1 are drawn with a font of the platform
```

**Issue**: Out of memory errors with large PDFs
```
Solution: Increase JVM heap size with -Xmx flag (e.g., -Xmx2g)
```

### Getting Help

- Report bugs: [GitHub Issues](https://github.com/LibrePDF/OpenPDF/issues)
- Contribute: See [CONTRIBUTING.md](../CONTRIBUTING.md)
- License: [LGPL 2.1](LICENSE.txt)

## Usage

### Advanced: Rendering with Custom Resolution

```java
import org.openpdf.renderer.core.OpenPdfCoreRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

try (OpenPdfCoreRenderer renderer = new OpenPdfCoreRenderer(new File("document.pdf"))) {
    for (int i = 1; i <= renderer.getNumPages(); i++) {
        BufferedImage img = renderer.renderPage(i, 300f); // 300 DPI
        ImageIO.write(img, "png", new File("page-" + i + ".png"));
    }
}
```

The returned image is a `BufferedImage` of type `TYPE_INT_ARGB` whose dimensions
are the page size (in PDF user space units, i.e. 1/72 inch) scaled by
`dpi / 72`. Antialiasing for shapes and text is enabled by default.

## License

This project is licensed under the **GNU Lesser General Public License (LGPL) version 2.1**. 

[![License (LGPL version 2.1)](https://img.shields.io/badge/license-GNU%20LGPL%20version%202.1-blue.svg?style=flat-square)](http://opensource.org/licenses/LGPL-2.1)



OpenPDF-renderer is a fork from https://github.com/katjas/PDFrenderer (forked from http://java.net/projects/pdf-renderer) forked in june 2025, and is used in accordance with the license: https://github.com/katjas/PDFrenderer/blob/master/LICENSE.txt

### PDFRenderer – Background & Origin

- **Background – Sun Labs**  
  - Researchers at **Sun Labs** created the **all-Java PDF Renderer** to drive a lightweight PDF viewer for OpenOffice, rendering content via Java2D without needing full browser or native libraries.  


- **Open-Sourcing of the Project**  
  - When the internal needs waned, Sun Labs offered the project for open-source release. It was adopted and championed by **Josh Marinacci** and **Richard Bair** (of SwingLabs fame).  
  - **Tom Oke** took lead in further development, and the first open-source release appeared publicly in **December 2007**, under the **LGPL license**.  

- **Key Motivations**  
  - Java lacked a built-in way to render PDFs. This project enabled:
    - Previewing PDFs in Swing applications,
    - Rendering pages as images for printing or embedding,
    - Using pure Java (Java2D) without external dependencies.  

- **Legacy & Influence**  
  - **katjas/PDFrenderer** is a modern GitHub-hosted fork of the java.net version. Its goal: fix bugs, improve functionality, and modernize the rendering pipeline.  
  - Enhancements include:
    - Better colour space handling,
    - Support for more PDF features (annotations, fonts, JBIG2 decoding, etc.).  




