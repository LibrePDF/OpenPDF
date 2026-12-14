# OpenPDF-html

OpenPDF-html is an HTML-to-PDF rendering engine built on a modernized fork of Flying Saucer, designed to integrate seamlessly with the OpenPDF library and support HTML5 and CSS3 features.

OpenPDF-html is a fork of [Flying Saucer](https://github.com/flyingsaucerproject/flyingsaucer) circa v9.12.0, focused on bringing modern HTML and CSS rendering capabilities to the [OpenPDF](https://github.com/LibrePDF/OpenPDF) library.

## Purpose

The goal of this project is to upgrade and maintain the HTML-to-PDF rendering engine, ensuring support for modern web standards. This enables developers to generate high-quality PDF documents from HTML5 and CSS3 content using OpenPDF.

## Getting Started

OpenPDF-html requires Java 25 or later. Add it to your Maven project:

```xml
<dependency>
  <groupId>com.github.librepdf</groupId>
  <artifactId>openpdf-html</artifactId>
  <version>4.0.0</version>
</dependency>
```

It depends on `openpdf` and on [htmlunit-neko](https://github.com/HtmlUnit/htmlunit-neko) only. It has no logging dependency, see [Logging](#logging).

## License

This project is licensed under the **GNU Lesser General Public License (LGPL)**.

[![License (LGPL version 2.1)](https://img.shields.io/badge/license-GNU%20LGPL%20version%202.1-blue.svg?style=flat-square)](https://opensource.org/licenses/LGPL-2.1)

## Features

- Modern HTML5 support (in progress)
- Uses [htmlunit-neko](https://github.com/HtmlUnit/htmlunit-neko) as HTML parser, enabling HTML5-compliant parsing with error tolerance
- Improved CSS3 compatibility
- Seamless integration with OpenPDF
- Modular architecture for easier maintenance and extension
- API compatible with Flying Saucer, except that the package names are `org.openpdf` instead of `org.xhtmlrenderer`.
- Written in modern Java, with a hand-written CSS tokenizer that handles malformed style sheets in linear time.
- SVG images, inline `<svg>` or in `<img>`, drawn as vector graphics without extra dependencies, see [SVG](#svg).
- CSS flexbox layout with `display: flex`, see [Flexbox](#flexbox).
- CSS custom properties and `var()`, see [CSS custom properties](#css-custom-properties).
- Tagged PDF for accessibility, with output that conforms to PDF/UA-1, see [Tagged PDF and PDF/UA](#tagged-pdf-and-pdfua).
- PDF/A for archiving, from PDF/A-1 to PDF/A-4, see [PDF/A](#pdfa).
- Support of glyph layout for [DIN 91379](https://en.wikipedia.org/wiki/DIN_91379) and complex scripts, see [Wiki](https://github.com/LibrePDF/OpenPDF/wiki/Accents,-DIN-91379,-non-Latin-scripts).

### htmlunit-neko Parser Integration

OpenPDF-html leverages the htmlunit-neko parser for HTML5-compliant parsing with the following features:

- **Error Tolerant**: Handles malformed HTML gracefully by automatically fixing common mistakes
- **HTML5 Compliant**: Supports modern HTML5 semantic elements (`header`, `footer`, `nav`, `article`, `section`, `aside`, `main`, `figure`, etc.)
- **Data Attributes**: Full support for HTML5 `data-*` attributes
- **Void Elements**: Proper handling of HTML5 void elements (`br`, `hr`, `img`, `input`, etc.)
- **Configurable**: Extensive configuration options for parsing behavior

#### Using HtmlResource for Direct DOM Parsing

For direct HTML parsing using htmlunit-neko's DOMParser:

```java
import org.openpdf.resource.HtmlResource;
import org.openpdf.resource.HtmlParserConfig;
import org.w3c.dom.Document;

String html = "<html><body><h1>Hello</h1></body></html>";

// Parse an HTML string with the default settings
Document document = HtmlResource.load(html).getDocument();

// Parse with a custom configuration
HtmlParserConfig config = HtmlParserConfig.builder()
    .reportErrors(true)
    .allowSelfClosingTags(true)
    .encoding("UTF-8")
    .build();
Document configured = HtmlResource.load(html, config).getDocument();
```

#### Configuring the Parser of a Rendered Document

The same configuration applies to the documents that `ITextRenderer` renders:

```java
ITextRenderer renderer = new ITextRenderer();
renderer.setDocumentFromString(html, null, HtmlParserConfig.builder()
    .allowSelfClosingTags(true)
    .build());
```

#### Available Configuration Options

| Option | Default | Description |
|--------|---------|-------------|
| `reportErrors` | false | Enable detailed error reporting during parsing |
| `allowSelfClosingTags` | false | Allow XHTML-style self-closing tags (`<div/>`) |
| `allowSelfClosingIframe` | false | Allow self-closing iframe tags |
| `parseNoScriptContent` | true | Parse content within `<noscript>` as HTML |
| `scriptStripCommentDelims` | false | Strip HTML comment delimiters from scripts |
| `styleStripCommentDelims` | false | Strip HTML comment delimiters from styles |
| `elementNameCase` | default | Element name handling: "upper", "lower", "default" |
| `attributeNameCase` | default | Attribute name handling: "upper", "lower", "default" |
| `encoding` | auto | Character encoding (e.g., "UTF-8") |


## Example

You can find a simple working example here:  [HelloWorldPdf.java](https://github.com/LibrePDF/OpenPDF/blob/master/openpdf-html/src/test/java/org/openpdf/pdf/HelloWorldPdf.java)

```java
import org.openpdf.pdf.ITextRenderer;
import java.io.FileOutputStream;

public class HelloWorldPdf {
    public static void main(String[] args) throws Exception {
        String html = """
            <html>
              <head>
                <style>
                  body { font-family: sans-serif; }
                  h1 { color: navy; }
                </style>
              </head>
              <body>
                <h1>Hello, World!</h1>
                <p>This PDF was generated using openpdf-html.</p>
              </body>
            </html>
            """;

        try (FileOutputStream outputStream = new FileOutputStream("openpdf-html-hello.pdf")) {
            ITextRenderer renderer = new ITextRenderer();
            renderer.setDocumentFromString(html);
            renderer.layout();
            renderer.createPDF(outputStream);
        }

        System.out.println("PDF created: openpdf-html-hello.pdf");
    }
}
```

## SVG

Inline `<svg>` elements and SVG files in `<img src="...">`, including `data:image/svg+xml` URIs, are drawn as vector
graphics in the PDF. The renderer is part of openpdf-html and needs no other library.

```html
<p>Logo: <img src="logo.svg" style="width: 120px"/></p>
<svg width="200" height="100" viewBox="0 0 200 100">
  <rect x="10" y="10" width="80" height="40" rx="5" fill="steelblue"/>
  <text x="100" y="80" font-size="16">Vector text</text>
</svg>
```

Supported are the basic shapes, `path`, `g`, `svg`, `use`, `symbol`, `text`, transforms, `viewBox`, fill, stroke,
opacity and dashes, set with attributes or `style`, linear and radial gradients, clipping paths, masks and markers.
Text uses the fonts of the document. Gradients on strokes and text are drawn in one color, the average of their stops.
Patterns, filters, `image` and CSS style sheets inside SVG are not supported yet. Filters such as blurs work on pixels,
which PDF can't draw, so elements with a filter are drawn without it.

## Flexbox

`display: flex` and `display: inline-flex` lay out the children of an element in a row or a column, as in
[CSS Flexible Box Layout](https://www.w3.org/TR/css-flexbox-1/).

```html
<div style="display: flex; gap: 12px; align-items: center">
  <img src="logo.svg" style="width: 60px"/>
  <div style="flex: 1">Takes the space that is left</div>
  <div style="margin-left: auto">On the right</div>
</div>
```

Supported are `flex-direction`, `flex-wrap` for rows, `flex-flow`, `justify-content`, `align-items`, `align-self`,
`flex-grow`, `flex-shrink`, `flex-basis`, `flex`, `order`, `gap`, `row-gap`, `column-gap` and `auto` margins. Flex
containers can be nested, and the items of a column follow `page-break-before`, `page-break-after` and
`page-break-inside`.

Not supported yet are `align-content`, wrapping of columns, and alignment on the baseline, which aligns the items at
the start. `min-width` has no `auto` value: an item does not get narrower than its longest word, unless it has an
`overflow` other than `visible`. CSS grid is not supported.

## CSS custom properties

A custom property is a value with a name. Other declarations use it with `var()`, as in
[CSS Custom Properties for Cascading Variables](https://www.w3.org/TR/css-variables-1/).

```html
<style>
  :root { --accent: #0a7; --gap: 12px; --title: "Report"; }
  h1 { color: var(--accent); margin: 0 0 var(--gap); }
  .note { border: 1px solid var(--accent); padding: var(--gap, 8px); }
  .warning { --accent: #c00; }
  @page { margin: 20mm; @top-right { content: var(--title); color: var(--accent); } }
</style>
```

- A custom property is inherited, and an element can give it another value for itself and its children, as
  `.warning` does here. The name is case-sensitive.
- `var(--name, fallback)` has the fallback value when the custom property has no value.
- `var()` can be in the value of every property, also of a shorthand property such as `margin` or `font`, in an
  argument of a function such as `rgb()`, in the `content` of `::before` and `::after`, in a `style` attribute
  and in the value of another custom property.
- An `@page` rule and its margin boxes have the custom properties of the root element, and an `@page` rule can
  declare custom properties for its pages.
- A declaration is ignored if its custom property has no value and there is no fallback value, or if the value is
  not valid for the property with the custom property in it. The property is then inherited or has its initial
  value, also when another rule has a declaration for it. The log has a warning.
- Custom properties that refer to each other in a circle have no value.

`CalculatedStyle.getCustomProperties()` returns the custom properties of an element. The `:root` pseudo-class
selects the root element.

Not supported are `calc()`, the `@property` rule, `var()` in an `@font-face` rule and the declaration of a
custom property in a margin box of a page.

## Tagged PDF and PDF/UA

A tagged PDF has a structure tree that tells what the content of the pages is, in the order in which it is
read. Assistive technology such as a screen reader needs it, and PDF/UA and the level A of PDF/A require it.
Tagging is off by default:

```java
ITextRenderer renderer = new ITextRenderer();
renderer.getFontResolver().addFont("fonts/Arimo-Regular.ttf", BaseFont.IDENTITY_H, true);
renderer.setPDFUAConformance(PdfWriter.PDFUA1);   // a tagged PDF that declares PDF/UA-1
// renderer.setTagged(true);                      // or only a tagged PDF
renderer.setDocumentFromString(html);
renderer.layout();
renderer.createPDF(outputStream);
```

The structure tree is built from the elements of the document:

| HTML                                             | Structure                                                  |
|--------------------------------------------------|------------------------------------------------------------|
| `html`                                           | `Document`                                                 |
| `h1` to `h6`, `p`, `pre`                         | `H1` to `H6`, `P`                                          |
| `div` and other blocks, `section`, `article`     | `Div`, `Sect`, `Art`                                       |
| `blockquote`                                     | `BlockQuote`                                               |
| `ul`, `ol`, `li`                                 | `L`, `LI` with `Lbl` for the marker and `LBody`            |
| `table`, `caption`, `thead`, `tbody`, `tfoot`    | `Table`, `Caption`, `THead`, `TBody`, `TFoot`              |
| `tr`, `th`, `td`                                 | `TR`, `TH` with `Scope`, `TD`, both with their spans       |
| `a` with `href`                                  | `Link` with the link annotation                            |
| `img`, inline `svg` with a `title`               | `Figure` with the `alt` text                               |
| text beside other elements                       | `Span` in a paragraph, `P` in a block                      |

Backgrounds, borders, the content of the page margins, and a table header or footer that is repeated on the
next page are marked as artifacts. So is an image with an empty `alt` attribute.

A PDF/UA-1 document also needs what only its author can give. A validator such as
[veraPDF](https://verapdf.org/) reports what is missing:

- a title in the `title` element and a language in the `lang` attribute of the `html` element,
- fonts that are embedded: the standard fonts of a PDF, which are the default, are not, so add fonts with
  `ITextFontResolver.addFont` or with `-fs-pdf-font-embed: embed` in an `@font-face` rule,
- an `alt` attribute for every image, and heading levels that are not skipped.

PDF/UA-1 can be combined with PDF/A-2a or PDF/A-3a, see [PDF/A](#pdfa).

Limitations: form controls are not tagged, generated content of `::before` in an element that also has child
elements is read after them, and PDF/UA-2 is not supported. The structure tree makes the file larger;
`PdfWriter.setFullCompression()` in a `PDFCreationListener` reduces that.

## PDF/A

PDF/A is the ISO standard for PDF documents that are kept for a long time. Set the conformance, and the PDF
declares it and has what PDF/A requires of the file:

```java
ITextRenderer renderer = new ITextRenderer();
renderer.getFontResolver().addFont("fonts/Arimo-Regular.ttf", BaseFont.IDENTITY_H, true);
renderer.setPDFXConformance(PdfWriter.PDFA2B);
renderer.setDocumentFromString(html);
renderer.layout();
renderer.createPDF(outputStream);
```

| Standard | Conformance of `PdfWriter`     |
|----------|--------------------------------|
| PDF/A-1  | `PDFA1B`, `PDFA1A`             |
| PDF/A-2  | `PDFA2B`, `PDFA2U`, `PDFA2A`   |
| PDF/A-3  | `PDFA3B`, `PDFA3U`, `PDFA3A`   |
| PDF/A-4  | `PDFA4`                        |

OpenPDF-html adds:

- the XMP metadata with the PDF/A identification,
- the output intent sRGB, which is the colour space of the colours of CSS, unless the application has set an
  output intent with `PdfWriter.setOutputIntents` in a `PDFCreationListener`,
- for the level A (`PDFA1A`, `PDFA2A`, `PDFA3A`) the structure tree of a
  [tagged PDF](#tagged-pdf-and-pdfua).

The document must give the rest. The PDF is not created when it does not: a `PdfXConformanceException` is
thrown instead.

- All fonts must be embedded: the standard fonts of a PDF, which are the default, are not, so add fonts with
  `ITextFontResolver.addFont` or with `-fs-pdf-font-embed: embed` in an `@font-face` rule.
- PDF/A-1 does not allow transparency: the property `opacity`, a colour with an alpha value and an image
  with an alpha channel need PDF/A-2 or later.

Limitations: a document with form controls cannot be PDF/A, because the controls use a standard font. A colour
of `cmyk()` is written as a device colour that the output intent sRGB does not cover, so a PDF with such a
colour does not conform. PDF/UA-1 cannot be combined with PDF/A-1a when a font is embedded as a subset. A
validator such as [veraPDF](https://verapdf.org/) tells whether a PDF conforms.

## Logging

OpenPDF-html logs with the `System.Logger` of the JDK, under logger names such as `org.openpdf.load`,
`org.openpdf.css-parse` and `org.openpdf.render`. Logging is off by default.

- Turn it on with `XRLog.setLoggingEnabled(true)` or the system property `xr.util-logging.loggingEnabled=true`.
- By default the messages go to `java.util.logging`.
- To send them to SLF4J, add `org.slf4j:slf4j-jdk-platform-logging` together with an SLF4J binding.
- To send them to Log4j, add `org.apache.logging.log4j:log4j-jpl`.
- `XRLog.setLoggerImpl(...)` plugs in your own `XRLogger`.



## Related Projects

- [Flying Saucer (original project)](https://github.com/flyingsaucerproject/flyingsaucer)
- [OpenPDF](https://github.com/LibrePDF/OpenPDF)
- [htmlunit-neko](https://github.com/HtmlUnit/htmlunit-neko)

## Roadmap

- Refactor architecture for better modularity
- Add support for HTML5 tags and CSS3 properties
- Add comprehensive tests and sample HTML templates
- JavaScript

## Contributions

Contributions are welcome! Feel free to submit issues, pull requests, or ideas to help improve HTML and CSS support in OpenPDF.

## History

OpenPDF-html is a fork of [Flying Saucer](https://github.com/flyingsaucerproject/flyingsaucer) forked in June 2025 and is used in accordance with its [license](https://github.com/flyingsaucerproject/flyingsaucer/blob/main/LICENSE-LGPL-2.1.txt).

## Flying Saucer – Origins

- **Founded**: 2004  
- **Founder**: Josh Marinacci  
- **Where**: Launched on Java.net as an open-source project  
- **Why**: To build a **pure-Java XHTML + CSS 2.1 renderer**—simpler than full browser engines like Gecko/WebKit.  
- **Goal**: Standards-compliant rendering for embedding in Java apps or generating PDFs (with iText), without scripting or heavy browser features.  
- **Notable**: Sun Microsystems once considered bundling it with F3 (early JavaFX Script), but it stayed independent.  
- **License**: LGPL



