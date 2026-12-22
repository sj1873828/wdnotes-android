package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.NoteCrypto
import com.example.data.AppDatabase
import com.example.data.LocalFolderStorage
import com.example.data.NoteEntity
import com.example.data.PreferencesManager
import com.example.model.ConflictResolutionData
import com.example.model.Note
import com.example.model.NoteFilterView
import com.example.model.Notebook
import com.example.model.RecursiveSearchHistoryEntry
import com.example.model.RecursiveSearchResult
import com.example.model.SyncState
import com.example.model.WebDavConfig
import com.example.sync.ConflictChoice
import com.example.sync.SyncManager
import com.example.ui.markdown.MarkdownParser
import com.example.util.HtmlMarkdownConverter
import com.example.util.NoteFileCodec
import com.example.webdav.WebDavClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class NotesViewModel(application: Application) : AndroidViewModel(application) {

    private val appContainer = (application as? com.example.WdNotesApplication)?.container
        ?: com.example.DefaultAppContainer(application)

    private val noteDao = appContainer.noteDao
    val preferencesManager = appContainer.preferencesManager
    val localFolderStorage = appContainer.localFolderStorage
    private val webDavClient = appContainer.webDavClient
    val syncManager = appContainer.syncManager
    val notesRepository = appContainer.notesRepository

    // Current navigation / filter states
    private val _currentView = MutableStateFlow(NoteFilterView.ALL)
    val currentView: StateFlow<NoteFilterView> = _currentView.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedTag = MutableStateFlow<String?>(null)
    val selectedTag: StateFlow<String?> = _selectedTag.asStateFlow()

    // Multi-selection state
    private val _selectedNoteIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedNoteIds: StateFlow<Set<String>> = _selectedNoteIds.asStateFlow()

    val isSelectionMode: StateFlow<Boolean> = _selectedNoteIds.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Active editing note draft
    private val _currentEditingNote = MutableStateFlow<Note?>(null)
    val currentEditingNote: StateFlow<Note?> = _currentEditingNote.asStateFlow()

    private val _isEditorDirty = MutableStateFlow(false)
    val isEditorDirty: StateFlow<Boolean> = _isEditorDirty.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _activeConflict = MutableStateFlow<ConflictResolutionData?>(null)
    val activeConflict: StateFlow<ConflictResolutionData?> = _activeConflict.asStateFlow()

    // Recursive search modal state
    private val _recursiveSearchResults = MutableStateFlow<List<RecursiveSearchResult>>(emptyList())
    val recursiveSearchResults: StateFlow<List<RecursiveSearchResult>> = _recursiveSearchResults.asStateFlow()

    private val _isRecursiveSearching = MutableStateFlow(false)
    val isRecursiveSearching: StateFlow<Boolean> = _isRecursiveSearching.asStateFlow()

    // Test connection state in settings
    private val _testConnectionResult = MutableStateFlow<Result<String>?>(null)
    val testConnectionResult: StateFlow<Result<String>?> = _testConnectionResult.asStateFlow()

    private val _isTestingConnection = MutableStateFlow(false)
    val isTestingConnection: StateFlow<Boolean> = _isTestingConnection.asStateFlow()

    // Templates state
    private val _templateNotes = MutableStateFlow<List<Note>>(emptyList())
    val templateNotes: StateFlow<List<Note>> = _templateNotes.asStateFlow()

    private val _isLoadingTemplates = MutableStateFlow(false)
    val isLoadingTemplates: StateFlow<Boolean> = _isLoadingTemplates.asStateFlow()

    private val _templatesError = MutableStateFlow<String?>(null)
    val templatesError: StateFlow<String?> = _templatesError.asStateFlow()

    // Ephemeral UI feedback message (e.g. move/convert/delete confirmation)
    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    // Password unlock cache for session
    private val unlockedNotes = mutableMapOf<String, String>()

    // Auto-save debounce job (2000 ms)
    private var autoSaveJob: Job? = null
    private var autoRefreshJob: Job? = null
    private var wasCurrentNoteModified: Boolean = false

    val configFlow = preferencesManager.configFlow

    val activeNotebook: StateFlow<Notebook> = configFlow.map { cfg ->
        cfg.allNotebooks.find { it.path == cfg.activeNotebookPath }
            ?: cfg.allNotebooks.firstOrNull()
            ?: Notebook("Notas", cfg.activeNotebookPath)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Notebook("Notas", "/dav/Notas/html/notas/"))

    // Active notes flow filtered by active notebook
    val activeNotesFlow = noteDao.getActiveNotesFlow()
    val archivedNotesFlow = noteDao.getArchivedNotesFlow()
    val trashedNotesFlow = noteDao.getTrashedNotesFlow()
    val conflictedNotesFlow = noteDao.getConflictedNotesFlow()

    // Current view notes filtered by active notebook
    private val currentViewNotesFlow: Flow<List<Note>> = combine(
        _currentView,
        configFlow,
        activeNotesFlow,
        archivedNotesFlow,
        trashedNotesFlow
    ) { view, cfg, active, archived, trashed ->
        if (view == NoteFilterView.TEMPLATES) {
            emptyList()
        } else {
            val raw = when (view) {
                NoteFilterView.ALL -> active
                NoteFilterView.ARCHIVED -> archived
                NoteFilterView.TRASH -> trashed
                NoteFilterView.TEMPLATES -> emptyList()
            }
            raw.filter { it.notebookPath == cfg.activeNotebookPath || it.notebookPath.isEmpty() }
                .map { it.toDomain() }
        }
    }.combine(_templateNotes) { regularNotes, templates ->
        if (_currentView.value == NoteFilterView.TEMPLATES) templates else regularNotes
    }

    val matchingNotebooks: StateFlow<List<Notebook>> = combine(
        _searchQuery,
        configFlow
    ) { query, cfg ->
        val clean = query.trim()
        if (clean.isEmpty() || clean.startsWith("#")) {
            emptyList()
        } else {
            val words = normalizeForSearch(clean).split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (words.isEmpty()) emptyList()
            else cfg.allNotebooks.filter { nb ->
                val normName = normalizeForSearch(nb.name)
                words.all { normName.contains(it) }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredNotes: StateFlow<List<Note>> = combine(
        currentViewNotesFlow,
        _searchQuery,
        _selectedTag
    ) { notes, query, tag ->
        val cleanQuery = query.trim()
        val words = if (cleanQuery.isNotEmpty() && !cleanQuery.startsWith("#")) {
            normalizeForSearch(cleanQuery).split(Regex("""\s+""")).filter { it.isNotEmpty() }
        } else emptyList()

        notes.filter { note ->
            val matchesTag = if (tag != null) {
                note.tags.any { it.equals(tag, ignoreCase = true) }
            } else true

            val matchesQuery = when {
                cleanQuery.isEmpty() -> true
                cleanQuery.startsWith("#") -> {
                    val tagSearch = normalizeForSearch(cleanQuery.removePrefix("#"))
                    note.tags.any { normalizeForSearch(it).contains(tagSearch) }
                }
                else -> {
                    val haystack = normalizeForSearch("${note.title} ${note.content} ${note.tags.joinToString(" ")}")
                    words.all { haystack.contains(it) }
                }
            }

            matchesTag && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTags: StateFlow<List<String>> = combine(
        currentViewNotesFlow,
        activeNotesFlow,
        configFlow
    ) { viewNotes, activeEntities, cfg ->
        val set = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
        viewNotes.forEach { note -> set.addAll(note.tags) }
        activeEntities
            .filter { it.notebookPath == cfg.activeNotebookPath || it.notebookPath.isEmpty() }
            .forEach { entity -> set.addAll(entity.tags) }
        set.toList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notebookNotesForLinks: StateFlow<List<Note>> = combine(
        activeNotesFlow,
        configFlow
    ) { activeEntities, cfg ->
        activeEntities
            .filter { it.notebookPath == cfg.activeNotebookPath || it.notebookPath.isEmpty() }
            .map { it.toDomain() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            val existing = noteDao.getAllNotes()
            val currentCfg = preferencesManager.loadConfig()
            if (existing.isEmpty()) {
                val welcomeNote = Note(
                    id = UUID.randomUUID().toString(),
                    title = "Bienvenido a wdnotes #tutorial",
                    content = """
                        # 📝 Bienvenido a wdnotes
                        
                        **wdnotes** es tu libreta de notas con soporte para **Markdown**, Vista previa interactiva y sincronización bidireccional mediante **WebDAV**.
                        
                        ---
                        
                        ### 🚀 Características
                        - [x] Edición en modo Markdown y Vista previa interactiva
                        - [x] Casillas de tareas interactivas (¡tócalas para marcar!)
                        - [ ] Sincronización WebDAV con servidor propio o Nextcloud
                        - [ ] Detección y resolución de conflictos (Diff Viewer)
                        - [ ] Cifrado seguro AES-GCM con contraseña
                        - [ ] Múltiples directorios y cuadernos configurables
                        
                        ### 🏷️ Etiquetas y WikiLinks
                        Organiza tus notas con etiquetas como `#ideas` o `#trabajo`.
                        Enlaza notas usando WikiLinks: [[Bienvenido a wdnotes]].
                    """.trimIndent(),
                    tags = listOf("tutorial", "bienvenida"),
                    colorHex = "#2F88FF",
                    isPinned = true,
                    notebookPath = currentCfg.activeNotebookPath,
                    format = "md",
                    updatedAt = System.currentTimeMillis()
                )
                noteDao.insertOrUpdate(NoteEntity.fromDomain(welcomeNote))
            }

            if (currentCfg.autoSyncOnOpen && (currentCfg.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(currentCfg.activeNotebookPath))) {
                syncManager.performSync(currentCfg.activeNotebookPath)
            }
            removeWelcomeNoteIfNeeded()
        }

        // Auto-refresh timer every 10 seconds if enabled in preferences
        viewModelScope.launch {
            configFlow.collect { cfg ->
                autoRefreshJob?.cancel()
                if (cfg.autoRefresh10s && cfg.serverUrl.isNotBlank()) {
                    autoRefreshJob = launch {
                        while (true) {
                            delay(10000)
                            if (_currentEditingNote.value == null && _selectedNoteIds.value.isEmpty()) {
                                syncManager.performSync(cfg.activeNotebookPath)
                            }
                        }
                    }
                }
            }
        }

        setupNetworkConnectivityListener()
    }

    fun switchNotebook(notebook: Notebook) {
        preferencesManager.setActiveNotebook(notebook.path)
        _selectedNoteIds.value = emptySet()
        _selectedTag.value = null
        if (_currentView.value == NoteFilterView.TEMPLATES) {
            loadTemplates()
        } else {
            viewModelScope.launch {
                syncManager.performSync(notebook.path)
            }
        }
    }

    fun addLocalFolder(treeUri: Uri, switchImmediately: Boolean = false) {
        viewModelScope.launch {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                getApplication<Application>().contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (e: SecurityException) {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}
            } catch (_: Exception) {}

            val folderName = localFolderStorage.resolveFolderDisplayName(treeUri)
            val folder = Notebook(
                name = folderName,
                path = treeUri.toString(),
                isLocal = true
            )
            preferencesManager.addLocalFolder(folder)
            if (switchImmediately) {
                preferencesManager.setActiveNotebook(folder.path)
            }
            syncManager.performSync(folder.path)
            _uiMessage.value = "Carpeta local añadida: $folderName"
        }
    }

    fun removeLocalFolder(folder: Notebook) {
        viewModelScope.launch {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    Uri.parse(folder.path),
                    flags
                )
            } catch (_: Exception) {}

            preferencesManager.removeLocalFolder(folder.path)
            noteDao.deleteNotesByNotebook(folder.path)
            _uiMessage.value = "Carpeta local eliminada: ${folder.name}"
        }
    }

    fun toggleAutoRefresh10s() {
        val current = configFlow.value.autoRefresh10s
        preferencesManager.setAutoRefresh10s(!current)
    }

    fun setDefaultNoteFormat(format: String) {
        preferencesManager.setDefaultNoteFormat(format)
        val label = if (format.equals("md", ignoreCase = true)) "Markdown (.md)" else "HTML (.html)"
        _uiMessage.value = "Nuevas notas en formato: $label"
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun setFilterView(view: NoteFilterView) {
        _currentView.value = view
        _selectedNoteIds.value = emptySet()
        if (view == NoteFilterView.TEMPLATES) {
            loadTemplates()
        }
    }

    fun loadTemplates() {
        viewModelScope.launch {
            _isLoadingTemplates.value = true
            _templatesError.value = null
            val res = syncManager.fetchTemplateNotes(configFlow.value.activeNotebookPath)
            res.onSuccess { list ->
                _templateNotes.value = list
            }.onFailure { err ->
                _templateNotes.value = emptyList()
                _templatesError.value = err.message ?: "No se pudieron cargar las plantillas."
            }
            _isLoadingTemplates.value = false
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedTag(tag: String?) {
        _selectedTag.value = tag
    }

    // Selection Mode
    fun toggleNoteSelection(noteId: String) {
        val current = _selectedNoteIds.value.toMutableSet()
        if (current.contains(noteId)) current.remove(noteId) else current.add(noteId)
        _selectedNoteIds.value = current
    }

    fun selectAll() {
        val visibleIds = filteredNotes.value.map { it.id }.toSet()
        if (visibleIds.isEmpty()) {
            _selectedNoteIds.value = emptySet()
            return
        }
        if (_selectedNoteIds.value.containsAll(visibleIds)) {
            _selectedNoteIds.value = emptySet()
        } else {
            _selectedNoteIds.value = visibleIds
        }
    }

    fun clearSelection() {
        _selectedNoteIds.value = emptySet()
    }

    fun batchDeleteSelected() {
        val ids = _selectedNoteIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val isTrashView = _currentView.value == NoteFilterView.TRASH
            val editingId = _currentEditingNote.value?.id
            val config = preferencesManager.loadConfig()

            ids.forEach { id ->
                val note = noteDao.getNoteById(id)
                if (note != null) {
                    if (isTrashView) {
                        noteDao.deleteById(id)
                        syncManager.deleteRemoteNote(note)
                    } else {
                        noteDao.insertOrUpdate(
                            note.copy(
                                isTrashed = true,
                                isArchived = false,
                                isPinned = false,
                                isDirty = true,
                                localModifiedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
                unlockedNotes.remove(id)
                if (editingId == id) {
                    _currentEditingNote.value = null
                }
            }
            clearSelection()
            if (config.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(config.activeNotebookPath)) {
                val remainingPinned = noteDao.getNotesByNotebook(config.activeNotebookPath)
                    .filter { it.isPinned && !it.isTrashed }
                    .map { it.serverPath?.replace(Regex("""\.(html|htm|md|markdown)$""", RegexOption.IGNORE_CASE), "") ?: it.title }
                syncManager.updatePinnedNotesOnServer(config.activeNotebookPath, remainingPinned)
                syncManager.performSync(config.activeNotebookPath)
            }
        }
    }

    fun batchApplyTag(tag: String) {
        val cleanTag = tag.trim().replace("#", "")
        if (cleanTag.isEmpty()) return
        val ids = _selectedNoteIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { id ->
                val note = noteDao.getNoteById(id)
                if (note != null) {
                    val currentTags = note.tags.toMutableList()
                    if (!currentTags.contains(cleanTag)) {
                        currentTags.add(cleanTag)
                        noteDao.insertOrUpdate(
                            note.copy(
                                tags = currentTags,
                                isDirty = true,
                                localModifiedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
            clearSelection()
        }
    }

    fun selectNoteForEditing(note: Note) {
        val decryptedContent = if (note.isEncrypted) {
            unlockedNotes[note.id] ?: ""
        } else {
            note.content
        }
        _currentEditingNote.value = note.copy(content = decryptedContent)
        _isEditorDirty.value = false
        wasCurrentNoteModified = false
    }

    fun createNewNote(
        initialTitle: String = "Nueva nota",
        initialTag: String? = null,
        initialContent: String? = null,
        forcedFormat: String? = null
    ): Note {
        val cfg = configFlow.value
        val format = if ((forcedFormat ?: cfg.defaultNoteFormat).equals("md", ignoreCase = true)) "md" else "html"
        val newTags = if (initialTag != null) listOf(initialTag) else emptyList()
        val resolvedContent = initialContent ?: if (format == "md") {
            "# $initialTitle\n\n"
        } else {
            "<h1>$initialTitle</h1><p><br></p>"
        }
        val newNote = Note(
            id = UUID.randomUUID().toString(),
            title = initialTitle,
            content = resolvedContent,
            tags = newTags,
            notebookPath = cfg.activeNotebookPath,
            format = format,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = System.currentTimeMillis(),
            isDirty = true
        )
        wasCurrentNoteModified = true
        _currentEditingNote.value = newNote
        _isEditorDirty.value = true
        viewModelScope.launch {
            noteDao.insertOrUpdate(NoteEntity.fromDomain(newNote))
            removeWelcomeNoteIfNeeded()
        }
        return newNote
    }

    fun createNoteFromTemplate(template: Note, customTitle: String = ""): Note {
        val rawTitle = customTitle.trim().ifEmpty { template.title }
        val (cleanTitle, titleTags) = NoteFileCodec.parseTitleAndTagsInput(rawTitle)
        val combinedTags = (template.tags + titleTags).distinct()
        val sourceContent = if (template.isEncrypted) {
            unlockedNotes[template.id] ?: template.content
        } else {
            template.content
        }
        val targetFormat = if (template.format.equals("md", ignoreCase = true)) "md" else "html"
        val cfg = configFlow.value
        val newNote = Note(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            content = sourceContent,
            tags = combinedTags,
            colorHex = template.colorHex,
            notebookPath = cfg.activeNotebookPath,
            format = targetFormat,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = System.currentTimeMillis(),
            isDirty = true
        )
        wasCurrentNoteModified = true
        _currentView.value = NoteFilterView.ALL
        _currentEditingNote.value = newNote
        _isEditorDirty.value = true
        viewModelScope.launch {
            noteDao.insertOrUpdate(NoteEntity.fromDomain(newNote))
            removeWelcomeNoteIfNeeded()
        }
        return newNote
    }

    private suspend fun removeWelcomeNoteIfNeeded() {
        val allNotes = noteDao.getAllNotes()
        val welcomeNotes = allNotes.filter { it.title.startsWith("Bienvenido a wdnotes") || it.tags.contains("tutorial") }
        val otherNotes = allNotes.filter { !it.title.startsWith("Bienvenido a wdnotes") && !it.tags.contains("tutorial") }
        if (otherNotes.isNotEmpty() && welcomeNotes.isNotEmpty()) {
            welcomeNotes.forEach { wn ->
                noteDao.deleteById(wn.id)
            }
        }
    }

    fun clearEditingNote() {
        val current = _currentEditingNote.value
        val shouldSync = wasCurrentNoteModified || _isEditorDirty.value
        val notebookToSync = current?.notebookPath ?: configFlow.value.activeNotebookPath
        val isTemplate = current?.notebookPath?.endsWith("/.template/") == true

        if (current != null && _isEditorDirty.value) {
            saveNoteImmediately(current)
        }
        _currentEditingNote.value = null
        _isEditorDirty.value = false
        wasCurrentNoteModified = false
        autoSaveJob?.cancel()

        if (shouldSync && !isTemplate) {
            viewModelScope.launch {
                val cfg = configFlow.value
                if (cfg.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(notebookToSync)) {
                    syncManager.performSync(notebookToSync)
                }
            }
        }
    }

    fun onNoteContentChanged(newTitle: String, newContent: String) {
        val current = _currentEditingNote.value ?: return

        wasCurrentNoteModified = true
        val extractedTags = Regex("""#([A-Za-z0-9_áéíóúÁÉÍÓÚñÑ]+)""").findAll(newTitle)
            .map { it.groupValues[1].replace('_', ' ').trim() }
            .filter {
                it.isNotEmpty() && !it.startsWith("c_") &&
                    it != "archivada" && it != "papelera" && it != "cifrada"
            }
            .toList()
        val combinedTags = (current.tags + extractedTags).distinct()

        val updatedDraft = current.copy(
            title = newTitle,
            content = newContent,
            tags = combinedTags,
            isDirty = true,
            localModifiedAt = System.currentTimeMillis()
        )
        _currentEditingNote.value = updatedDraft
        _isEditorDirty.value = true
        scheduleAutoSave(updatedDraft)
    }

    fun addTagToNote(rawTag: String) {
        val current = _currentEditingNote.value ?: return
        val cleanTag = NoteFileCodec.sanitizeFilename(rawTag.trim().removePrefix("#")).replace('_', ' ').trim()
        if (cleanTag.isEmpty() || cleanTag.startsWith("c_") || cleanTag == "archivada" || cleanTag == "papelera" || cleanTag == "cifrada") {
            return
        }
        if (current.tags.any { it.equals(cleanTag, ignoreCase = true) }) return

        wasCurrentNoteModified = true
        val updatedDraft = current.copy(
            tags = current.tags + cleanTag,
            isDirty = true,
            localModifiedAt = System.currentTimeMillis()
        )
        _currentEditingNote.value = updatedDraft
        _isEditorDirty.value = true
        scheduleAutoSave(updatedDraft)
    }

    fun removeTagFromNote(tag: String) {
        val current = _currentEditingNote.value ?: return
        val updatedTags = current.tags.filterNot { it.equals(tag, ignoreCase = true) }
        val tokenWithUnderscore = tag.trim().replace(' ', '_')
        val cleanTitle = current.title
            .replace(Regex("""\s*#${Regex.escape(tokenWithUnderscore)}(?=\s|$|#|$)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*#${Regex.escape(tag.trim())}(?=\s|$|#|$)""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifEmpty { "Nota" }

        wasCurrentNoteModified = true
        val updatedDraft = current.copy(
            title = cleanTitle,
            tags = updatedTags,
            isDirty = true,
            localModifiedAt = System.currentTimeMillis()
        )
        _currentEditingNote.value = updatedDraft
        _isEditorDirty.value = true
        scheduleAutoSave(updatedDraft)
    }

    private fun scheduleAutoSave(draft: Note) {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(2000)
            saveNoteImmediately(draft)
        }
    }

    fun onToggleCheckboxInPreview(lineIndex: Int) {
        val current = _currentEditingNote.value ?: return
        val newContent = MarkdownParser.toggleCheckboxAtLine(current.content, lineIndex)
        onNoteContentChanged(current.title, newContent)
    }

    private fun prepareNoteForPersistence(note: Note): Note {
        val (cleanTitle, titleTags) = if (note.title.contains('#')) {
            NoteFileCodec.parseTitleAndTagsInput(note.title)
        } else {
            note.title.trim().ifEmpty { "Nota" } to emptyList()
        }
        val mergedTags = (note.tags + titleTags).distinct()
        val isMd = note.format.equals("md", ignoreCase = true)
        val contentToPersist = if (isMd) {
            if (HtmlMarkdownConverter.isHtml(note.content)) {
                HtmlMarkdownConverter.htmlToMarkdown(note.content)
            } else {
                note.content
            }
        } else {
            if (HtmlMarkdownConverter.isHtml(note.content)) {
                note.content
            } else {
                HtmlMarkdownConverter.markdownToHtml(note.content, cleanTitle)
            }
        }
        return note.copy(
            title = cleanTitle,
            tags = mergedTags,
            format = if (isMd) "md" else "html",
            content = contentToPersist
        )
    }

    fun saveNoteImmediately(note: Note) {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val preparedNote = prepareNoteForPersistence(note)
                val isTemplate = preparedNote.notebookPath.endsWith("/.template/")

                val entityToSave = if (preparedNote.isEncrypted && unlockedNotes.containsKey(preparedNote.id)) {
                    val pass = unlockedNotes[preparedNote.id] ?: ""
                    val cipher = NoteCrypto.encrypt(preparedNote.content, pass.toCharArray())
                    NoteEntity.fromDomain(preparedNote.copy(content = cipher, encryptedPayload = cipher, isDirty = true))
                } else {
                    NoteEntity.fromDomain(preparedNote.copy(isDirty = true))
                }

                if (!isTemplate) {
                    noteDao.insertOrUpdate(entityToSave)
                }
                _isEditorDirty.value = false

                val uploadRes = syncManager.uploadNote(entityToSave)
                if (uploadRes.isSuccess && !isTemplate) {
                    noteDao.getNoteById(entityToSave.id)?.let { latest ->
                        if (_currentEditingNote.value?.id == latest.id) {
                            _currentEditingNote.value = _currentEditingNote.value?.copy(
                                serverPath = latest.serverPath,
                                etag = latest.etag,
                                isDirty = latest.isDirty
                            )
                        }
                    }
                } else if (isTemplate) {
                    _templateNotes.value = _templateNotes.value.map {
                        if (it.id == preparedNote.id) preparedNote else it
                    }
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun saveAndSyncCurrentNote(note: Note) {
        autoSaveJob?.cancel()
        wasCurrentNoteModified = true
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val preparedNote = prepareNoteForPersistence(note)
                val isTemplate = preparedNote.notebookPath.endsWith("/.template/")

                val entityToSave = if (preparedNote.isEncrypted && unlockedNotes.containsKey(preparedNote.id)) {
                    val pass = unlockedNotes[preparedNote.id] ?: ""
                    val cipher = NoteCrypto.encrypt(preparedNote.content, pass.toCharArray())
                    NoteEntity.fromDomain(preparedNote.copy(content = cipher, encryptedPayload = cipher, isDirty = true))
                } else {
                    NoteEntity.fromDomain(preparedNote.copy(isDirty = true))
                }

                if (!isTemplate) {
                    noteDao.insertOrUpdate(entityToSave)
                }
                _isEditorDirty.value = false

                val config = configFlow.value
                if (config.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(preparedNote.notebookPath)) {
                    syncManager.uploadNote(entityToSave)
                    if (!isTemplate) {
                        syncManager.performSync(preparedNote.notebookPath)
                        noteDao.getNoteById(entityToSave.id)?.let { latest ->
                            if (_currentEditingNote.value?.id == latest.id) {
                                _currentEditingNote.value = _currentEditingNote.value?.copy(
                                    serverPath = latest.serverPath,
                                    etag = latest.etag,
                                    isDirty = latest.isDirty
                                )
                            }
                        }
                    }
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun convertCurrentNoteFormat(
        targetFormat: String,
        latestTitle: String? = null,
        latestContent: String? = null
    ) {
        val current = _currentEditingNote.value ?: return
        val normalized = if (targetFormat.equals("md", ignoreCase = true)) "md" else "html"
        if (current.format.equals(normalized, ignoreCase = true)) return

        if (current.isEncrypted && !unlockedNotes.containsKey(current.id)) {
            _uiMessage.value = "Desbloquea la nota antes de cambiar el formato."
            return
        }

        autoSaveJob?.cancel()
        wasCurrentNoteModified = true

        val sourceTitle = latestTitle ?: current.title
        val sourceContent = latestContent ?: current.content
        val convertedContent = if (normalized == "md") {
            if (HtmlMarkdownConverter.isHtml(sourceContent)) {
                HtmlMarkdownConverter.htmlToMarkdown(sourceContent)
            } else {
                sourceContent
            }
        } else {
            if (HtmlMarkdownConverter.isHtml(sourceContent)) {
                HtmlMarkdownConverter.extractBodyHtml(sourceContent)
            } else {
                HtmlMarkdownConverter.markdownToHtml(sourceContent, sourceTitle)
            }
        }

        val draft = current.copy(
            title = sourceTitle,
            format = normalized,
            content = convertedContent,
            isDirty = true,
            localModifiedAt = System.currentTimeMillis()
        )
        val prepared = prepareNoteForPersistence(draft)
        _currentEditingNote.value = prepared
        _isEditorDirty.value = false

        viewModelScope.launch {
            _isSaving.value = true
            try {
                val isTemplate = prepared.notebookPath.endsWith("/.template/")
                val entityToSave = if (prepared.isEncrypted && unlockedNotes.containsKey(prepared.id)) {
                    val pass = unlockedNotes[prepared.id] ?: ""
                    val cipher = NoteCrypto.encrypt(prepared.content, pass.toCharArray())
                    NoteEntity.fromDomain(prepared.copy(content = cipher, encryptedPayload = cipher, isDirty = true))
                } else {
                    NoteEntity.fromDomain(prepared.copy(isDirty = true))
                }

                if (!isTemplate) noteDao.insertOrUpdate(entityToSave)

                val uploadRes = syncManager.uploadNote(entityToSave)
                if (uploadRes.isSuccess) {
                    if (!isTemplate) {
                        syncManager.uploadSyncJson(prepared.notebookPath)
                        noteDao.getNoteById(entityToSave.id)?.let { latest ->
                            if (_currentEditingNote.value?.id == latest.id) {
                                _currentEditingNote.value = _currentEditingNote.value?.copy(
                                    serverPath = latest.serverPath,
                                    etag = latest.etag,
                                    format = latest.format,
                                    isDirty = latest.isDirty
                                )
                            }
                        }
                    }
                    _uiMessage.value = if (normalized == "md") {
                        "Nota guardada como Markdown (.md)"
                    } else {
                        "Nota guardada como HTML (.html)"
                    }
                } else {
                    _uiMessage.value = "Formato cambiado localmente (${normalized.uppercase()}). Se subirá al sincronizar."
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun moveCurrentNoteToNotebook(targetNotebookPath: String) {
        val current = _currentEditingNote.value ?: return
        val sourcePath = current.notebookPath.ifBlank { configFlow.value.activeNotebookPath }
        if (sourcePath == targetNotebookPath) return

        autoSaveJob?.cancel()
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val prepared = prepareNoteForPersistence(current)
                val entity = if (prepared.isEncrypted && unlockedNotes.containsKey(prepared.id)) {
                    val pass = unlockedNotes[prepared.id] ?: ""
                    val cipher = NoteCrypto.encrypt(prepared.content, pass.toCharArray())
                    NoteEntity.fromDomain(prepared.copy(content = cipher, encryptedPayload = cipher))
                } else {
                    NoteEntity.fromDomain(prepared)
                }

                val res = syncManager.moveNoteOnServer(entity, targetNotebookPath)
                res.onSuccess { movedEntity ->
                    val displayContent = if (movedEntity.isEncrypted && unlockedNotes.containsKey(movedEntity.id)) {
                        unlockedNotes[movedEntity.id] ?: movedEntity.content
                    } else {
                        movedEntity.content
                    }
                    _currentEditingNote.value = movedEntity.toDomain().copy(content = displayContent)
                    _isEditorDirty.value = false
                    wasCurrentNoteModified = true
                    val bookName = configFlow.value.allNotebooks.find { it.path == targetNotebookPath }?.name ?: targetNotebookPath
                    _uiMessage.value = "Nota movida a $bookName"
                }.onFailure { err ->
                    _uiMessage.value = "Error al mover la nota: ${err.message}"
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun togglePin(note: Note) {
        viewModelScope.launch {
            val newPinned = !note.isPinned
            val updated = note.copy(isPinned = newPinned, isDirty = true, localModifiedAt = System.currentTimeMillis())
            noteDao.insertOrUpdate(NoteEntity.fromDomain(updated))
            if (_currentEditingNote.value?.id == note.id) {
                _currentEditingNote.value = updated
            }
            val allNotesInNb = noteDao.getNotesByNotebook(note.notebookPath)
            val pinnedNames = allNotesInNb
                .filter { if (it.id == note.id) newPinned else it.isPinned }
                .map {
                    it.serverPath?.replace(Regex("""\.(html|md)$""", RegexOption.IGNORE_CASE), "") ?: it.title
                }
            syncManager.updatePinnedNotesOnServer(note.notebookPath, pinnedNames)
        }
    }

    fun batchPinSelected(pin: Boolean) {
        val ids = _selectedNoteIds.value.toList()
        viewModelScope.launch {
            val cfg = configFlow.value
            ids.forEach { id ->
                val note = noteDao.getNoteById(id)
                if (note != null) {
                    noteDao.insertOrUpdate(note.copy(isPinned = pin, isDirty = true))
                }
            }
            clearSelection()
            val allNotesInNb = noteDao.getNotesByNotebook(cfg.activeNotebookPath)
            val pinnedNames = allNotesInNb
                .filter { it.isPinned }
                .map {
                    it.serverPath?.replace(Regex("""\.(html|md)$""", RegexOption.IGNORE_CASE), "") ?: it.title
                }
            syncManager.updatePinnedNotesOnServer(cfg.activeNotebookPath, pinnedNames)
        }
    }

    fun toggleArchive(note: Note) {
        viewModelScope.launch {
            val updated = note.copy(
                isArchived = !note.isArchived,
                isTrashed = false,
                isDirty = true,
                localModifiedAt = System.currentTimeMillis()
            )
            noteDao.insertOrUpdate(NoteEntity.fromDomain(updated))
            if (_currentEditingNote.value?.id == note.id) {
                _currentEditingNote.value = updated
            }
            val cfg = configFlow.value
            if (cfg.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(note.notebookPath)) {
                syncManager.performSync(note.notebookPath)
            }
        }
    }

    fun moveToTrash(note: Note) {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            val updated = note.copy(
                isTrashed = true,
                isArchived = false,
                isPinned = false,
                isDirty = true,
                localModifiedAt = System.currentTimeMillis()
            )
            noteDao.insertOrUpdate(NoteEntity.fromDomain(updated))
            if (note.isPinned) {
                val pinnedNames = noteDao.getNotesByNotebook(note.notebookPath)
                    .filter { it.isPinned && it.id != note.id }
                    .map { it.serverPath?.replace(Regex("""\.(html|htm|md|markdown)$""", RegexOption.IGNORE_CASE), "") ?: it.title }
                syncManager.updatePinnedNotesOnServer(note.notebookPath, pinnedNames)
            }
            if (_currentEditingNote.value?.id == note.id) {
                _currentEditingNote.value = null
            }
            _uiMessage.value = "Nota movida a la papelera"
            val cfg = configFlow.value
            if (cfg.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(note.notebookPath)) {
                syncManager.performSync(note.notebookPath)
            }
        }
    }

    fun deleteNoteFromEditor(note: Note) {
        val isTemplate = note.notebookPath.endsWith("/.template/") || _currentView.value == NoteFilterView.TEMPLATES
        if (note.isTrashed || isTemplate) {
            deletePermanently(note)
        } else {
            moveToTrash(note)
        }
    }

    fun restoreFromTrash(note: Note) {
        viewModelScope.launch {
            val updated = note.copy(
                isTrashed = false,
                isDirty = true,
                localModifiedAt = System.currentTimeMillis()
            )
            noteDao.insertOrUpdate(NoteEntity.fromDomain(updated))
            if (_currentEditingNote.value?.id == note.id) {
                _currentEditingNote.value = updated
            }
            _uiMessage.value = "Nota restaurada"
            val cfg = configFlow.value
            if (cfg.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(note.notebookPath)) {
                syncManager.performSync(note.notebookPath)
            }
        }
    }

    fun deletePermanently(note: Note) {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            val isTemplate = note.notebookPath.endsWith("/.template/")
            if (isTemplate) {
                _templateNotes.value = _templateNotes.value.filterNot { it.id == note.id }
            } else {
                noteDao.deleteById(note.id)
            }
            unlockedNotes.remove(note.id)
            if (_currentEditingNote.value?.id == note.id) {
                _currentEditingNote.value = null
            }
            if (note.isPinned && !isTemplate) {
                val pinnedNames = noteDao.getNotesByNotebook(note.notebookPath)
                    .filter { it.isPinned && it.id != note.id }
                    .map { it.serverPath?.replace(Regex("""\.(html|htm|md|markdown)$""", RegexOption.IGNORE_CASE), "") ?: it.title }
                syncManager.updatePinnedNotesOnServer(note.notebookPath, pinnedNames)
            }
            syncManager.deleteRemoteNote(NoteEntity.fromDomain(note))
            _uiMessage.value = if (isTemplate) "Plantilla eliminada" else "Nota eliminada permanentemente"
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val currentDir = configFlow.value.activeNotebookPath
            val trashed = noteDao.getNotesByNotebook(currentDir).filter { it.isTrashed }
            noteDao.emptyTrashByNotebook(currentDir)
            val config = preferencesManager.loadConfig()
            if (config.serverUrl.isNotBlank() || LocalFolderStorage.isLocalPath(currentDir)) {
                trashed.forEach { n -> syncManager.deleteRemoteNote(n) }
                syncManager.performSync(currentDir)
            }
        }
    }

    fun changeNoteColor(note: Note, colorHex: String?) {
        viewModelScope.launch {
            val updated = note.copy(colorHex = colorHex, isDirty = true, localModifiedAt = System.currentTimeMillis())
            noteDao.insertOrUpdate(NoteEntity.fromDomain(updated))
            if (_currentEditingNote.value?.id == note.id) {
                _currentEditingNote.value = updated
            }
        }
    }

    fun cleanFormat(note: Note) {
        val cleaned = if (note.format.equals("md", ignoreCase = true)) {
            val htmlSource = if (HtmlMarkdownConverter.isHtml(note.content)) {
                note.content
            } else {
                HtmlMarkdownConverter.markdownToHtml(note.content, note.title)
            }
            val cleanedHtml = HtmlMarkdownConverter.cleanHtmlFormatting(htmlSource)
            HtmlMarkdownConverter.htmlToMarkdown(cleanedHtml)
        } else {
            HtmlMarkdownConverter.cleanHtmlFormatting(note.content)
        }
        onNoteContentChanged(note.title, cleaned)
        _uiMessage.value = "Formato limpiado"
    }

    fun computeWikiLinks(note: Note, allNotes: List<Note>): Pair<List<Note>, List<Note>> {
        val cleanTitle = NoteFileCodec.parseTitleAndTagsInput(note.title).first
        val linkedNames = HtmlMarkdownConverter.extractWikiLinks(note.content)
            .map { it.lowercase() }
            .toSet()

        val forward = allNotes.filter { candidate ->
            candidate.id != note.id && candidate.title.lowercase() in linkedNames
        }
        val backlinks = allNotes.filter { candidate ->
            if (candidate.id == note.id) return@filter false
            val candidateLinks = HtmlMarkdownConverter.extractWikiLinks(candidate.content)
            candidateLinks.any { it.equals(cleanTitle, ignoreCase = true) }
        }
        return forward to backlinks
    }

    private fun normalizeForSearch(input: String): String {
        val decomposed = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFD)
        return decomposed.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "").lowercase()
    }

    fun unlockEncryptedNote(note: Note, password: String): Boolean {
        val cipherText = note.encryptedPayload ?: note.content
        val result = NoteCrypto.decrypt(cipherText, password.toCharArray())
        return if (result.isSuccess) {
            val decrypted = result.getOrThrow()
            unlockedNotes[note.id] = password
            _currentEditingNote.value = note.copy(content = decrypted)
            com.example.util.AppLogger.i("NoteCrypto", "Nota descifrada correctamente (id=${note.id})")
            true
        } else {
            com.example.util.AppLogger.w("NoteCrypto", "Contraseña incorrecta o fallo al descifrar nota (id=${note.id})")
            false
        }
    }

    fun setNoteEncryption(note: Note, password: String) {
        viewModelScope.launch {
            val cipher = NoteCrypto.encrypt(note.content, password.toCharArray())
            unlockedNotes[note.id] = password
            val updated = note.copy(
                isEncrypted = true,
                encryptedPayload = cipher,
                isDirty = true,
                localModifiedAt = System.currentTimeMillis()
            )
            noteDao.insertOrUpdate(NoteEntity.fromDomain(updated.copy(content = cipher)))
            _currentEditingNote.value = updated
        }
    }

    fun removeNoteEncryption(note: Note) {
        viewModelScope.launch {
            unlockedNotes.remove(note.id)
            val plainContent = _currentEditingNote.value?.content ?: note.content
            val updated = note.copy(
                isEncrypted = false,
                encryptedPayload = null,
                content = plainContent,
                isDirty = true,
                localModifiedAt = System.currentTimeMillis()
            )
            noteDao.insertOrUpdate(NoteEntity.fromDomain(updated))
            _currentEditingNote.value = updated
        }
    }

    fun duplicateNote(note: Note) {
        viewModelScope.launch {
            val copy = note.copy(
                id = UUID.randomUUID().toString(),
                title = "Copia de ${note.title}",
                serverPath = null,
                etag = null,
                isDirty = true,
                localModifiedAt = System.currentTimeMillis()
            )
            noteDao.insertOrUpdate(NoteEntity.fromDomain(copy))
        }
    }

    fun triggerSync() {
        viewModelScope.launch {
            syncManager.performSync(configFlow.value.activeNotebookPath)
        }
    }

    fun showConflictDialog(note: Note) {
        _activeConflict.value = ConflictResolutionData(
            noteId = note.id,
            localTitle = note.title,
            localContent = note.content,
            localModifiedAt = note.localModifiedAt,
            remoteTitle = note.conflictRemoteTitle ?: note.title,
            remoteContent = note.conflictRemoteContent ?: "",
            remoteModifiedAt = note.conflictRemoteModifiedAt ?: 0L
        )
    }

    fun dismissConflictDialog() {
        _activeConflict.value = null
    }

    fun resolveConflict(choice: ConflictChoice) {
        val conflict = _activeConflict.value ?: return
        viewModelScope.launch {
            syncManager.resolveConflict(conflict.noteId, choice)
            _activeConflict.value = null
            syncManager.performSync(configFlow.value.activeNotebookPath)
        }
    }

    // Recursive search across notebooks
    fun performRecursiveSearch(query: String, scope: String) {
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.isEmpty()) return

        viewModelScope.launch {
            _isRecursiveSearching.value = true
            val results = mutableListOf<RecursiveSearchResult>()
            val allNotes = noteDao.getAllNotes()
            val cfg = configFlow.value

            val targetNotes = if (scope == "current") {
                allNotes.filter { it.notebookPath == cfg.activeNotebookPath }
            } else {
                allNotes
            }

            targetNotes.forEach { entity ->
                val notebookName = cfg.allNotebooks.find { it.path == entity.notebookPath }?.name ?: "Notas"
                val titleMatch = entity.title.lowercase().contains(cleanQuery)
                val contentMatch = entity.content.lowercase().contains(cleanQuery)

                if (titleMatch) {
                    results.add(
                        RecursiveSearchResult(
                            noteId = entity.id,
                            noteName = entity.title,
                            displayName = entity.title,
                            notebookName = notebookName,
                            notebookPath = entity.notebookPath,
                            matchType = "título"
                        )
                    )
                } else if (contentMatch) {
                    results.add(
                        RecursiveSearchResult(
                            noteId = entity.id,
                            noteName = entity.title,
                            displayName = entity.title,
                            notebookName = notebookName,
                            notebookPath = entity.notebookPath,
                            matchType = "contenido"
                        )
                    )
                }
            }

            _recursiveSearchResults.value = results
            _isRecursiveSearching.value = false

            preferencesManager.addSearchHistory(
                RecursiveSearchHistoryEntry(
                    query = query,
                    scope = scope,
                    timestamp = System.currentTimeMillis(),
                    resultCount = results.size
                )
            )
        }
    }

    fun testWebDavConnection(config: WebDavConfig) {
        viewModelScope.launch {
            _isTestingConnection.value = true
            _testConnectionResult.value = null
            com.example.util.AppLogger.i("WebDavClient", "Probando conexión con ${config.serverUrl}")
            val res = webDavClient.testConnection(config)
            res.onSuccess {
                com.example.util.AppLogger.i("WebDavClient", "Prueba de conexión exitosa")
            }.onFailure { err ->
                com.example.util.AppLogger.e("WebDavClient", "Fallo en prueba de conexión: ${err.message}", err)
            }
            _testConnectionResult.value = res
            _isTestingConnection.value = false
        }
    }

    fun loadWdNotesConfFromServer(config: WebDavConfig? = null, onResult: (Result<List<Notebook>>) -> Unit = {}) {
        viewModelScope.launch {
            _isTestingConnection.value = true
            val cfg = config ?: configFlow.value
            com.example.util.AppLogger.i("WebDavClient", "Cargando wdnotes.conf desde ${cfg.serverUrl}")
            val res = webDavClient.fetchWdNotesConf(cfg)
            res.onSuccess { notebooks ->
                preferencesManager.updateNotebooks(notebooks)
                val names = notebooks.joinToString { it.name }
                com.example.util.AppLogger.i("WebDavClient", "wdnotes.conf cargado con éxito: ${notebooks.size} cuadernos")
                _testConnectionResult.value = Result.success("wdnotes.conf cargado: ${notebooks.size} cuadernos ($names)")
            }.onFailure { err ->
                com.example.util.AppLogger.e("WebDavClient", "Fallo al cargar wdnotes.conf: ${err.message}", err)
                _testConnectionResult.value = Result.failure(err)
            }
            _isTestingConnection.value = false
            onResult(res)
        }
    }

    fun saveWebDavConfig(config: WebDavConfig) {
        preferencesManager.saveConfig(config)
    }

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    /**
     * Monitors network connectivity and automatically triggers bidirectional sync
     * to upload offline-edited dirty notes and download server changes when coverage is restored.
     */
    private fun setupNetworkConnectivityListener() {
        try {
            val connectivityManager = getApplication<Application>()
                .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    viewModelScope.launch {
                        delay(1500) // Brief debounce to allow network routes to settle
                        syncManager.syncAllDirtyNotes()
                        val cfg = configFlow.value
                        if (cfg.serverUrl.isNotBlank()) {
                            syncManager.performSync(cfg.activeNotebookPath)
                        }
                    }
                }
            }
            networkCallback = callback
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (_: Exception) {}
    }

    override fun onCleared() {
        super.onCleared()
        try {
            networkCallback?.let { callback ->
                val connectivityManager = getApplication<Application>()
                    .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                connectivityManager?.unregisterNetworkCallback(callback)
            }
        } catch (_: Exception) {}
    }

    fun exportParameters(): String = preferencesManager.exportParametersJson()

    fun importParameters(json: String): Result<String> {
        val res = preferencesManager.importParametersJson(json)
        if (res.isSuccess) {
            _currentEditingNote.value = null
            _selectedNoteIds.value = emptySet()
            _selectedTag.value = null
        }
        return res
    }
}
