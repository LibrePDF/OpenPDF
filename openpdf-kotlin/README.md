# OpenPDF-Kotlin

**OpenPDF Kotlin** is a Kotlin extension module for [OpenPDF](https://github.com/LibrePDF/OpenPDF).
It provides Kotlin APIs, utilities, and builder-style functionality for working with PDF documents.

This submodule makes OpenPDF more convenient and expressive for Kotlin developers by offering:

- A Kotlin DSL, `pdf { }` and `pdfBytes { }`, with `PdfBuilder` for text, titles, images, lists, tables, links,
  page breaks, page size, margins and document properties.
- `HtmlPdfBuilder` and `htmlToPdf()` for creating PDF files from HTML with openpdf-html.
- `PdfFormUtil` for reading and filling form fields, and flattening forms.
- `PdfMetadataUtil` for reading the document properties, the number of pages and the PDF version.
- `PdfTextUtil` for extracting the text of each page.
- `PdfRenderUtil` for rendering pages as images with openpdf-renderer.

Kotlin pull requests are welcome!

### Kotlin based OpenPDF projects

* [openpdf-markdown](https://github.com/ralfstuckert/openpdf-markdown): renders Markdown to PDF with OpenPDF.
* [kotlin-pdfx](https://github.com/useswype/kotlin-pdfx): builds and renders PDF documents with a JVM DSL on top
  of OpenPDF.
* [k-open-pdf](https://github.com/akolomiets/k-open-pdf): a Kotlin DSL over OpenPDF to create PDF documents.

---

### Example Usage

### Make a PDF file using Kotlin code

```kotlin
import com.github.librepdf.kotlin.pdf
import java.io.FileOutputStream

fun main() {
    FileOutputStream("example.pdf").use { output ->
        pdf(output) {
            title("Hello from Kotlin")
            subtitle("Using OpenPDF Kotlin")
            paragraph("This is a paragraph in a PDF file.")
            list(listOf("Fast", "Free", "Open source"))
            table(columns = 2) {
                header("Item", "Price")
                row("Apples", "3.00")
                row("Pears", "4.50")
            }
            link("OpenPDF on GitHub", "https://github.com/LibrePDF/OpenPDF")
            newPage()
            image("logo.png", scalePercent = 50f)
        }
    }
}
```

`pdfBytes { }` returns the document as a `ByteArray` instead. To set the document properties, use `PdfBuilder`:

```kotlin
PdfBuilder(output, pageSize = PageSize.A5, margin = 48f)
    .metadata(title = "Report", author = "Ada")
    .build { paragraph("Text") }
```

### Make a PDF file from HTML

```kotlin
import com.github.librepdf.kotlin.htmlToPdf
import java.io.File

val pdf: ByteArray = htmlToPdf(
    """
    <html>
      <body>
        <h1>Hello from HTML</h1>
        <p>This PDF was generated using openpdf-html and Kotlin.</p>
      </body>
    </html>
    """.trimIndent()
)
File("output.pdf").writeBytes(pdf)
```

`HtmlPdfBuilder` gives more control:

```kotlin
import com.github.librepdf.kotlin.HtmlPdfBuilder
import org.openpdf.text.pdf.PdfWriter
import java.io.FileOutputStream

FileOutputStream("output.pdf").use { output ->
    HtmlPdfBuilder(output).apply {
        html("<html><body><h1>Hello</h1></body></html>", baseUrl = "file:///path/to/resources/")
        scaleToFit(true)
        pdfVersion(PdfWriter.VERSION_1_7)
        build()
    }
}
```

### Fill a form

```kotlin
val form = File("form.pdf").readBytes()
println(PdfFormUtil.fields(form))
val filled = PdfFormUtil.fill(form, mapOf("name" to "Ada Lovelace"), flatten = true)
File("filled.pdf").writeBytes(filled)
```

### Read a PDF file

```kotlin
val pdf = File("example.pdf").readBytes()
val metadata = PdfMetadataUtil.metadata(pdf)
println("${metadata.title}, ${metadata.pageCount} pages")
PdfTextUtil.pages(pdf).forEachIndexed { index, text -> println("Page ${index + 1}: $text") }
PdfRenderUtil.renderPages(pdf, dpi = 150f).forEachIndexed { index, image ->
    ImageIO.write(image, "png", File("page-${index + 1}.png"))
}
```

## TODO

- [x] Allow using Openpdf-html and Openpdf-renderer in Kotlin, create Kotlin utility classes and Kotlin examples of using OpenPDF to create PDF files from HTML (Openpdf-html), and to render PDF files as images (Openpdf-renderer).
- [x] Add unit tests for all Kotlin utilities
- [x] Add `PdfFormUtil` for working with AcroForms (fill/read fields)
- [x] Create `PdfMetadataUtil` for reading document properties
- [ ] Write more Kotlin usage examples and tutorials
- [ ] Explore multiplatform or Android compatibility
- [ ] Set up `markdownlint` and Kotlin style linter
