package tech.youssefachraf.image_to_pdf.ui.tools

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tech.youssefachraf.image_to_pdf.ui.common.ToolTopBar
import tech.youssefachraf.image_to_pdf.ui.theme.DarkBackground
import tech.youssefachraf.image_to_pdf.ui.theme.DarkCard
import tech.youssefachraf.image_to_pdf.ui.theme.PrimaryText
import tech.youssefachraf.image_to_pdf.ui.theme.SecondaryText
import tech.youssefachraf.image_to_pdf.utils.PdfEditPage
import tech.youssefachraf.image_to_pdf.utils.PdfFileInfo
import tech.youssefachraf.image_to_pdf.utils.PdfThumbnailCache
import tech.youssefachraf.image_to_pdf.viewmodel.PdfEditorViewModel

@Composable
internal fun EditPdfScreen(
    uri: Uri,
    name: String,
    onSaved: (PdfFileInfo) -> Unit,
    onBack: () -> Unit,
    editor: PdfEditorViewModel = viewModel(),
) {
    val context = LocalContext.current
    var addMenuOpen by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val pages = editor.pages
    val canEdit = editor.ready && !editor.busy
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        editor.movePage(from.index, to.index)
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        editor.addPages(it, images = true)
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        editor.addPages(it, images = false)
    }

    LaunchedEffect(uri) { editor.load(uri, name) }
    val savedCopy = editor.savedCopy
    LaunchedEffect(savedCopy) {
        if (savedCopy != null) {
            Toast.makeText(context, "Saved ${savedCopy.name}", Toast.LENGTH_SHORT).show()
            onSaved(savedCopy)
        }
    }

    val requestBack = {
        if (!editor.busy) {
            if (editor.hasChanges) confirmDiscard = true else onBack()
        }
    }
    BackHandler(onBack = requestBack)
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard page edits?") },
            confirmButton = { TextButton(onClick = onBack) { Text("Discard") } },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            },
        )
    }

    Scaffold(
        containerColor = DarkBackground,
        topBar = { ToolTopBar(title = "Edit pages", onNavigateBack = requestBack) },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { addMenuOpen = true },
                        enabled = canEdit,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Add pages") }
                    DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                        DropdownMenuItem(text = { Text("From images") }, onClick = {
                            addMenuOpen = false
                            imagePicker.launch(arrayOf("image/*"))
                        })
                        DropdownMenuItem(text = { Text("From PDFs") }, onClick = {
                            addMenuOpen = false
                            pdfPicker.launch(arrayOf("application/pdf"))
                        })
                    }
                }
                Button(
                    onClick = { editor.save(name) },
                    enabled = canEdit && editor.hasChanges && pages.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) { Text("Save a copy") }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Text(name, color = PrimaryText, style = MaterialTheme.typography.titleMedium)
            if (editor.ready) {
                Text(
                    if (pages.isEmpty()) "Add at least one page to save." else "${pages.size} pages · Drag to reorder",
                    color = SecondaryText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (editor.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            editor.error?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                    ReorderableItem(reorderState, key = page.id) {
                        val moveActions = buildList {
                            if (canEdit && index > 0) add(CustomAccessibilityAction("Move up") {
                                editor.movePage(index, index - 1)
                                true
                            })
                            if (canEdit && index < pages.lastIndex) add(CustomAccessibilityAction("Move down") {
                                editor.movePage(index, index + 1)
                                true
                            })
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = DarkCard),
                            modifier = Modifier.fillMaxWidth().semantics { customActions = moveActions },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(48.dp).draggableHandle(enabled = canEdit),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Default.DragHandle, contentDescription = null, tint = SecondaryText)
                                }
                                PageThumbnail(page)
                                Column(Modifier.weight(1f)) {
                                    Text("Page ${index + 1}", color = PrimaryText)
                                    val source = page.pageIndex?.let { "${page.name} · p. ${it + 1}" } ?: page.name
                                    Text(
                                        source,
                                        color = SecondaryText,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { editor.removePage(page.id) }, enabled = canEdit) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove page ${index + 1}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageThumbnail(page: PdfEditPage) {
    val modifier = Modifier.size(width = 44.dp, height = 58.dp)
    val pageIndex = page.pageIndex
    if (pageIndex == null) {
        AsyncImage(model = page.uri, contentDescription = null, modifier = modifier)
    } else {
        val context = LocalContext.current
        val thumbnail by produceState<Bitmap?>(null, page.uri, pageIndex) {
            value = PdfThumbnailCache.loadPageThumbnail(context, page.uri, pageIndex, maxDimensionPx = 240)
        }
        val bitmap = thumbnail
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = null, modifier = modifier)
        } else {
            Box(modifier, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = SecondaryText)
            }
        }
    }
}
