package com.github.librepdf.kotlin

import org.openpdf.text.Anchor
import org.openpdf.text.Document
import org.openpdf.text.Element
import org.openpdf.text.Font
import org.openpdf.text.Image
import org.openpdf.text.PageSize
import org.openpdf.text.Paragraph
import org.openpdf.text.Phrase
import org.openpdf.text.Rectangle
import org.openpdf.text.pdf.PdfPCell
import org.openpdf.text.pdf.PdfPTable
import org.openpdf.text.pdf.PdfWriter
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import org.openpdf.text.List as PdfList

/**
 * A simple Kotlin-style builder to create a PDF document.
 * This class wraps OpenPDF functionality in a more idiomatic and readable way for Kotlin users.
 *
 * @param outputStream where the PDF is written
 * @param pageSize the size of the pages (default: A4)
 * @param margin the margin on all four sides of a page, in points (default: 36, half an inch)
 */
class PdfBuilder @JvmOverloads constructor(
  private val outputStream: OutputStream,
  pageSize: Rectangle = PageSize.A4,
  margin: Float = 36f,
) {
  private val document = Document(pageSize, margin, margin, margin, margin)
  private var writer: PdfWriter? = null

  init {
    writer = PdfWriter.getInstance(document, outputStream)
  }

  /**
   * Sets the document properties. Call it before [build], because the properties are written when the
   * document is opened.
   *
   * @throws IllegalStateException if the document is already open
   */
  fun metadata(
    title: String? = null,
    author: String? = null,
    subject: String? = null,
    keywords: String? = null,
    creator: String? = null,
  ): PdfBuilder {
    check(!document.isOpen) { "Set the metadata before calling build()" }
    title?.let { document.addTitle(it) }
    author?.let { document.addAuthor(it) }
    subject?.let { document.addSubject(it) }
    keywords?.let { document.addKeywords(it) }
    creator?.let { document.addCreator(it) }
    return this
  }

  /**
   * Starts building the PDF document by applying the specified content block.
   *
   * @param content A lambda that defines the contents of the PDF using PdfBuilder methods.
   */
  fun build(content: PdfBuilder.() -> Unit) {
    document.open()
    this.content()
    document.close()
  }

  /**
   * Adds a paragraph of text to the document.
   *
   * @param text The text content of the paragraph.
   * @param alignment The alignment of the paragraph (default: ALIGN_LEFT).
   * @param font The font to use for the text.
   */
  fun paragraph(text: String, alignment: Int = Element.ALIGN_LEFT, font: Font = Font(Font.HELVETICA, 12f)) {
    val para = Paragraph(text, font)
    para.alignment = alignment
    document.add(para)
  }

  /**
   * Adds an image to the document.
   *
   * @param path The file path to the image.
   * @param scalePercent Optional scale percentage to resize the image.
   * @param alignment The alignment of the image (default: ALIGN_CENTER).
   */
  fun image(path: String, scalePercent: Float? = null, alignment: Int = Element.ALIGN_CENTER) {
    val img = Image.getInstance(path)
    scalePercent?.let { img.scalePercent(it) }
    img.alignment = alignment
    document.add(img)
  }

  /**
   * Adds one or more blank lines (line breaks) to the document.
   *
   * @param lines The number of blank lines to insert.
   */
  fun lineBreak(lines: Int = 1) {
    repeat(lines) {
      document.add(Paragraph(" "))
    }
  }

  /**
   * Adds a centered title using a bold font style.
   *
   * @param text The title text.
   */
  fun title(text: String) {
    paragraph(text, alignment = Element.ALIGN_CENTER, font = Font(Font.HELVETICA, 16f, Font.BOLD))
  }

  /**
   * Adds a centered subtitle using an italic font style.
   *
   * @param text The subtitle text.
   */
  fun subtitle(text: String) {
    paragraph(text, alignment = Element.ALIGN_CENTER, font = Font(Font.HELVETICA, 13f, Font.ITALIC))
  }

  /**
   * Adds a link to a web address.
   *
   * @param text The text that is shown.
   * @param url The address the link opens.
   * @param font The font of the text (default: blue and underlined).
   */
  fun link(text: String, url: String, font: Font = Font(Font.HELVETICA, 12f, Font.UNDERLINE, java.awt.Color.BLUE)) {
    val anchor = Anchor(text, font)
    anchor.reference = url
    document.add(Paragraph(anchor))
  }

  /**
   * Adds a bulleted or numbered list.
   *
   * @param items The text of the list items.
   * @param numbered Whether the items are numbered instead of bulleted (default: false).
   */
  fun list(items: Iterable<String>, numbered: Boolean = false) {
    val list = PdfList(numbered)
    items.forEach { list.add(it) }
    document.add(list)
  }

  /**
   * Adds a table.
   *
   * @param columns The number of columns.
   * @param widths The relative widths of the columns, or null for equal widths.
   * @param widthPercentage The width of the table in percent of the space between the margins (default: 100).
   * @param content A lambda that adds the header and the rows with [TableBuilder] methods.
   */
  fun table(
    columns: Int,
    widths: FloatArray? = null,
    widthPercentage: Float = 100f,
    content: TableBuilder.() -> Unit,
  ) {
    val table = PdfPTable(columns)
    widths?.let { table.setWidths(it) }
    table.widthPercentage = widthPercentage
    TableBuilder(table).content()
    document.add(table)
  }

  /**
   * Starts a new page.
   */
  fun newPage() {
    document.newPage()
  }

  /**
   * Adds any OpenPDF element, for content that this builder has no function for.
   */
  fun add(element: Element) {
    document.add(element)
  }

  /**
   * Returns the underlying PdfWriter instance, or null if not initialized.
   */
  fun writer(): PdfWriter? = writer
}

/**
 * Adds the header and the rows of a table that [PdfBuilder.table] creates.
 */
class TableBuilder internal constructor(private val table: PdfPTable) {

  /**
   * Adds a header row in a bold font. The header is repeated at the top of each page the table continues on.
   */
  fun header(vararg cells: String) {
    val bold = Font(Font.HELVETICA, 12f, Font.BOLD)
    cells.forEach { table.addCell(PdfPCell(Phrase(it, bold))) }
    table.headerRows = table.headerRows + 1
  }

  /**
   * Adds a row of cells.
   */
  fun row(vararg cells: String) {
    cells.forEach { table.addCell(Phrase(it, Font(Font.HELVETICA, 12f))) }
  }

  /**
   * Adds one cell, which can span several columns.
   */
  fun cell(text: String, colspan: Int = 1, font: Font = Font(Font.HELVETICA, 12f)) {
    val cell = PdfPCell(Phrase(text, font))
    cell.colspan = colspan
    table.addCell(cell)
  }
}

/**
 * Creates a PDF document with a [PdfBuilder] and writes it to [outputStream].
 *
 * ```kotlin
 * pdf(FileOutputStream("hello.pdf")) {
 *   title("Hello")
 *   paragraph("Hello from Kotlin")
 * }
 * ```
 */
fun pdf(
  outputStream: OutputStream,
  pageSize: Rectangle = PageSize.A4,
  margin: Float = 36f,
  content: PdfBuilder.() -> Unit,
) {
  PdfBuilder(outputStream, pageSize, margin).build(content)
}

/**
 * Creates a PDF document with a [PdfBuilder] and returns its bytes.
 */
fun pdfBytes(pageSize: Rectangle = PageSize.A4, margin: Float = 36f, content: PdfBuilder.() -> Unit): ByteArray {
  val output = ByteArrayOutputStream()
  pdf(output, pageSize, margin, content)
  return output.toByteArray()
}
