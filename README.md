# OpenPDF is an open source Java library for PDF files

OpenPDF is an open-source Java library for creating, editing, rendering, and encrypting PDF documents, as well as
generating PDFs from HTML. It is licensed under the LGPL and MPL open source licenses.
We welcome contributions from other developers. Please feel free to submit pull-requests and bug reports to this GitHub
repository.

## Features

The features of OpenPDF include:

* [Openpdf](openpdf-core) Creating PDFs: You can use OpenPDF to create new PDF documents from scratch.
* Manipulating Existing PDFs: OpenPDF allows you to modify existing PDF documents by adding or removing pages, modifying
  text, and more.
* [Openpdf-html](openpdf-html) Create PDF files from HTML, using OpenPDF-html which is a fork of Flying Saucer.
* [Openpdf-renderer](openpdf-renderer) Render PDF files as images using openpdf-render.
* [Openpdf-kotlin](openpdf-kotlin) Kotlin module for easy creation of PDF files using Kotlin.
* Text and Font Support: You can add text to PDF documents using various fonts and styles, and extract text from PDF
  files.
* Graphics and Images: OpenPDF supports the addition of images and graphics to PDF files.
* Table Support: The library facilitates the creation of tables in PDF documents.
* Encryption: You can encrypt PDF documents for security purposes.
* Page Layout: OpenPDF allows you to set the page size, orientation, and other layout properties.
* PDF 2.0 support (ISO 32000-2).
* Brotli stream compression (`/BrotliDecode`) for creating and reading PDF streams compressed with
  [Brotli](https://github.com/google/brotli) – see [Brotli compression](#brotli-compression).

[![Maven Central](https://img.shields.io/maven-central/v/com.github.librepdf/openpdf.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/com.github.librepdf/openpdf)
![CI](https://github.com/LibrePDF/OpenPDF/actions/workflows/maven.yml/badge.svg)
[![License (LGPL version 2.1)](https://img.shields.io/badge/license-GNU%20LGPL%20version%202.1-blue.svg?style=flat-square)](http://opensource.org/licenses/LGPL-2.1)
[![License (MPL)](https://img.shields.io/badge/license-Mozilla%20Public%20License-yellow.svg?style=flat-square)](http://opensource.org/licenses/MPL-2.0)
[![Codacy Badge](https://app.codacy.com/project/badge/Grade/791d40a437f64c77a0a802ae597a960c)](https://app.codacy.com/gh/LibrePDF/OpenPDF/dashboard?utm_source=gh&utm_medium=referral&utm_content=&utm_campaign=Badge_grade)
[![CodeQL](https://github.com/LibrePDF/OpenPDF/actions/workflows/codeql.yml/badge.svg)](https://github.com/LibrePDF/OpenPDF/actions/workflows/codeql.yml)
[![CodeFactor](https://www.codefactor.io/repository/github/librepdf/openpdf/badge)](https://www.codefactor.io/repository/github/librepdf/openpdf)
[![Join the chat at https://gitter.im/LibrePDF/OpenPDF](https://badges.gitter.im/LibrePDF/OpenPDF.svg)](https://gitter.im/LibrePDF/OpenPDF)
![Java 25](https://img.shields.io/badge/Java-25-blue?logo=java&logoColor=blue)
[![Kotlin](https://img.shields.io/badge/Kotlin-Supported-ADD8E6?logo=kotlin&logoColor=white)](https://github.com/LibrePDF/OpenPDF/tree/master/openpdf-kotlin)

## Get OpenPDF

Get the [latest version of OpenPDF](https://github.com/LibrePDF/OpenPDF/releases/).

[![Maven Central](https://img.shields.io/maven-central/v/com.github.librepdf/openpdf.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/com.github.librepdf/openpdf)

## Use OpenPDF as Maven dependency

Add this to your pom.xml file to use the latest version of OpenPDF:

```xml

<dependency>
  <groupId>com.github.librepdf</groupId>
  <artifactId>openpdf</artifactId>
  <version>4.0.1</version>
</dependency>
```

## License

OpenPDF uses dual licensing: when using the library, you may choose either Mozilla Public License Version 2.0
or GNU Lesser General Public License 2.1. OpenPDF is the LGPL/MPL open source successor of iText, and is based on some
forks of iText
4 svn tag.

The SPDX license identifier for OpenPDF licensing is `MPL-2.0 OR LGPL-2.1+`

[GNU Lesser General Public License (LGPL), Version 2.1](https://www.gnu.org/licenses/old-licenses/lgpl-2.1)

> For a short explanation see https://en.wikipedia.org/wiki/GNU_Lesser_General_Public_License

[Mozilla Public License Version 2.0](http://www.mozilla.org/MPL/2.0/)

> For a short explanation see https://en.wikipedia.org/wiki/Mozilla_Public_License

You can find also a nice explanation of these licenses under https://itsfoss.com/open-source-licenses-explained/

We want OpenPDF to consist of source code which is consistently licensed with the LGPL and MPL
licences only. This also means that any new contributions to the project must have a dual LGPL and
MPL license only.

[Openpdf-html](openpdf-html) and [Openpdf-renderer](openpdf-renderer) are licensed with GNU Lesser General Public
License 2.1 only.

## Documentation

- [Examples](pdf-toolbox/src/test/java/org/openpdf/examples)
- [JavaDoc](https://javadoc.io/doc/com.github.librepdf/openpdf/latest/index.html)
- [Tutorial](https://github.com/LibrePDF/OpenPDF/wiki/Tutorial) (wiki, work in progress)
- [Migration from iText, TIFF support](https://github.com/LibrePDF/OpenPDF/wiki/Migrating-from-iText-2-and-4)

---

### Openpdf-html – HTML to PDF

[Openpdf-html](openpdf-html): Generates PDFs directly from HTML/CSS content.  
Ideal for creating styled reports, invoices, and documents from web templates.

**Maven artifact:** `com.github.librepdf:openpdf-html`

---

### Openpdf-renderer – PDF Rendering

[Openpdf-renderer](openpdf-renderer): Renders PDF pages to images with Java2D, for display in Swing applications or
for saving as image files.  
Useful for previews, thumbnails, or embedding PDFs in GUIs.

**Maven artifact:** `com.github.librepdf:openpdf-renderer`

---

### Other modules

- [Openpdf-kotlin](openpdf-kotlin): Kotlin builders for creating PDF files. **Maven artifact:**
  `com.github.librepdf:openpdf-kotlin`
- [Openpdf-fonts-extra](openpdf-fonts-extra): The Liberation fonts, see [UTF-8 Fonts](#utf-8-fonts). **Maven artifact:**
  `com.github.librepdf:openpdf-fonts-extra`
- [Pdf-swing](pdf-swing): Swing tools, including the RUPS PDF inspector. **Maven artifact:**
  `com.github.librepdf:pdf-swing`
- [Pdf-toolbox](pdf-toolbox): The toolbox application, command line tools and the examples. **Maven artifact:**
  `com.github.librepdf:pdf-toolbox`
- [Openpdf-arlington-tests](openpdf-arlington-tests): Tests that validate the PDF files of OpenPDF against the
  Arlington PDF Model of the PDF specification, see [Conformance tests](#conformance-tests). New in OpenPDF 4.0.2.
  The module has only tests and is not published as a Maven artifact.

---

## Security Notice

It is the responsibility of the application developer to ensure that all input passed into OpenPDF is trusted,
sanitized, and safe.
OpenPDF does not perform input validation or enforce sandboxing. For important security guidelines and common risks,
please read our [Security Policy](Security.md).

## Background

OpenPDF is open source software with a LGPL and MPL license. It is a fork of iText version 4, more
specifically iText svn tag 4.2.0, which was hosted publicly on sourceforge with LGPL and MPL license
headers in the source code, and LGPL and MPL license documents in the svn repository. Beginning with
version 5.0 of iText, the developers have moved to the AGPL to improve their ability to sell
commercial licenses.

OpenPDF-html is a fork of Flying Saucer, forked in June 2025, project started in 2004.
OpenPDF-renderer is a fork of PDFRenderer, project started by Sun Labs in 2007.
OpenPDF-core is a fork of iText, forked in October 2016, iText started in 2000.

OpenPDF ancestors in GitHub (in fork order):

1. [@rtfarte](https://github.com/rtfarte) / [OpenPDF](https://github.com/rtfarte/OpenPDF) - parent
   of LibrePDF/OpenPDF
2. [@kulatamicuda](https://github.com/kulatamicuda)
   / [iText-4.2.0](https://github.com/kulatamicuda/iText-4.2.0)
3. [@daviddurand](https://github.com/daviddurand)
   / [iText-4.2.0](https://github.com/daviddurand/iText-4.2.0)
4. [@ymasory](https://github.com/ymasory) / [iText-4.2.0](https://github.com/ymasory/iText-4.2.0) -
   original parent on GitHub

## Android

OpenPDF can be used with Android, more info
here: [Android-support](https://github.com/LibrePDF/OpenPDF/wiki/Android-support)

## Contributing

We welcome contributions from other developers. Make sure that your contributions can be released with a dual LGPL and
MPL license. In particular, pull requests to the OpenPDF project must
only contain code that you have written yourself. GPL or AGPL licensed code will not be acceptable.

To contribute code to the OpenPDF project, your GitHub account must contain your real name, so that
we can verify your identity. This is to ensure the trust, security and integrity of the OpenPDF
project, and to prevent security incidents such as the "XZ Utils backdoor". Knowing the real name
of the contributors will also identify and prevent conflict of interests.

More details: [Contributing](CONTRIBUTING.md)

### Coding Style

- Code indentation style is 4 spaces. Maximum line length is 120 characters.
- Generally try to preserve the coding style in the file you are modifying.

## Dependencies

### Supported Java versions

We have different versions of OpenPDF, and they require different versions of Java:

| OpenPDF version | Java version | branch       |
|-----------------|--------------|--------------|
| 4.0 and later   | 25 or later  | `master`     |
| 3.0             | 21 or later  | `3.0-java21` |
| 2.0             | 17 or later  | `2.0-java17` |
| 1.4             | 11 or later  | `1.4-java11` |
| 1.3             | 8 or later   | `1.3-java8`  |

These branches are abandoned, in favor of the latest Java 17 branch: `2.2-java21`, and `2.4`

#### Development and older branches

Development is done basically to the `master` branch (4.0). Older versions are not developed actively anymore. If you
are using older versions, please consider upgrading to the latest one.

If you are locked to older versions, because of your java environment, and you want to contribute, please make sure,
that the contribution goes to the branch you want and all branches above it.

For example: if you have a fix for 1.3, create also PRs for 1.4, 2.0, 3.0 and master, as long as the fix is needed
in the version too.

If you would like to have something backported from master to an older version, please make the fixes also for all
versions between.

Example: You would like to have a fix from `master` in 2.0, so please create also a PR for 3.0.

### Dependencies of the modules

The `openpdf` artifact has no required dependencies. This is what each module of OpenPDF 4.0 needs besides the JDK:

| Module                | Required                                               | Optional                           |
|-----------------------|--------------------------------------------------------|------------------------------------|
| `openpdf`             | None                                                   | BouncyCastle, Brotli4j             |
| `openpdf-html`        | `openpdf`, `org.htmlunit:neko-htmlunit`                |                                    |
| `openpdf-renderer`    | `openpdf`                                              |                                    |
| `openpdf-kotlin`      | `openpdf`, `openpdf-html`, the Kotlin standard library |                                    |
| `openpdf-fonts-extra` | `openpdf`                                              |                                    |
| `pdf-swing`           | `openpdf`                                              |                                    |
| `pdf-toolbox`         | `openpdf`                                              | BouncyCastle                       |

The module `openpdf-arlington-tests` is not in this table: it has only tests and is not published.

An optional dependency is not pulled in transitively. Add it to your project if you use the feature that needs it:

* [BouncyCastle](https://www.bouncycastle.org/) is used to sign PDF files and to encrypt them for certificates,
  so it is a recommended dependency. Encryption with a password works without it.
  * Provider (`org.bouncycastle:bcprov-jdk18on` or `org.bouncycastle:bcprov-ext-jdk18on` depending
    on which algorithm you are using)
  * PKIX/CMS (`org.bouncycastle:bcpkix-jdk18on`)
* Brotli4j (`com.aayushatharva.brotli4j:brotli4j`) for Brotli stream compression (`/BrotliDecode`), see
  [Brotli4j](#brotli4j).
* `openpdf-html` logs with the `System.Logger` of the JDK. To send its log messages to SLF4J, add
  `org.slf4j:slf4j-jdk-platform-logging`.
* Please refer to our [pom.xml](pom.xml) to see what version is needed.

On a JVM in FIPS mode, encrypt with AES-256 (`PdfWriter.ENCRYPTION_AES_256_V3`). OpenPDF takes AES and the
message digests from the security providers of the JVM, and only uses MD5 for RC4 and AES-128 encryption, which
the PDF specification defines with MD5. Signing and encryption for certificates use BouncyCastle: either the
regular BouncyCastle (`bcprov-jdk18on` and `bcpkix-jdk18on`) or BouncyCastle FIPS (`org.bouncycastle:bc-fips`,
`bcpkix-fips` and `bcutil-fips`). Both are optional; add one of them, not both.

OpenPDF 4.0 no longer uses ICU4J, dom4j, JFreeChart, JCommon, Apache FOP and the Jakarta Servlet API. The
[changelog](changelogs/4.0.0.md) has the details.

### Conformance tests

The build validates PDF files that OpenPDF creates with [veraPDF](https://verapdf.org/), the open source validator
of the PDF Association and the Open Preservation Foundation:

* The tests of `openpdf-core` and `openpdf-html` validate against PDF/A-1 to PDF/A-4, PDF/UA-1, PDF/UA-2 and
  Well-Tagged PDF.
* The tests of [openpdf-arlington-tests](openpdf-arlington-tests) validate the objects of a document against the
  [Arlington PDF Model](https://github.com/pdf-association/arlington-pdf-model) of the PDF specification itself, for
  PDF 1.4 to PDF 2.0.

veraPDF is a dependency of the tests only. An application that uses OpenPDF does not get it:

| Test dependency                             | Used by                        | Since         |
|---------------------------------------------|--------------------------------|---------------|
| `org.verapdf:validation-model`              | `openpdf-core`, `openpdf-html` | before 4.0.2  |
| `org.verapdf:validation-model-arlington`    | `openpdf-arlington-tests`      | OpenPDF 4.0.2 |

OpenPDF 4.0.2 adds the module `openpdf-arlington-tests` and the test dependency
`org.verapdf:validation-model-arlington`. It adds no dependency to the published artifacts.

### OpenPDF Java package name change from com.lowagie to org.openpdf

The OpenPDF 3.0 version uses the new org.openpdf package name.

### UTF-8 Fonts

As of 1.3.21 the UTF-8 Liberation fonts moved to its own module, to reduce the size of the OpenPDF
jar. If you want to use the bundled UTF-8 fonts, please add the following dependency to your project
and use the class `org.librepdf.openpdf.fonts.Liberation`.

```xml

<dependency>
  <groupId>com.github.librepdf</groupId>
  <artifactId>openpdf-fonts-extra</artifactId>
  <version>${openpdf.version}</version>
</dependency>
```

### Brotli4j

[Brotli4j](https://github.com/hyperxpro/Brotli4j/) is an optional dependency, only needed for
Brotli stream compression support (`/BrotliDecode`). It is not pulled in transitively, so add it
to your project if you want to read or write Brotli-compressed PDF streams:

```xml

<dependency>
  <groupId>com.aayushatharva.brotli4j</groupId>
  <artifactId>brotli4j</artifactId>
  <version>${brotli4j.version}</version>
</dependency>
```

### Supporting complex glyph substitution/ Ligature substitution

OpenPDF can substitute glyphs with the OpenType `GSUB` table of a TrueType or OpenType font, for example to use
ligatures or the composed forms of characters with marks. It is written in plain Java and needs no extra dependency.
It applies the `ccmp`, `locl`, `rlig`, `liga`, `clig` and `calt` features to text in fonts with `Identity-H`
encoding. Glyph substitution is enabled by default; disable it on the document if you do not want it:

```java
document.setGlyphSubstitutionEnabled(false);
```

For full OpenType layout with glyph positioning, reordering and right-to-left text, use the `GlyphLayoutManager`
described below. See also the [wiki](https://github.com/LibrePDF/OpenPDF/wiki/Multi-byte-character-language-support-with-TTF-fonts).

### Supporting OpenType layout, glyph positioning, reordering and substitution

OpenPDF supports OpenType layout, glyph positioning, reordering and substitution which is e.g. required for correct
positioning of accents, the rendering of non-Latin and right-to-left scripts. OpenPDF supports DIN 91379.
See: [wiki](https://github.com/LibrePDF/OpenPDF/wiki/Accents,-DIN-91379,-non-Latin-scripts)

### Brotli compression

OpenPDF can read and write PDF streams compressed with
[Brotli](https://github.com/google/brotli) — exposed in the PDF as the
`/BrotliDecode` filter, which is being standardised for PDF 2.0 (ISO 32000-2)
through [ISO/TS 32001](https://www.iso.org/standard/45874.html). The codec is
backed by [brotli4j](https://github.com/hyperxpro/Brotli4j) (an optional
dependency, with native binaries shipped for Linux / macOS / Windows on x86_64
and aarch64) — see [Brotli4j](#brotli4j) above for the Maven coordinates.

Enable Brotli for the page content streams produced by a writer:

```java
PdfWriter writer = PdfWriter.getInstance(document, out);
writer.

setUseBrotliCompression(true);    // /BrotliDecode instead of /FlateDecode
```

…or globally for every subsequently-created `PdfWriter`:

```java
Document.useBrotliCompression =true;
```

Reading is fully transparent: `PdfReader.getStreamBytes(...)` and
`PdfReader.getPageContent(...)` decode `/BrotliDecode` automatically, so OpenPDF
opens Brotli-compressed PDFs (e.g. those produced by AutoCAD's
`pdfplot11.hdi`) without any extra configuration. The raw codec is available as
`org.openpdf.text.pdf.codec.BrotliFilter` (`encode` / `decode`).

Default compression remains `/FlateDecode` for compatibility with older
PDF readers that do not yet implement ISO/TS 32001.

## Credits

Please see [Contributors.md](Contributors.md).
