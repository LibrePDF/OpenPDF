package com.github.librepdf.kotlin

import org.openpdf.renderer.core.OpenPdfCoreRenderer
import org.openpdf.text.pdf.PdfReader
import org.openpdf.text.pdf.PdfStamper
import org.openpdf.text.pdf.parser.PdfTextExtractor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream

/**
 * Reads and fills the fields of an AcroForm.
 */
object PdfFormUtil {

  /**
   * Returns the names and values of the form fields of a PDF document.
   */
  fun fields(pdf: ByteArray): Map<String, String> =
    PdfReader(pdf).use { reader ->
      val form = reader.acroFields
      form.allFields.keys.associateWith { form.getField(it).orEmpty() }
    }

  /**
   * Fills the form fields of a PDF document and returns the new document.
   *
   * @param pdf the document with the form
   * @param values the values of the fields, by field name. Names that are not in the form are ignored.
   * @param flatten whether to flatten the form, so that the values become part of the page and can no longer be
   *   changed (default: false)
   */
  fun fill(pdf: ByteArray, values: Map<String, String>, flatten: Boolean = false): ByteArray {
    val output = ByteArrayOutputStream()
    PdfReader(pdf).use { reader ->
      PdfStamper(reader, output).use { stamper ->
        values.forEach { (name, value) -> stamper.acroFields.setField(name, value) }
        stamper.setFormFlattening(flatten)
      }
    }
    return output.toByteArray()
  }
}

/**
 * The document properties of a PDF document.
 */
data class PdfMetadata(
  val title: String?,
  val author: String?,
  val subject: String?,
  val keywords: String?,
  val creator: String?,
  val producer: String?,
  val pageCount: Int,
  val pdfVersion: String,
)

/**
 * Reads the document properties of a PDF document.
 */
object PdfMetadataUtil {

  /**
   * Returns the document properties and the number of pages of a PDF document.
   */
  fun metadata(pdf: ByteArray): PdfMetadata =
    PdfReader(pdf).use { reader ->
      val info = reader.info
      PdfMetadata(
        title = info["Title"],
        author = info["Author"],
        subject = info["Subject"],
        keywords = info["Keywords"],
        creator = info["Creator"],
        producer = info["Producer"],
        pageCount = reader.numberOfPages,
        pdfVersion = reader.pdfVersion,
      )
    }
}

/**
 * Extracts the text of PDF documents.
 */
object PdfTextUtil {

  /**
   * Returns the text of each page of a PDF document, in page order.
   */
  fun pages(pdf: ByteArray): List<String> =
    PdfReader(pdf).use { reader ->
      val extractor = PdfTextExtractor(reader)
      (1..reader.numberOfPages).map { extractor.getTextFromPage(it) }
    }
}

/**
 * Renders the pages of PDF documents as images with openpdf-renderer.
 */
object PdfRenderUtil {

  /**
   * Renders one page of a PDF document.
   *
   * @param pdf the document
   * @param page the page number, starting at 1
   * @param dpi the resolution in dots per inch (default: 150)
   */
  fun renderPage(pdf: ByteArray, page: Int, dpi: Float = 150f): BufferedImage =
    OpenPdfCoreRenderer(pdf).use { it.renderPage(page, dpi) }

  /**
   * Renders all pages of a PDF document, in page order.
   *
   * @param pdf the document
   * @param dpi the resolution in dots per inch (default: 150)
   */
  fun renderPages(pdf: ByteArray, dpi: Float = 150f): List<BufferedImage> =
    OpenPdfCoreRenderer(pdf).use { renderer -> (1..renderer.numPages).map { renderer.renderPage(it, dpi) } }
}
