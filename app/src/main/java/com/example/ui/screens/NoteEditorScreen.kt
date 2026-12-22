package com.example.ui.screens

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Html
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ContentPasteGo
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatClear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Toc
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Note
import com.example.model.SyncState
import com.example.ui.components.CreateTableDialog
import com.example.ui.components.HtmlPreviewView
import com.example.ui.components.MarkdownToolbar
import com.example.ui.components.MarkdownVisualTransformation
import com.example.ui.components.PasswordDialog
import com.example.ui.components.TableOfContentsDialog
import com.example.ui.markdown.MarkdownBlock
import com.example.ui.markdown.MarkdownParser
import com.example.ui.viewmodel.NotesViewModel
import com.example.util.HtmlMarkdownConverter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NOTE_COLOR_OPTIONS = listOf(
    null to "Sin color",
    "#f28b82" to "Coral",
    "#fbbc04" to "Ámbar",
    "#fff475" to "Amarillo",
    "#ccff90" to "Lima",
    "#a7ffeb" to "Menta",
    "#cbf0f8" to "Cielo",
    "#aecbfa" to "Cobalto",
    "#d7aefb" to "Lavanda",
    "#fdcfe8" to "Rosa",
    "#e6c9a8" to "Arena",
    "#e8eaed" to "Gris"
)

private fun resolvePersistableContent(
    rawText: String,
    title: String,
    isMarkdownMode: Boolean,
    format: String
): String {
    return if (format.equals("md", ignoreCase = true)) {
        if (HtmlMarkdownConverter.isHtml(rawText)) {
            HtmlMarkdownConverter.htmlToMarkdown(rawText)
        } else {
            rawText
        }
    } else if (isMarkdownMode) {
        HtmlMarkdownConverter.markdownToHtml(rawText, title)
    } else {
        rawText
    }
}

private fun resolveContentForMarkdownEditor(rawText: String): String {
    return if (HtmlMarkdownConverter.isHtml(rawText)) {
        HtmlMarkdownConverter.htmlToMarkdown(rawText)
    } else {
        rawText
    }
}

private fun splitTtsChunks(text: String, maxChunkLength: Int = 3500): List<String> {
    if (text.length <= maxChunkLength) return listOf(text)
    val chunks = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        val endLimit = (start + maxChunkLength).coerceAtMost(text.length)
        if (endLimit == text.length) {
            chunks.add(text.substring(start).trim())
            break
        }
        val slice = text.substring(start, endLimit)
        val breakOffset = maxOf(
            slice.lastIndexOf('\n'),
            slice.lastIndexOf(". "),
            slice.lastIndexOf(' ')
        )
        val splitPoint = if (breakOffset > maxChunkLength / 2) start + breakOffset + 1 else endLimit
        val chunk = text.substring(start, splitPoint).trim()
        if (chunk.isNotEmpty()) chunks.add(chunk)
        start = splitPoint
    }
    return chunks
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteEditorScreen(
    note: Note,
    viewModel: NotesViewModel,
    onBack: () -> Unit,
    onNavigateToNote: (Note) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val syncState by viewModel.syncManager.syncState.collectAsState()
    val editorConfig by viewModel.configFlow.collectAsState()
    val editingNote by viewModel.currentEditingNote.collectAsState()
    val liveNote = editingNote?.takeIf { it.id == note.id } ?: note

    val allTags by viewModel.allTags.collectAsState()
    val notebookNotesForLinks by viewModel.notebookNotesForLinks.collectAsState()
    val uiMessage by viewModel.uiMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val syncIconColor = when {
        syncState is SyncState.Syncing -> Color(0xFFFFB300) // Amarillo
        syncState is SyncState.Success || (syncState is SyncState.Idle && editorConfig.lastSyncTime > 0) -> Color(0xFF10B981) // Verde
        syncState is SyncState.Error -> Color(0xFFEF4444) // Rojo
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    var isMarkdownMode by remember(note.id) { mutableStateOf(false) }
    var titleText by remember(note.id) { mutableStateOf(liveNote.title) }
    var contentValue by remember(note.id) {
        val initialText = if (isMarkdownMode) {
            resolveContentForMarkdownEditor(liveNote.content)
        } else {
            liveNote.content
        }
        mutableStateOf(TextFieldValue(initialText, TextRange(initialText.length)))
    }
    var syncedFormat by remember(note.id) { mutableStateOf(liveNote.format) }
    var previewReloadTrigger by remember(note.id) { mutableStateOf(0) }

    // Synchronize local text state when external ViewModel actions alter format or clean content
    LaunchedEffect(liveNote.format) {
        if (liveNote.format != syncedFormat) {
            syncedFormat = liveNote.format
            val nextText = if (isMarkdownMode) {
                resolveContentForMarkdownEditor(liveNote.content)
            } else {
                liveNote.content
            }
            contentValue = TextFieldValue(nextText, TextRange(nextText.length))
            previewReloadTrigger++
        }
    }

    LaunchedEffect(liveNote.title) {
        // Reflect title sanitization performed by ViewModel (e.g. removing inline #tag)
        if (liveNote.title != titleText && titleText.contains('#') && !liveNote.title.contains('#')) {
            titleText = liveNote.title
        }
    }

    LaunchedEffect(uiMessage) {
        val msg = uiMessage
        if (!msg.isNullOrBlank()) {
            if (msg == "Formato limpiado") {
                val cleanedDisplay = if (isMarkdownMode) {
                    resolveContentForMarkdownEditor(liveNote.content)
                } else {
                    liveNote.content
                }
                contentValue = TextFieldValue(cleanedDisplay, TextRange(cleanedDisplay.length))
                previewReloadTrigger++
            }
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    var showPrevNextArrows by remember { mutableStateOf(false) }
    val allNotes by viewModel.filteredNotes.collectAsState()
    val currentNoteIndex = remember(allNotes, liveNote.id) {
        allNotes.indexOfFirst { it.id == liveNote.id }
    }
    val prevNote = remember(allNotes, currentNoteIndex) {
        if (allNotes.size > 1 && currentNoteIndex != -1) {
            if (currentNoteIndex > 0) allNotes[currentNoteIndex - 1] else allNotes.last()
        } else null
    }
    val nextNote = remember(allNotes, currentNoteIndex) {
        if (allNotes.size > 1 && currentNoteIndex != -1) {
            if (currentNoteIndex < allNotes.size - 1) allNotes[currentNoteIndex + 1] else allNotes.first()
        } else null
    }

    var headersCollapsed by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showTocDialog by remember { mutableStateOf(false) }
    var showCreateTableDialog by remember { mutableStateOf(false) }
    var showInNoteSearch by remember { mutableStateOf(false) }
    var inNoteSearchQuery by remember { mutableStateOf("") }
    var currentMatchIndex by remember { mutableStateOf(0) }

    // New dialogs & inline tag state
    var showTagInput by remember { mutableStateOf(false) }
    var tagInputText by remember { mutableStateOf("") }
    var showNotebookPicker by remember { mutableStateOf(false) }
    var notebookFilterQuery by remember { mutableStateOf("") }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showColorDialog by remember { mutableStateOf(false) }
    var wikiLinksExpanded by remember { mutableStateOf(false) }

    var editorScrollRatio by remember { mutableStateOf(0f) }
    val markdownFocusRequester = remember { FocusRequester() }
    val markdownScrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    var ttsInstance by remember { mutableStateOf<TextToSpeech?>(null) }
    var isTtsReady by remember { mutableStateOf(false) }
    var isSpeakingTts by remember { mutableStateOf(false) }

    DisposableEffect(note.id) {
        onDispose {
            ttsInstance?.stop()
            isSpeakingTts = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            ttsInstance?.stop()
            ttsInstance?.shutdown()
            ttsInstance = null
        }
    }

    val speakChunks: (TextToSpeech, String) -> Unit = { engine, text ->
        val chunks = splitTtsChunks(text)
        val lastUtteranceId = "wdnotes_tts_${chunks.lastIndex}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                coroutineScope.launch { isSpeakingTts = true }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == lastUtteranceId) {
                    coroutineScope.launch { isSpeakingTts = false }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                coroutineScope.launch { isSpeakingTts = false }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                coroutineScope.launch { isSpeakingTts = false }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                coroutineScope.launch { isSpeakingTts = false }
            }
        })
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunk, mode, null, "wdnotes_tts_$idx")
        }
    }

    val toggleTtsReading: () -> Unit = {
        if (isSpeakingTts) {
            ttsInstance?.stop()
            isSpeakingTts = false
        } else {
            val readableText = HtmlMarkdownConverter.toReadablePlainText(contentValue.text, titleText)
            if (readableText.isBlank()) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("No hay texto para leer en esta nota")
                }
            } else if (ttsInstance != null && isTtsReady) {
                speakChunks(ttsInstance!!, readableText)
            } else {
                var createdTts: TextToSpeech? = null
                createdTts = TextToSpeech(context.applicationContext) { status ->
                    coroutineScope.launch {
                        if (status == TextToSpeech.SUCCESS) {
                            val engine = createdTts ?: return@launch
                            val spanish = Locale.forLanguageTag("es-ES")
                            if (engine.isLanguageAvailable(spanish) >= TextToSpeech.LANG_AVAILABLE) {
                                engine.language = spanish
                            } else {
                                val def = Locale.getDefault()
                                if (engine.isLanguageAvailable(def) >= TextToSpeech.LANG_AVAILABLE) {
                                    engine.language = def
                                }
                            }
                            ttsInstance = engine
                            isTtsReady = true
                            speakChunks(engine, readableText)
                        } else {
                            isSpeakingTts = false
                            snackbarHostState.showSnackbar("No se pudo iniciar la lectura TTS en este dispositivo")
                        }
                    }
                }
            }
        }
    }

    val isTemplate = liveNote.notebookPath.endsWith("/.template/")
    val currentNotebookName = remember(editorConfig.allNotebooks, liveNote.notebookPath) {
        editorConfig.allNotebooks.find { it.path == liveNote.notebookPath }?.name
            ?: if (isTemplate) "Plantillas" else "Notas"
    }

    val insertMarkdownTable: (Int, Int) -> Unit = { cols, rows ->
        val numCols = cols.coerceIn(1, 10)
        val numRows = rows.coerceIn(1, 30)
        val sb = StringBuilder("\n")
        sb.append("| ").append((1..numCols).joinToString(" | ") { "Encabezado $it" }).append(" |\n")
        sb.append("| ").append((1..numCols).joinToString(" | ") { "---" }).append(" |\n")
        for (r in 1..numRows) {
            sb.append("| ").append((1..numCols).joinToString(" | ") { "Fila $r Col $it" }).append(" |\n")
        }
        sb.append("\n")
        val tableText = sb.toString()

        val text = contentValue.text
        val selection = contentValue.selection
        val start = selection.start.coerceIn(0, text.length)
        val end = selection.end.coerceIn(0, text.length)
        val newText = text.replaceRange(start, end, tableText)
        val newCursor = start + tableText.length
        contentValue = TextFieldValue(newText, TextRange(newCursor))
        val toSync = resolvePersistableContent(newText, titleText, true, liveNote.format)
        viewModel.onNoteContentChanged(titleText, toSync)
    }

    // Sync scroll position when entering Markdown Mode and safely request focus
    LaunchedEffect(isMarkdownMode) {
        if (isMarkdownMode) {
            if (markdownScrollState.maxValue > 0) {
                markdownScrollState.scrollTo((editorScrollRatio * markdownScrollState.maxValue).toInt())
            }
            delay(120)
            try {
                markdownFocusRequester.requestFocus()
            } catch (_: Throwable) {
                // Focus requester not attached yet
            }
        }
    }

    // Keep scroll ratio updated while scrolling in Markdown Mode
    LaunchedEffect(markdownScrollState.value, markdownScrollState.maxValue) {
        if (isMarkdownMode && markdownScrollState.maxValue > 0) {
            editorScrollRatio = markdownScrollState.value.toFloat() / markdownScrollState.maxValue
        }
    }

    var selectedHeaderForPreview by remember { mutableStateOf<String?>(null) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    val modDateStr = remember(liveNote.localModifiedAt) { dateFormat.format(Date(liveNote.localModifiedAt)) }

    // Debounce background sync of Markdown -> HTML/MD to ViewModel so typing stays fluid
    LaunchedEffect(contentValue.text, titleText, isMarkdownMode, liveNote.format) {
        if (isMarkdownMode) {
            delay(400)
            val toSync = resolvePersistableContent(contentValue.text, titleText, true, liveNote.format)
            viewModel.onNoteContentChanged(titleText, toSync)
        }
    }

    // In-note search matching
    val searchableText = remember(contentValue.text, isMarkdownMode) {
        if (!isMarkdownMode && HtmlMarkdownConverter.isHtml(contentValue.text)) {
            contentValue.text.replace(Regex("<[^>]+>"), " ")
        } else {
            contentValue.text
        }
    }
    val matchOffsets = remember(inNoteSearchQuery, searchableText) {
        if (inNoteSearchQuery.isBlank()) {
            emptyList()
        } else {
            Regex(Regex.escape(inNoteSearchQuery), RegexOption.IGNORE_CASE)
                .findAll(searchableText)
                .map { it.range.first }
                .toList()
        }
    }
    val matchCount = matchOffsets.size

    LaunchedEffect(inNoteSearchQuery, matchCount) {
        currentMatchIndex = if (matchCount == 0) 0 else currentMatchIndex.coerceIn(0, matchCount - 1)
    }

    LaunchedEffect(currentMatchIndex, inNoteSearchQuery, isMarkdownMode) {
        if (isMarkdownMode && matchCount > 0 && markdownScrollState.maxValue > 0) {
            val offset = matchOffsets.getOrNull(currentMatchIndex) ?: return@LaunchedEffect
            val ratio = (offset.toFloat() / searchableText.length.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            markdownScrollState.animateScrollTo((ratio * markdownScrollState.maxValue).toInt())
        }
    }

    // Extract headers for TOC only when table of contents dialog is active
    val headers = remember(showTocDialog, contentValue.text) {
        if (showTocDialog) {
            val md = resolveContentForMarkdownEditor(contentValue.text)
            MarkdownParser.parse(md).filterIsInstance<MarkdownBlock.Header>()
        } else {
            emptyList()
        }
    }

    val (forwardLinks, backlinks) = remember(liveNote.id, liveNote.title, liveNote.content, notebookNotesForLinks) {
        if (isTemplate) emptyList<Note>() to emptyList()
        else viewModel.computeWikiLinks(liveNote, notebookNotesForLinks)
    }

    val closeAndPersistNote: () -> Unit = {
        val persistedContent = resolvePersistableContent(contentValue.text, titleText, isMarkdownMode, liveNote.format)
        if (isMarkdownMode || persistedContent != liveNote.content || titleText != liveNote.title) {
            viewModel.onNoteContentChanged(titleText, persistedContent)
            viewModel.saveNoteImmediately(liveNote.copy(title = titleText, content = persistedContent))
        }
        viewModel.clearEditingNote()
        onBack()
    }

    BackHandler {
        closeAndPersistNote()
    }

    if (showPasswordDialog) {
        PasswordDialog(
            isUnlocking = false,
            onConfirm = { password ->
                val persisted = resolvePersistableContent(contentValue.text, titleText, isMarkdownMode, liveNote.format)
                viewModel.setNoteEncryption(liveNote.copy(content = persisted, title = titleText), password)
                showPasswordDialog = false
            },
            onRemoveEncryption = if (liveNote.isEncrypted) {
                {
                    viewModel.removeNoteEncryption(liveNote)
                    showPasswordDialog = false
                }
            } else null,
            onDismiss = { showPasswordDialog = false }
        )
    }

    if (showTocDialog) {
        TableOfContentsDialog(
            headers = headers,
            onSelectHeader = { header ->
                showTocDialog = false
                if (isMarkdownMode) {
                    val lines = contentValue.text.lines()
                    val lineIndex = lines.indexOfFirst { it.contains(header.text, ignoreCase = true) }
                    if (lineIndex != -1 && markdownScrollState.maxValue > 0) {
                        val totalLines = lines.size.coerceAtLeast(1)
                        val targetRatio = (lineIndex.toFloat() / totalLines.toFloat()).coerceIn(0f, 1f)
                        val targetScroll = (targetRatio * markdownScrollState.maxValue).toInt()
                        coroutineScope.launch {
                            markdownScrollState.animateScrollTo(targetScroll)
                        }
                    }
                } else {
                    selectedHeaderForPreview = header.text
                }
            },
            onDismiss = { showTocDialog = false }
        )
    }

    if (showCreateTableDialog) {
        CreateTableDialog(
            onDismiss = { showCreateTableDialog = false },
            onConfirm = { cols, rows ->
                showCreateTableDialog = false
                insertMarkdownTable(cols, rows)
                coroutineScope.launch {
                    try {
                        markdownFocusRequester.requestFocus()
                    } catch (_: Throwable) {}
                }
            }
        )
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Text(
                    if (liveNote.isTrashed || isTemplate) "Eliminar permanentemente"
                    else "Mover a la papelera"
                )
            },
            text = {
                Text(
                    when {
                        isTemplate -> "¿Eliminar esta plantilla del servidor permanentemente?"
                        liveNote.isTrashed -> "Esta acción eliminará la nota definitivamente y no se podrá deshacer."
                        else -> "¿Mover «${liveNote.title}» a la papelera?"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        viewModel.deleteNoteFromEditor(liveNote)
                        onBack()
                    },
                    modifier = Modifier.testTag("confirm_delete_note_btn")
                ) {
                    Text(
                        if (liveNote.isTrashed || isTemplate) "Eliminar" else "Mover a papelera",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showNotebookPicker) {
        val filteredNotebooks = remember(editorConfig.allNotebooks, notebookFilterQuery) {
            if (notebookFilterQuery.isBlank()) editorConfig.allNotebooks
            else editorConfig.allNotebooks.filter {
                it.name.contains(notebookFilterQuery.trim(), ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showNotebookPicker = false },
            title = { Text("Mover a notebook") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = notebookFilterQuery,
                        onValueChange = { notebookFilterQuery = it },
                        singleLine = true,
                        placeholder = { Text("Filtrar notebooks...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notebook_filter_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(filteredNotebooks, key = { it.path }) { nb ->
                            val isCurrent = nb.path == liveNote.notebookPath
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        showNotebookPicker = false
                                        notebookFilterQuery = ""
                                        if (!isCurrent) {
                                            viewModel.moveCurrentNoteToNotebook(nb.path)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (nb.isLocalFolder) Icons.Default.Folder else Icons.Default.MenuBook,
                                    contentDescription = null,
                                    tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = if (nb.isLocalFolder) "${nb.name} (Local)" else nb.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Actual",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNotebookPicker = false }) {
                    Text("Cerrar")
                }
            }
        )
    }

    if (showColorDialog) {
        AlertDialog(
            onDismissRequest = { showColorDialog = false },
            title = { Text("Color de la nota") },
            text = {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NOTE_COLOR_OPTIONS.forEach { (hex, label) ->
                        val isSelected = (liveNote.colorHex ?: "").equals(hex ?: "", ignoreCase = true)
                        val swatchColor = if (hex != null) {
                            Color(android.graphics.Color.parseColor(hex))
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable {
                                    viewModel.changeNoteColor(liveNote, hex)
                                    showColorDialog = false
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = label,
                                    tint = Color.Black,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else if (hex == null) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = label,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showColorDialog = false }) {
                    Text("Cerrar")
                }
            }
        )
    }

    val selectionStart = contentValue.selection.start
    val textBeforeCursor = if (selectionStart in 1..contentValue.text.length) {
        contentValue.text.substring(0, selectionStart)
    } else ""

    val lastSlashIndex = textBeforeCursor.lastIndexOf('/')
    val isSlashActive = isMarkdownMode && lastSlashIndex != -1 &&
        (lastSlashIndex == 0 || textBeforeCursor[lastSlashIndex - 1].isWhitespace() || textBeforeCursor[lastSlashIndex - 1] == '\n') &&
        !textBeforeCursor.substring(lastSlashIndex + 1).contains(" ") &&
        !textBeforeCursor.substring(lastSlashIndex + 1).contains("\n")

    val slashQuery = if (isSlashActive) textBeforeCursor.substring(lastSlashIndex + 1).lowercase() else ""

    val slashOptions = remember {
        listOf(
            Triple("H1 Encabezado 1", "# ", "h1"),
            Triple("H2 Encabezado 2", "## ", "h2"),
            Triple("H3 Encabezado 3", "### ", "h3"),
            Triple("Lista con viñetas", "- ", "ul"),
            Triple("Lista numerada", "1. ", "ol"),
            Triple("Casilla de verificación", "- [ ] ", "todo"),
            Triple("Cita", "> ", "cita"),
            Triple("Bloque de código", "```\n\n```", "codigo"),
            Triple("Tabla", "| Col 1 | Col 2 |\n| --- | --- |\n| Dato 1 | Dato 2 |\n", "tabla"),
            Triple("Línea divisoria", "---\n", "linea"),
            Triple("Enlace Web", "[Texto](https://)", "enlace"),
            Triple("WikiLink", "[[Nota]]", "wikilink")
        )
    }

    val filteredSlashOptions = remember(slashQuery) {
        slashOptions.filter {
            slashQuery.isEmpty() || it.first.lowercase().contains(slashQuery) || it.third.contains(slashQuery)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = closeAndPersistNote,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("close_editor_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Cerrar editor",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    BasicTextField(
                        value = titleText,
                        onValueChange = { newTitle ->
                            titleText = newTitle
                            val synced = resolvePersistableContent(contentValue.text, newTitle, isMarkdownMode, liveNote.format)
                            viewModel.onNoteContentChanged(newTitle, synced)
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = TextStyle(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        decorationBox = { innerTextField ->
                            if (titleText.isEmpty()) {
                                Text(
                                    text = "Título (#tag)...",
                                    style = TextStyle(
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                            .testTag("modal_note_title_input")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // #editor-format-btn (HTML / MD badge)
                        val isMdFormat = liveNote.format.equals("md", ignoreCase = true)
                        Surface(
                            onClick = {
                                val syncedContent = if (isMarkdownMode) {
                                    contentValue.text
                                } else {
                                    resolvePersistableContent(contentValue.text, titleText, false, liveNote.format)
                                }
                                viewModel.convertCurrentNoteFormat(
                                    targetFormat = if (isMdFormat) "html" else "md",
                                    latestTitle = titleText,
                                    latestContent = syncedContent
                                )
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isMdFormat) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (isMdFormat) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.testTag("editor_format_btn")
                        ) {
                            Text(
                                text = if (isMdFormat) "MD" else "HTML",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isMdFormat) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }

                        // #markdown-toggle-btn
                        IconButton(
                            onClick = {
                                if (!isMarkdownMode) {
                                    val md = resolveContentForMarkdownEditor(contentValue.text)
                                    val mdLines = md.lines()
                                    val totalLines = mdLines.size.coerceAtLeast(1)
                                    val targetLineIndex = (totalLines * editorScrollRatio).toInt().coerceIn(0, totalLines - 1)
                                    val targetCharPos = mdLines.take(targetLineIndex).sumOf { it.length + 1 }.coerceIn(0, md.length)
                                    contentValue = TextFieldValue(md, TextRange(targetCharPos))
                                    isMarkdownMode = true
                                } else {
                                    val currentMd = contentValue.text
                                    val cursorOffset = contentValue.selection.start.coerceIn(0, currentMd.length)
                                    val currentLineIndex = currentMd.substring(0, cursorOffset).lines().size
                                    val totalLines = currentMd.lines().size.coerceAtLeast(1)
                                    editorScrollRatio = (currentLineIndex.toFloat() / totalLines.toFloat()).coerceIn(0f, 1f)

                                    val updatedText = if (liveNote.format.equals("md", ignoreCase = true)) {
                                        currentMd
                                    } else {
                                        HtmlMarkdownConverter.markdownToHtml(currentMd, titleText)
                                    }
                                    contentValue = TextFieldValue(updatedText, TextRange(updatedText.length))
                                    viewModel.onNoteContentChanged(titleText, updatedText)
                                    previewReloadTrigger++
                                    isMarkdownMode = false
                                }
                            },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("markdown_toggle_btn")
                        ) {
                            Icon(
                                imageVector = if (isMarkdownMode) Icons.Default.Visibility else Icons.Default.Code,
                                contentDescription = if (isMarkdownMode) "Vista Normal" else "Modo Markdown",
                                tint = if (isMarkdownMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // #save-editor-btn
                        SaveButton(
                            viewModel = viewModel,
                            note = liveNote,
                            titleText = titleText,
                            contentValue = contentValue,
                            isMarkdownMode = isMarkdownMode
                        )

                        // #delete-note-editor-btn
                        IconButton(
                            onClick = { showDeleteConfirmDialog = true },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("delete_note_editor_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Eliminar nota",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // #toolbar-toggle-headers-btn
                        IconButton(
                            onClick = { headersCollapsed = !headersCollapsed },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (headersCollapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                contentDescription = "Contraer cabeceras",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // #toc-toggle-btn
                        IconButton(
                            onClick = { showTocDialog = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.Toc,
                                contentDescription = "Índice",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // #more-options-modal-btn
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("more_options_modal_btn")
                            ) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = "Más opciones",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
                            ) {
                                // Format toggle row inside overflow menu
                                val isMdMenu = liveNote.format.equals("md", ignoreCase = true)
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = if (isMdMenu) "Cambiar a HTML" else "Cambiar a Markdown",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Surface(
                                                    onClick = {
                                                        val syncedContent = if (isMarkdownMode) {
                                                            contentValue.text
                                                        } else {
                                                            resolvePersistableContent(contentValue.text, titleText, false, liveNote.format)
                                                        }
                                                        viewModel.convertCurrentNoteFormat(
                                                            targetFormat = "html",
                                                            latestTitle = titleText,
                                                            latestContent = syncedContent
                                                        )
                                                        showMenu = false
                                                    },
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (!isMdMenu) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                                    modifier = Modifier.testTag("format_html_chip")
                                                ) {
                                                    Text(
                                                        "HTML",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (!isMdMenu) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                                Surface(
                                                    onClick = {
                                                        val syncedContent = if (isMarkdownMode) {
                                                            contentValue.text
                                                        } else {
                                                            resolvePersistableContent(contentValue.text, titleText, false, liveNote.format)
                                                        }
                                                        viewModel.convertCurrentNoteFormat(
                                                            targetFormat = "md",
                                                            latestTitle = titleText,
                                                            latestContent = syncedContent
                                                        )
                                                        showMenu = false
                                                    },
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (isMdMenu) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                                    modifier = Modifier.testTag("format_md_chip")
                                                ) {
                                                    Text(
                                                        "MD",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (isMdMenu) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        val syncedContent = if (isMarkdownMode) {
                                            contentValue.text
                                        } else {
                                            resolvePersistableContent(contentValue.text, titleText, false, liveNote.format)
                                        }
                                        viewModel.convertCurrentNoteFormat(
                                            targetFormat = if (isMdMenu) "html" else "md",
                                            latestTitle = titleText,
                                            latestContent = syncedContent
                                        )
                                        showMenu = false
                                    },
                                    modifier = Modifier.testTag("menu_format_toggle_item")
                                )

                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                DropdownMenuItem(
                                    text = { Text("Sincronizar Notas") },
                                    leadingIcon = {
                                        if (syncState is SyncState.Syncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = Color(0xFFFFB300)
                                            )
                                        } else {
                                            Icon(Icons.Default.Sync, contentDescription = null, tint = syncIconColor)
                                        }
                                    },
                                    onClick = {
                                        viewModel.triggerSync()
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isSpeakingTts) "Detener lectura TTS" else "Leer TTS") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isSpeakingTts) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = null,
                                            tint = if (isSpeakingTts) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        toggleTtsReading()
                                    },
                                    modifier = Modifier.testTag("menu_tts_read_item")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (headersCollapsed) "Desplegar cabeceras" else "Contraer cabeceras") },
                                    leadingIcon = {
                                        Icon(
                                            if (headersCollapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        headersCollapsed = !headersCollapsed
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Estado: $modDateStr") },
                                    leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                                    onClick = { showMenu = false }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Nota Siguiente-Anterior")
                                            if (showPrevNextArrows) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Activo",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null) },
                                    onClick = {
                                        showPrevNextArrows = !showPrevNextArrows
                                        showMenu = false
                                    }
                                )

                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                DropdownMenuItem(
                                    text = { Text(if (liveNote.isEncrypted) "Cambiar/Quitar contraseña" else "Cifrar con contraseña") },
                                    leadingIcon = {
                                        Icon(
                                            if (liveNote.isEncrypted) Icons.Default.LockOpen else Icons.Default.Lock,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showPasswordDialog = true
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Color de la nota") },
                                    leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                    onClick = {
                                        showColorDialog = true
                                        showMenu = false
                                    }
                                )
                                if (!isTemplate) {
                                    DropdownMenuItem(
                                        text = { Text("Mover a notebook") },
                                        leadingIcon = { Icon(Icons.Default.MenuBook, contentDescription = null) },
                                        onClick = {
                                            showNotebookPicker = true
                                            showMenu = false
                                        }
                                    )
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                DropdownMenuItem(
                                    text = { Text("Buscar en nota") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    onClick = {
                                        showInNoteSearch = true
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (liveNote.isPinned) "Quitar fijación" else "Fijar") },
                                    leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                                    onClick = {
                                        viewModel.togglePin(liveNote)
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (liveNote.isArchived) "Desarchivar" else "Archivar") },
                                    leadingIcon = { Icon(Icons.Default.Archive, contentDescription = null) },
                                    onClick = {
                                        viewModel.toggleArchive(liveNote)
                                        showMenu = false
                                        onBack()
                                    }
                                )
                                if (liveNote.isTrashed) {
                                    DropdownMenuItem(
                                        text = { Text("Restaurar Nota") },
                                        leadingIcon = { Icon(Icons.Default.RestoreFromTrash, contentDescription = null) },
                                        onClick = {
                                            viewModel.restoreFromTrash(liveNote)
                                            showMenu = false
                                            onBack()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (liveNote.isTrashed || isTemplate) "Eliminar permanentemente" else "Mover a papelera",
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        showDeleteConfirmDialog = true
                                    }
                                )

                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                DropdownMenuItem(
                                    text = { Text("Limpiar formato") },
                                    leadingIcon = { Icon(Icons.Default.FormatClear, contentDescription = null) },
                                    onClick = {
                                        val synced = resolvePersistableContent(contentValue.text, titleText, isMarkdownMode, liveNote.format)
                                        viewModel.cleanFormat(liveNote.copy(title = titleText, content = synced))
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copiar como texto") },
                                    leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                                    onClick = {
                                        val html = if (HtmlMarkdownConverter.isHtml(contentValue.text)) {
                                            HtmlMarkdownConverter.extractBodyHtml(contentValue.text)
                                        } else {
                                            HtmlMarkdownConverter.markdownToHtml(contentValue.text, titleText)
                                        }
                                        val plain = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim()
                                        clipboardManager.setText(AnnotatedString(plain))
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copiar como Markdown") },
                                    leadingIcon = { Icon(Icons.Default.ContentPasteGo, contentDescription = null) },
                                    onClick = {
                                        val md = resolveContentForMarkdownEditor(contentValue.text)
                                        clipboardManager.setText(AnnotatedString(md))
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Crear una copia") },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        viewModel.duplicateNote(liveNote)
                                        showMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // #note-tags-bar & notebook selector (collapsible with headersCollapsed)
                AnimatedVisibility(visible = !headersCollapsed) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!isTemplate) {
                                Surface(
                                    onClick = { showNotebookPicker = true },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.testTag("note_notebook_selector")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MenuBook,
                                            contentDescription = "Notebook",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = currentNotebookName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 110.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            LazyRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (liveNote.tags.isEmpty()) {
                                    item {
                                        Text(
                                            text = "Sin etiquetas",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                        )
                                    }
                                } else {
                                    items(liveNote.tags, key = { it }) { tag ->
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "#$tag",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Quitar etiqueta $tag",
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .clip(CircleShape)
                                                        .clickable { viewModel.removeTagFromNote(tag) }
                                                        .testTag("remove_tag_$tag")
                                                )
                                            }
                                        }
                                    }
                                }

                                item {
                                    Surface(
                                        onClick = { showTagInput = !showTagInput },
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (showTagInput) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.testTag("add_tag_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (showTagInput) Icons.Default.Close else Icons.Default.Add,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                text = if (showTagInput) "Cerrar" else "Crear etiqueta",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = showTagInput) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = tagInputText,
                                        onValueChange = { tagInputText = it },
                                        singleLine = true,
                                        placeholder = { Text("Nueva etiqueta...", fontSize = 13.sp) },
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                if (tagInputText.isNotBlank()) {
                                                    viewModel.addTagToNote(tagInputText)
                                                    tagInputText = ""
                                                }
                                            }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("tag_input_field")
                                    )
                                    IconButton(
                                        onClick = {
                                            if (tagInputText.isNotBlank()) {
                                                viewModel.addTagToNote(tagInputText)
                                                tagInputText = ""
                                            }
                                        },
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("confirm_tag_btn")
                                    ) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = "Añadir etiqueta",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                val cleanedInput = tagInputText.trim().removePrefix("#")
                                val suggestions = remember(allTags, liveNote.tags, cleanedInput) {
                                    allTags.filter { candidate ->
                                        liveNote.tags.none { it.equals(candidate, ignoreCase = true) } &&
                                            (cleanedInput.isEmpty() || candidate.contains(cleanedInput, ignoreCase = true))
                                    }
                                }
                                val exactMatchExists = liveNote.tags.any { it.equals(cleanedInput, true) } ||
                                    suggestions.any { it.equals(cleanedInput, true) }

                                if (suggestions.isNotEmpty() || (cleanedInput.isNotEmpty() && !exactMatchExists)) {
                                    LazyRow(
                                        modifier = Modifier.padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (cleanedInput.isNotEmpty() && !exactMatchExists) {
                                            item {
                                                Surface(
                                                    onClick = {
                                                        viewModel.addTagToNote(cleanedInput)
                                                        tagInputText = ""
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer
                                                ) {
                                                    Text(
                                                        text = "+ Crear «$cleanedInput»",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                        items(suggestions, key = { it }) { sug ->
                                            Surface(
                                                onClick = {
                                                    viewModel.addTagToNote(sug)
                                                    tagInputText = ""
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Text(
                                                    text = "#$sug",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // In-note search bar #search-in-note-container with prev/next controls
                AnimatedVisibility(visible = showInNoteSearch) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = inNoteSearchQuery,
                            onValueChange = {
                                inNoteSearchQuery = it
                                currentMatchIndex = 0
                            },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
                            decorationBox = { inner ->
                                if (inNoteSearchQuery.isEmpty()) {
                                    Text(
                                        "Buscar en nota...",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        )
                        Text(
                            text = if (matchCount > 0) "${currentMatchIndex + 1}/$matchCount" else "0/0",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = {
                                if (matchCount > 0) {
                                    currentMatchIndex = if (currentMatchIndex > 0) currentMatchIndex - 1 else matchCount - 1
                                }
                            },
                            enabled = matchCount > 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Coincidencia anterior", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                if (matchCount > 0) {
                                    currentMatchIndex = (currentMatchIndex + 1) % matchCount
                                }
                            },
                            enabled = matchCount > 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Siguiente coincidencia", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                showInNoteSearch = false
                                inNoteSearchQuery = ""
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar búsqueda", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (isMarkdownMode) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MarkdownToolbar(
                        onInsertText = { prefix, suffix ->
                            val text = contentValue.text
                            val selection = contentValue.selection
                            val selectedText = text.substring(selection.start, selection.end)
                            val newText = text.replaceRange(selection.start, selection.end, "$prefix$selectedText$suffix")
                            val newCursorPos = selection.start + prefix.length + selectedText.length
                            contentValue = TextFieldValue(newText, TextRange(newCursorPos))
                            val synced = resolvePersistableContent(newText, titleText, true, liveNote.format)
                            viewModel.onNoteContentChanged(titleText, synced)
                        },
                        onInsertTable = {
                            showCreateTableDialog = true
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            AnimatedVisibility(visible = isSpeakingTts) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Leyendo vista previa (TTS)...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        TextButton(
                            onClick = {
                                ttsInstance?.stop()
                                isSpeakingTts = false
                            },
                            modifier = Modifier.testTag("tts_stop_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Detener lectura",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Detener")
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (!isMarkdownMode) {
                    HtmlPreviewView(
                        noteId = liveNote.id,
                        htmlContent = contentValue.text,
                        title = titleText,
                        initialScrollRatio = editorScrollRatio,
                        targetHeaderToScroll = selectedHeaderForPreview,
                        searchQuery = inNoteSearchQuery,
                        searchMatchIndex = currentMatchIndex,
                        forceReloadKey = previewReloadTrigger,
                        onCodeCopied = {
                            coroutineScope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar("Código copiado al portapapeles")
                            }
                        },
                        onScrollRatioChanged = { ratio ->
                            if (!isMarkdownMode) {
                                editorScrollRatio = ratio
                            }
                        },
                        onContentChanged = { updatedHtml ->
                            val nextStored = if (liveNote.format.equals("md", ignoreCase = true)) {
                                HtmlMarkdownConverter.htmlToMarkdown(updatedHtml)
                            } else {
                                updatedHtml
                            }
                            contentValue = TextFieldValue(nextStored, TextRange(nextStored.length))
                            viewModel.onNoteContentChanged(titleText, nextStored)
                        },
                        onWikiLinkClicked = { linkedTitle ->
                            val target = notebookNotesForLinks.find { it.title.equals(linkedTitle, ignoreCase = true) }
                                ?: notebookNotesForLinks.find { it.title.contains(linkedTitle, ignoreCase = true) }
                            if (target != null) {
                                onNavigateToNote(target)
                            } else {
                                val created = viewModel.createNewNote(linkedTitle)
                                onNavigateToNote(created)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val primaryColor = MaterialTheme.colorScheme.primary
                    val secondaryColor = MaterialTheme.colorScheme.secondary
                    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
                    val surfaceVarColor = MaterialTheme.colorScheme.surfaceVariant

                    val markdownTransformation = remember(primaryColor, secondaryColor, mutedColor, surfaceVarColor) {
                        MarkdownVisualTransformation(
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                            mutedColor = mutedColor,
                            codeBgColor = surfaceVarColor,
                            codeTextColor = primaryColor
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(markdownScrollState)
                            .padding(16.dp)
                    ) {
                        BasicTextField(
                            value = contentValue,
                            onValueChange = { newValue ->
                                contentValue = newValue
                            },
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Default,
                                fontSize = 16.sp,
                                lineHeight = 25.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = markdownTransformation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(markdownFocusRequester)
                                .testTag("note_editor_contenteditable")
                        )

                        if (contentValue.text.isEmpty()) {
                            Text(
                                text = "Escribe aquí en formato Markdown...\nUsa la barra inferior para insertar encabezados, listas, casillas y código.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }

                // Slash command popup overlay in Markdown mode
                if (isMarkdownMode && isSlashActive && filteredSlashOptions.isNotEmpty()) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        shadowElevation = 8.dp
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "Insertar sintaxis (/)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp)
                            ) {
                                items(filteredSlashOptions.size) { index ->
                                    val option = filteredSlashOptions[index]
                                    Surface(
                                        onClick = {
                                            if (option.third == "tabla") {
                                                val newText = contentValue.text.replaceRange(lastSlashIndex, selectionStart, "")
                                                contentValue = TextFieldValue(newText, TextRange(lastSlashIndex))
                                                showCreateTableDialog = true
                                            } else {
                                                val newText = contentValue.text.replaceRange(lastSlashIndex, selectionStart, option.second)
                                                val newCursorPos = lastSlashIndex + option.second.length
                                                contentValue = TextFieldValue(newText, TextRange(newCursorPos))
                                                val synced = resolvePersistableContent(newText, titleText, true, liveNote.format)
                                                viewModel.onNoteContentChanged(titleText, synced)
                                                coroutineScope.launch {
                                                    try {
                                                        markdownFocusRequester.requestFocus()
                                                    } catch (_: Throwable) {}
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = option.first,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Overlaid Previous (<) and Next (>) Note navigation buttons
                if (showPrevNextArrows) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                        shadowElevation = 8.dp,
                        tonalElevation = 6.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 12.dp)
                            .size(50.dp)
                            .clip(CircleShape)
                            .clickable(enabled = prevNote != null) {
                                if (prevNote != null) {
                                    val contentToSave = resolvePersistableContent(
                                        contentValue.text,
                                        titleText,
                                        isMarkdownMode,
                                        liveNote.format
                                    )
                                    viewModel.onNoteContentChanged(titleText, contentToSave)
                                    viewModel.saveNoteImmediately(liveNote.copy(title = titleText, content = contentToSave))
                                    onNavigateToNote(prevNote)
                                }
                            }
                            .testTag("nav_prev_note_arrow")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBackIos,
                                contentDescription = "Nota anterior",
                                tint = if (prevNote != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .size(22.dp)
                                    .padding(start = 4.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                        shadowElevation = 8.dp,
                        tonalElevation = 6.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp)
                            .size(50.dp)
                            .clip(CircleShape)
                            .clickable(enabled = nextNote != null) {
                                if (nextNote != null) {
                                    val contentToSave = resolvePersistableContent(
                                        contentValue.text,
                                        titleText,
                                        isMarkdownMode,
                                        liveNote.format
                                    )
                                    viewModel.onNoteContentChanged(titleText, contentToSave)
                                    viewModel.saveNoteImmediately(liveNote.copy(title = titleText, content = contentToSave))
                                    onNavigateToNote(nextNote)
                                }
                            }
                            .testTag("nav_next_note_arrow")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                contentDescription = "Nota siguiente",
                                tint = if (nextNote != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // WikiLinks panel (Vinculado a / Vinculado desde)
            if (forwardLinks.isNotEmpty() || backlinks.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { wikiLinksExpanded = !wikiLinksExpanded }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Enlaces (${forwardLinks.size + backlinks.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (wikiLinksExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                contentDescription = if (wikiLinksExpanded) "Ocultar enlaces" else "Mostrar enlaces",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        AnimatedVisibility(visible = wikiLinksExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (forwardLinks.isNotEmpty()) {
                                    Text(
                                        text = "Vinculado a:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(forwardLinks, key = { "fwd_${it.id}" }) { linked ->
                                            Surface(
                                                onClick = { onNavigateToNote(linked) },
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = "→ ${linked.title}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (backlinks.isNotEmpty()) {
                                    Text(
                                        text = "Vinculado desde:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(backlinks, key = { "back_${it.id}" }) { linked ->
                                            Surface(
                                                onClick = { onNavigateToNote(linked) },
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer
                                            ) {
                                                Text(
                                                    text = "← ${linked.title}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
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
private fun SaveButton(
    viewModel: NotesViewModel,
    note: Note,
    titleText: String,
    contentValue: TextFieldValue,
    isMarkdownMode: Boolean
) {
    val isSaving by viewModel.isSaving.collectAsState()
    val isDirty by viewModel.isEditorDirty.collectAsState()

    IconButton(
        onClick = {
            val contentToSave = resolvePersistableContent(contentValue.text, titleText, isMarkdownMode, note.format)
            viewModel.onNoteContentChanged(titleText, contentToSave)
            viewModel.saveAndSyncCurrentNote(note.copy(title = titleText, content = contentToSave))
        },
        modifier = Modifier
            .size(34.dp)
            .testTag("save_editor_btn")
    ) {
        if (isSaving) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                Icons.Default.Save,
                contentDescription = "Guardar",
                tint = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}



