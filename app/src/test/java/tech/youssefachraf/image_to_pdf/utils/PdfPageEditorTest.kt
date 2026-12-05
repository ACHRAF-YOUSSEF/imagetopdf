package tech.youssefachraf.image_to_pdf.utils

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfPageEditorTest {
    @get:Rule
    val files = TemporaryFolder()

    @Test
    fun writePages_reordersAndRemovesOriginalPagesAndAddsPdfAndImagePages() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)
        val original = createPdf("original.pdf", "First", "Remove me", "Third")
        val originalBytes = original.readBytes()
        val extra = createPdf("extra.pdf", "Added from PDF")
        val image = files.newFile("image.png")
        val bitmap = Bitmap.createBitmap(4, 6, Bitmap.Config.ARGB_8888)
        try {
            image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        val originalPages = PdfPageEditor.readPages(context, Uri.fromFile(original), original.name)
        val extraPages = PdfPageEditor.readPages(context, Uri.fromFile(extra), extra.name)
        val output = files.newFile("edited.pdf")

        PdfPageEditor.writePages(
            context,
            listOf(originalPages[2], extraPages.single(), PdfEditPage(Uri.fromFile(image), image.name), originalPages[0]),
            output,
        )

        PDDocument.load(output).use { document ->
            assertEquals(4, document.numberOfPages)
            assertEquals(listOf("Third", "Added from PDF", "First"), PDFTextStripper().getText(document).lines().filter(String::isNotBlank))
            assertTrue(document.getPage(2).resources.xObjectNames.iterator().hasNext())
        }
        assertTrue(originalBytes.contentEquals(original.readBytes()))
    }

    private fun createPdf(name: String, vararg labels: String): File =
        files.newFile(name).also { file ->
            PDDocument().use { document ->
                for (label in labels) {
                    val page = PDPage()
                    document.addPage(page)
                    PDPageContentStream(document, page).use { content ->
                        content.beginText()
                        content.setFont(PDType1Font.HELVETICA, 12f)
                        content.newLineAtOffset(40f, 700f)
                        content.showText(label)
                        content.endText()
                    }
                }
                document.save(file)
            }
        }
}
