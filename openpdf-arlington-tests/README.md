# OpenPDF Arlington PDF Model tests

This module validates PDF files created by [OpenPDF](https://github.com/LibrePDF/OpenPDF) against the
[Arlington PDF Model](https://github.com/pdf-association/arlington-pdf-model) with
[veraPDF](https://verapdf.org/). It has only tests and is not published to Maven Central.

## What the tests check

The Arlington PDF Model of the PDF Association is a machine-readable description of the objects of the PDF
specification, ISO 32000: every dictionary, array and stream, the keys they can have, the types and the values of the
keys, and the PDF version that introduced or deprecated them.

The other veraPDF tests of OpenPDF, in `openpdf-core` and `openpdf-html`, validate against PDF/A, PDF/UA and
Well-Tagged PDF, which are standards on top of the PDF specification. The tests of this module validate the objects
of a document against the PDF specification itself, for the PDF version the document is written with, from PDF 1.4
to PDF 2.0.

`ArlingtonModelConformanceTest` creates documents with fonts, tables, images, barcodes, links, bookmarks, colours,
patterns, shadings, transparency, metadata, tagged content, layers, object streams, page boxes, embedded files and
encryption, documents that are changed with `PdfStamper` or merged with `PdfCopy`, and PDF/A and PDF/UA documents.

## What the tests do not check

The model describes the structure of the objects of a PDF file. It does not tell if a content stream draws what was
intended, if a page is rendered correctly, if a signature is valid, or if OpenPDF reads the PDF files of other
software correctly.

## Why this is a module of its own

The Arlington build of veraPDF, `org.verapdf:validation-model-arlington`, has the classes of the PDF/A build,
`org.verapdf:validation-model`, in the same packages. The two cannot be on one class path, so these tests cannot be
in `openpdf-core`, which tests with the PDF/A build. Both builds have the version of the property
`validation-model.version` in the parent `pom.xml`.

The fonts and images of the tests are the test resources of `openpdf-core`.

## Running the tests

The module tests the `openpdf` artifact of this build, so build `openpdf-core` with it:

```shell
./mvnw -pl openpdf-core,openpdf-arlington-tests install
```

To run only these tests when `openpdf-core` is installed in the local repository:

```shell
./mvnw -pl openpdf-arlington-tests test
```

## Writing a test

Create the document with the PDF version to validate against, and use a feature only with a PDF version that has
it. The model reports a key that a later version introduced, such as layers in a PDF 1.4 document.

| PDF version | `PdfWriter` version | veraPDF flavour            |
|-------------|---------------------|----------------------------|
| 1.4         | `VERSION_1_4`       | `PDFAFlavour.ARLINGTON1_4` |
| 1.5         | `VERSION_1_5`       | `PDFAFlavour.ARLINGTON1_5` |
| 1.6         | `VERSION_1_6`       | `PDFAFlavour.ARLINGTON1_6` |
| 1.7         | `VERSION_1_7`       | `PDFAFlavour.ARLINGTON1_7` |
| 2.0         | `VERSION_2_0`       | `PDFAFlavour.ARLINGTON2_0` |

`assertConforms` fails with the rules that veraPDF reports. A rule has the name of the object and of the key in the
model, for example `FontType1-Widths-11`: the `Widths` entry of a Type 1 font. A key that PDF 2.0 deprecates is
still allowed, so the tests do not count these rules as failures.

## Known findings

The model reports the following for documents of OpenPDF. The tests assert these rules, so that a change of them
does not go unnoticed. When one is fixed, change its test to `assertConforms`.

- A form field has a `DR` entry, which only the interactive form can have: `AnnotWidgetFieldTx-1` and the rules of
  the other widgets.
- A radio button group has no default appearance, `DA`: `FieldBtnRadio-DA-7`.
- An annotation has no appearance stream, which PDF 2.0 requires: `AnnotText-AP-11` and the rules of the other
  subtypes.
- The key length 256 of AES-256 encryption is more than the model allows: `EncryptionStandard-Length-Integer-14`
  and `CryptFilter-Length-Integer-14`.
