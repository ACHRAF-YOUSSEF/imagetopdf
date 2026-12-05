package tech.youssefachraf.image_to_pdf.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class PdfEditPage(
    val uri: Uri,
    val name: String,
    val pageIndex: Int? = null,
    val id: String = UUID.randomUUID().toString(),
)

internal object PdfPageEditor {
    suspend fun readPages(context: Context, uri: Uri, name: String): List<PdfEditPage> =
        withContext(Dispatchers.IO) {
            openDocument(context, uri).use { document ->
                require(document.numberOfPages > 0) { "This PDF has no pages." }
                List(document.numberOfPages) { index -> PdfEditPage(uri, name, index) }
            }
        }

    suspend fun saveCopy(
        context: Context,
        sourceName: String,
        pages: List<PdfEditPage>,
    ): PdfFileInfo = withContext(Dispatchers.IO) {
        require(pages.isNotEmpty()) { "Keep at least one page in the PDF." }
        val temporaryPdf = File.createTempFile("edited_pdf_", ".pdf", context.cacheDir)
        try {
            writePages(context, pages, temporaryPdf)
            ensureActive()
            val baseName = PdfConverter.sanitizeBaseName(sourceName, "document")
            val (_, uniqueName) = PdfConverter.resolveFileName(context, "${baseName}_edited")
            val fileName = PdfConverter.ensurePdfExtension(uniqueName)
            val savedUri = temporaryPdf.inputStream().use { input ->
                PdfConverter.writePdfStreamToDownloads(context, input, fileName)
            }
            PdfConverter.querySinglePdfInfo(context, savedUri, fileName, pages.size)
        } finally {
            temporaryPdf.delete()
        }
    }

    internal suspend fun writePages(context: Context, pages: List<PdfEditPage>, output: File) =
        withContext(Dispatchers.IO) {
            val sources = mutableMapOf<Uri, PDDocument>()
            try {
                PDDocument(scratchSpace(context)).use { result ->
                    for (page in pages) {
                        ensureActive()
                        val sourceIndex = page.pageIndex
                        if (sourceIndex == null) {
                            appendImage(context, result, page)
                        } else {
                            val source = sources.getOrPut(page.uri) { openDocument(context, page.uri) }
                            require(sourceIndex in 0 until source.numberOfPages) {
                                "A page is missing from ${page.name}."
                            }
                            result.version = maxOf(result.version, source.version)
                            val original = source.getPage(sourceIndex)
                            val imported = result.importPage(original)
                            imported.resources = original.resources
                            // shortcut: omit form widgets and internal links until page destinations can be remapped.
                            imported.annotations = imported.annotations.filterNot {
                                it is PDAnnotationWidget ||
                                    (it is PDAnnotationLink && (it.destination != null || it.action is PDActionGoTo))
                            }.onEach { it.page = null }
                        }
                    }
                    result.save(output)
                }
            } finally {
                sources.values.forEach { source -> runCatching { source.close() } }
            }
        }

    private fun openDocument(context: Context, uri: Uri): PDDocument {
        PDFBoxResourceLoader.init(context)
        val document = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                PDDocument.load(input, scratchSpace(context))
            } ?: throw IOException("Could not open the PDF.")
        } catch (_: InvalidPasswordException) {
            throw IOException("Password-protected PDFs cannot be edited.")
        }
        if (document.isEncrypted) {
            document.close()
            throw IOException("Password-protected PDFs cannot be edited.")
        }
        return document
    }

    private fun scratchSpace(context: Context): MemoryUsageSetting =
        MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)

    private fun appendImage(context: Context, document: PDDocument, page: PdfEditPage) {
        val bitmap = PdfConverter.decodeSampledBitmap(context, page.uri)
            ?: throw IOException("Could not read ${page.name}.")
        val image = try {
            val oriented = orientImage(context, page.uri, bitmap)
            try {
                LosslessFactory.createFromImage(document, oriented)
            } finally {
                if (oriented !== bitmap) oriented.recycle()
            }
        } finally {
            bitmap.recycle()
        }
        val bounds = PDRectangle.A4
        val scale = minOf(bounds.width / image.width, bounds.height / image.height)
        val width = image.width * scale
        val height = image.height * scale
        val imagePage = PDPage(bounds)
        document.addPage(imagePage)
        PDPageContentStream(document, imagePage).use { stream ->
            stream.drawImage(image, (bounds.width - width) / 2, (bounds.height - height) / 2, width, height)
        }
    }

    private fun orientImage(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val exif = try {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
        } catch (_: IOException) {
            null
        } ?: return bitmap
        val transform = Matrix().apply {
            if (exif.isFlipped) postScale(-1f, 1f)
            postRotate(exif.rotationDegrees.toFloat())
        }
        return if (transform.isIdentity) bitmap
        else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
    }
}
