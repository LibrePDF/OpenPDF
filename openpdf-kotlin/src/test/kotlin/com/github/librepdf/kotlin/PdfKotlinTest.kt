package com.github.librepdf.kotlin

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.openpdf.text.Document
import org.openpdf.text.PageSize
import org.openpdf.text.Rectangle
import org.openpdf.text.pdf.PdfWriter
import org.openpdf.text.pdf.TextField
import java.io.ByteArrayOutputStream

internal class PdfKotlinTest {

  @Test
  fun `builds a document with text, a list, a table and a link`() {
    val pdf = pdfBytes {
      title("Report")
      paragraph("Hello from Kotlin")
      list(listOf("First", "Second"), numbered = true)
      table(columns = 2) {
        header("Name", "Amount")
        row("Apples", "3")
        cell("Total: 3", colspan = 2)
      }
      link("OpenPDF", "https://github.com/LibrePDF/OpenPDF")
    }

    val text = PdfTextUtil.pages(pdf).single()
    assertThat(text).contains("Report", "Hello from Kotlin", "First", "Second", "Name", "Apples", "Total: 3", "OpenPDF")
  }

  @Test
  fun `newPage starts a new page and the page size is used`() {
    val pdf = pdfBytes(pageSize = PageSize.A5) {
      paragraph("One")
      newPage()
      paragraph("Two")
    }

    assertThat(PdfTextUtil.pages(pdf)).hasSize(2)
    val page = PdfRenderUtil.renderPage(pdf, 1, dpi = 72f)
    assertThat(page.width).isEqualTo(PageSize.A5.width.toInt())
    assertThat(page.height).isEqualTo(PageSize.A5.height.toInt())
  }

  @Test
  fun `metadata is written and read back`() {
    val output = ByteArrayOutputStream()
    PdfBuilder(output)
      .metadata(title = "Title", author = "Author", subject = "Subject", keywords = "a, b", creator = "Test")
      .build { paragraph("Text") }

    val metadata = PdfMetadataUtil.metadata(output.toByteArray())
    assertThat(metadata.title).isEqualTo("Title")
    assertThat(metadata.author).isEqualTo("Author")
    assertThat(metadata.subject).isEqualTo("Subject")
    assertThat(metadata.keywords).isEqualTo("a, b")
    assertThat(metadata.creator).isEqualTo("Test")
    assertThat(metadata.producer).isNotBlank()
    assertThat(metadata.pageCount).isEqualTo(1)
    assertThat(metadata.pdfVersion).isNotBlank()
  }

  @Test
  fun `metadata cannot be set after the document is open`() {
    val builder = PdfBuilder(ByteArrayOutputStream())
    assertThatThrownBy { builder.build { builder.metadata(title = "Too late") } }
      .isInstanceOf(IllegalStateException::class.java)
  }

  @Test
  fun `form fields are read, filled and flattened`() {
    val form = pdfWithTextField("name")
    assertThat(PdfFormUtil.fields(form)).containsEntry("name", "")

    val filled = PdfFormUtil.fill(form, mapOf("name" to "Ada", "unknown" to "ignored"))
    assertThat(PdfFormUtil.fields(filled)).containsEntry("name", "Ada")

    val flattened = PdfFormUtil.fill(form, mapOf("name" to "Ada"), flatten = true)
    assertThat(PdfFormUtil.fields(flattened)).isEmpty()
    assertThat(PdfTextUtil.pages(flattened).single()).contains("Ada")
  }

  @Test
  fun `html is converted to pdf`() {
    val pdf = htmlToPdf("<html><body><h1>Hello from HTML</h1><p>Kotlin</p></body></html>")

    assertThat(PdfTextUtil.pages(pdf).single()).contains("Hello from HTML", "Kotlin")
  }

  @Test
  fun `all pages are rendered`() {
    val pdf = pdfBytes {
      paragraph("One")
      newPage()
      paragraph("Two")
    }

    assertThat(PdfRenderUtil.renderPages(pdf, dpi = 36f)).hasSize(2)
  }

  private fun pdfWithTextField(name: String): ByteArray {
    val output = ByteArrayOutputStream()
    Document(PageSize.A6).use { document ->
      val writer = PdfWriter.getInstance(document, output)
      document.open()
      val field = TextField(writer, Rectangle(36f, 300f, 200f, 320f), name)
      writer.addAnnotation(field.textField)
    }
    return output.toByteArray()
  }
}
