package tech.youssefachraf.image_to_pdf.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.youssefachraf.image_to_pdf.utils.PdfEditPage
import tech.youssefachraf.image_to_pdf.utils.PdfFileInfo
import tech.youssefachraf.image_to_pdf.utils.PdfPageEditor
import tech.youssefachraf.image_to_pdf.utils.PdfToolkit

internal class PdfEditorViewModel(application: Application) : AndroidViewModel(application) {
    private var originalPages: List<PdfEditPage>? = null

    var pages by mutableStateOf(emptyList<PdfEditPage>())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var savedCopy by mutableStateOf<PdfFileInfo?>(null)
        private set

    val ready: Boolean get() = originalPages != null
    val hasChanges: Boolean get() = ready && originalPages != pages

    fun load(uri: Uri, name: String) {
        if (ready) return
        runOperation("Could not open this PDF.") {
            pages = PdfPageEditor.readPages(getApplication(), uri, name)
            originalPages = pages
        }
    }

    fun addPages(uris: List<Uri>, images: Boolean) {
        if (uris.isEmpty() || !ready) return
        runOperation("Could not add the selected pages.") {
            val context = getApplication<Application>()
            val addedPages = withContext(Dispatchers.IO) {
                uris.flatMap { uri ->
                    val name = PdfToolkit.resolveDisplayName(context, uri, if (images) "Image" else "PDF")
                    if (images) listOf(PdfEditPage(uri, name)) else PdfPageEditor.readPages(context, uri, name)
                }
            }
            pages += addedPages
        }
    }

    fun movePage(from: Int, to: Int) {
        if (busy || from !in pages.indices || to !in pages.indices) return
        pages = pages.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun removePage(id: String) {
        if (!busy) pages = pages.filterNot { it.id == id }
    }

    fun save(name: String) {
        if (!hasChanges || pages.isEmpty() || savedCopy != null) return
        runOperation("Could not save the edited PDF.") {
            savedCopy = PdfPageEditor.saveCopy(getApplication(), name, pages)
        }
    }

    private fun runOperation(fallbackMessage: String, operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                operation()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                error = exception.message ?: fallbackMessage
            } finally {
                busy = false
            }
        }
    }
}
