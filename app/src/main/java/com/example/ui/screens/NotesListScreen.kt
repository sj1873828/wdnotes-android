package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.TextButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Note
import com.example.model.NoteFilterView
import com.example.model.SyncState
import com.example.ui.components.BatchTagsDialog
import com.example.ui.components.ConflictDiffDialog
import com.example.ui.components.NotebookMenuDialog
import com.example.ui.components.PasswordDialog
import com.example.ui.components.RecursiveSearchDialog
import com.example.ui.viewmodel.NotesViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun NotesListScreen(
    viewModel: NotesViewModel,
    onOpenNote: (Note) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val notes by viewModel.filteredNotes.collectAsState()
    val allTags by viewModel.allTags.collectAsState()
    val currentView by viewModel.currentView.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedTag by viewModel.selectedTag.collectAsState()
    val selectedNoteIds by viewModel.selectedNoteIds.collectAsState()
    val isSelectionMode by viewModel.isSelectionMode.collectAsState()
    val syncState by viewModel.syncManager.syncState.collectAsState()
    val activeConflict by viewModel.activeConflict.collectAsState()
    val conflictedNotes by viewModel.conflictedNotesFlow.collectAsState(initial = emptyList())
    val activeNotebook by viewModel.activeNotebook.collectAsState()
    val config by viewModel.configFlow.collectAsState()
    val searchHistory by viewModel.preferencesManager.searchHistoryFlow.collectAsState()
    val recursiveResults by viewModel.recursiveSearchResults.collectAsState()
    val isRecursiveSearching by viewModel.isRecursiveSearching.collectAsState()
    val isDarkTheme by viewModel.preferencesManager.isDarkThemeFlow.collectAsState()
    val matchingNotebooks by viewModel.matchingNotebooks.collectAsState()
    val isLoadingTemplates by viewModel.isLoadingTemplates.collectAsState()
    val templatesError by viewModel.templatesError.collectAsState()
    val uiMessage by viewModel.uiMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    // Dialog & overlay toggles
    var showNotebookMenu by remember { mutableStateOf(false) }
    var showQuickCreateBar by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var showTopDropdownMenu by remember { mutableStateOf(false) }
    var showBatchTagsDialog by remember { mutableStateOf(false) }
    var showRecursiveSearchDialog by remember { mutableStateOf(false) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var noteToUnlock by remember { mutableStateOf<Note?>(null) }
    var templateToUse by remember { mutableStateOf<Note?>(null) }
    var templateNewTitle by remember { mutableStateOf("") }

    var quickCreateTitle by remember { mutableStateOf("") }
    var universalSearchInput by remember { mutableStateOf("") }
    var showSyncBanner by remember { mutableStateOf(false) }
    var syncBannerMessage by remember { mutableStateOf("") }

    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 2 }
    }

    LaunchedEffect(uiMessage) {
        val msg = uiMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    LaunchedEffect(syncState) {
        when (val state = syncState) {
            is SyncState.Success -> {
                syncBannerMessage = state.message
                showSyncBanner = true
                kotlinx.coroutines.delay(4500)
                showSyncBanner = false
            }
            is SyncState.Error -> snackbarHostState.showSnackbar(state.error)
            else -> {}
        }
    }

    // Active conflict dialog
    if (activeConflict != null) {
        ConflictDiffDialog(
            conflictData = activeConflict!!,
            onResolve = { choice -> viewModel.resolveConflict(choice) },
            onDismiss = { viewModel.dismissConflictDialog() }
        )
    }

    // Password unlock modal
    if (noteToUnlock != null) {
        PasswordDialog(
            isUnlocking = true,
            onConfirm = { password ->
                val target = noteToUnlock!!
                val success = viewModel.unlockEncryptedNote(target, password)
                if (success) {
                    noteToUnlock = null
                    if (currentView == NoteFilterView.TEMPLATES) {
                        templateNewTitle = target.title
                        templateToUse = target
                    } else {
                        onOpenNote(target)
                    }
                }
            },
            onDismiss = { noteToUnlock = null }
        )
    }

    // Create note from template dialog
    if (templateToUse != null) {
        val tmpl = templateToUse!!
        AlertDialog(
            onDismissRequest = { templateToUse = null },
            title = { Text("Nueva nota desde plantilla") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Plantilla: ${tmpl.title} (${tmpl.format.uppercase()})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = templateNewTitle,
                        onValueChange = { templateNewTitle = it },
                        singleLine = true,
                        label = { Text("Título (#tag1 #tag2)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("template_title_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val created = viewModel.createNoteFromTemplate(tmpl, templateNewTitle)
                        templateToUse = null
                        onOpenNote(created)
                    },
                    modifier = Modifier.testTag("confirm_create_from_template_btn")
                ) {
                    Text("Crear nota")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            templateToUse = null
                            onOpenNote(tmpl)
                        }
                    ) {
                        Text("Editar plantilla")
                    }
                    TextButton(onClick = { templateToUse = null }) {
                        Text("Cancelar")
                    }
                }
            }
        )
    }

    // Empty trash confirmation dialog
    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            title = { Text("Vaciar papelera") },
            text = { Text("¿Eliminar permanentemente todas las notas en la papelera de este cuaderno?") },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyTrashDialog = false
                        viewModel.emptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Vaciar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Notebooks dropdown dialog
    if (showNotebookMenu) {
        NotebookMenuDialog(
            notebooks = config.allNotebooks,
            activeNotebook = activeNotebook,
            onSelectNotebook = { nb ->
                viewModel.switchNotebook(nb)
                showNotebookMenu = false
            },
            onDismiss = { showNotebookMenu = false }
        )
    }

    // Batch tags dialog
    if (showBatchTagsDialog) {
        BatchTagsDialog(
            existingTags = allTags,
            onApplyTag = { tag ->
                viewModel.batchApplyTag(tag)
                showBatchTagsDialog = false
            },
            onDismiss = { showBatchTagsDialog = false }
        )
    }

    // Recursive search modal
    if (showRecursiveSearchDialog) {
        RecursiveSearchDialog(
            isSearching = isRecursiveSearching,
            results = recursiveResults,
            history = searchHistory,
            onSearch = { q, scope -> viewModel.performRecursiveSearch(q, scope) },
            onRemoveHistory = { q -> viewModel.preferencesManager.removeSearchHistory(q) },
            onSelectResult = { res ->
                val targetNote = notes.find { it.id == res.noteId }
                if (targetNote != null) onOpenNote(targetNote)
            },
            onDismiss = { showRecursiveSearchDialog = false }
        )
    }

    var notesPageLimit by remember { mutableStateOf(25) }
    val isSearchingOrFiltered = searchQuery.isNotBlank() || selectedTag != null

    val pinnedNotes = remember(notes) { notes.filter { it.isPinned } }
    val otherNotes = remember(notes) { notes.filter { !it.isPinned } }
    val displayOtherNotes = remember(otherNotes, notesPageLimit, isSearchingOrFiltered) {
        if (isSearchingOrFiltered || otherNotes.size <= notesPageLimit) otherNotes else otherNotes.take(notesPageLimit)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // Top Action Bar exactly matching #top-action-bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 8.dp, start = 12.dp, end = 8.dp, bottom = 8.dp)
            ) {
                // Main Title Button (huge 2.5rem font + chevron + total badge)
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showNotebookMenu = true }
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (currentView) {
                            NoteFilterView.ALL -> activeNotebook.name
                            NoteFilterView.ARCHIVED -> "Archivadas"
                            NoteFilterView.TRASH -> "Papelera"
                            NoteFilterView.TEMPLATES -> "Plantillas"
                        },
                        style = TextStyle(
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1).sp,
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Cambiar Notebook",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    // Badge: #totalNotesCountHeader
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 2.dp)
                    ) {
                        Text(
                            text = notes.size.toString(),
                            style = TextStyle(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                // Top right actions: [+] [Search] [Menu]
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            showQuickCreateBar = !showQuickCreateBar
                            showSearchBar = false
                        },
                        modifier = Modifier
                            .size(42.dp)
                            .testTag("quick_create_top_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Crear nota rápida", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    IconButton(
                        onClick = {
                            showSearchBar = !showSearchBar
                            showQuickCreateBar = false
                        },
                        modifier = Modifier
                            .size(42.dp)
                            .testTag("toggle_search_btn")
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "Buscar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    val syncIconColor = when {
                        syncState is SyncState.Syncing -> Color(0xFFFFB300) // Amarillo al sincronizar
                        syncState is SyncState.Success || (syncState is SyncState.Idle && config.lastSyncTime > 0) -> Color(0xFF10B981) // Verde al estar sincronizado
                        syncState is SyncState.Error -> Color(0xFFEF4444) // Rojo en caso de error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    IconButton(
                        onClick = {
                            viewModel.triggerSync()
                        },
                        modifier = Modifier
                            .size(42.dp)
                            .testTag("sync_top_btn")
                    ) {
                        if (syncState is SyncState.Syncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFFFFB300)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = "Actualizar lista",
                                tint = syncIconColor
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showTopDropdownMenu = true },
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("settings_btn")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menú", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        // Dropdown matching #settings-dropdown
                        DropdownMenu(
                            expanded = showTopDropdownMenu,
                            onDismissRequest = { showTopDropdownMenu = false },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Notas") },
                                leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                                trailingIcon = { if (currentView == NoteFilterView.ALL) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    viewModel.setFilterView(NoteFilterView.ALL)
                                    showTopDropdownMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Archivadas") },
                                leadingIcon = { Icon(Icons.Default.Archive, contentDescription = null) },
                                trailingIcon = { if (currentView == NoteFilterView.ARCHIVED) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    viewModel.setFilterView(NoteFilterView.ARCHIVED)
                                    showTopDropdownMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Papelera") },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                trailingIcon = { if (currentView == NoteFilterView.TRASH) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    viewModel.setFilterView(NoteFilterView.TRASH)
                                    showTopDropdownMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Plantillas") },
                                leadingIcon = { Icon(Icons.Default.FileCopy, contentDescription = null) },
                                trailingIcon = { if (currentView == NoteFilterView.TEMPLATES) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    viewModel.setFilterView(NoteFilterView.TEMPLATES)
                                    showTopDropdownMenu = false
                                },
                                modifier = Modifier.testTag("menu_templates_item")
                            )

                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                            // Default note creation format selector ("Crear en: HTML | MD")
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Crear en:", style = MaterialTheme.typography.bodyMedium)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            val isMdDefault = config.defaultNoteFormat.equals("md", ignoreCase = true)
                                            Surface(
                                                onClick = {
                                                    viewModel.setDefaultNoteFormat("md")
                                                    showTopDropdownMenu = false
                                                },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isMdDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier.testTag("menu_default_format_md")
                                            ) {
                                                Text(
                                                    "MD",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isMdDefault) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            Surface(
                                                onClick = {
                                                    viewModel.setDefaultNoteFormat("html")
                                                    showTopDropdownMenu = false
                                                },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (!isMdDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier.testTag("menu_default_format_html")
                                            ) {
                                                Text(
                                                    "HTML",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (!isMdDefault) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                },
                                onClick = {}
                            )

                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                            DropdownMenuItem(
                                text = { Text("Búsqueda Recursiva") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                onClick = {
                                    showRecursiveSearchDialog = true
                                    showTopDropdownMenu = false
                                }
                            )

                            DropdownMenuItem(
                                text = {
                                    Text(if (config.autoRefresh10s) "Refresco cada 10s (Activo)" else "Refresco cada 10 segundos")
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = if (config.autoRefresh10s) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    viewModel.toggleAutoRefresh10s()
                                    showTopDropdownMenu = false
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Sincronizar Notas") },
                                leadingIcon = {
                                    if (syncState is SyncState.Syncing) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFFFFB300))
                                    } else {
                                        Icon(Icons.Default.Sync, contentDescription = null, tint = syncIconColor)
                                    }
                                },
                                onClick = {
                                    viewModel.triggerSync()
                                    showTopDropdownMenu = false
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Actualizar lista") },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                onClick = {
                                    viewModel.triggerSync()
                                    showTopDropdownMenu = false
                                }
                            )

                            DropdownMenuItem(
                                text = { Text(if (isDarkTheme) "Tema Claro" else "Tema Oscuro") },
                                leadingIcon = { Icon(Icons.Default.Brightness4, contentDescription = null) },
                                onClick = {
                                    viewModel.preferencesManager.setDarkTheme(!isDarkTheme)
                                    showTopDropdownMenu = false
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Ajustes WebDAV") },
                                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                onClick = {
                                    showTopDropdownMenu = false
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }
            }

            // Conflict Warning Banner if conflicts exist
            if (conflictedNotes.isNotEmpty()) {
                val firstConflict = conflictedNotes.first()
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "¡Conflicto de sincronización detectado!",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Button(
                            onClick = { viewModel.showConflictDialog(firstConflict.toDomain()) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Comparar y resolver", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Tags row (tag-chip-select from SPA)
            if (allTags.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(allTags.size) { index ->
                        val tag = allTags[index]
                        val isSelected = selectedTag == tag
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { viewModel.setSelectedTag(if (isSelected) null else tag) }
                        ) {
                            Text(
                                text = "#$tag",
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Main notes list (groups matching #notes-grid-container and .notes-group)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                // Trash 7-day retention banner
                if (currentView == NoteFilterView.TRASH) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Las notas de la papelera se eliminan después de 7 días.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (notes.isNotEmpty()) {
                                    TextButton(onClick = { showEmptyTrashDialog = true }) {
                                        Text("Vaciar", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Templates view hint, loading, or error
                if (currentView == NoteFilterView.TEMPLATES) {
                    if (isLoadingTemplates) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                                Text(
                                    text = "Cargando plantillas de .template/...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (templatesError != null) {
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = templatesError ?: "Error al cargar plantillas",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Button(onClick = { viewModel.loadTemplates() }) {
                                        Text("Reintentar")
                                    }
                                }
                            }
                        }
                    } else if (notes.isNotEmpty()) {
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FileCopy,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Toca una plantilla para crear una nueva nota en «${activeNotebook.name}».",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Matching notebooks quick jump during search
                if (searchQuery.isNotBlank() && matchingNotebooks.isNotEmpty()) {
                    item {
                        Text(
                            text = "NOTEBOOKS",
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                letterSpacing = (-0.3).sp
                            ),
                            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp, start = 4.dp)
                        )
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                matchingNotebooks.forEachIndexed { index, nb ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.switchNotebook(nb)
                                                universalSearchInput = ""
                                                viewModel.setSearchQuery("")
                                                showSearchBar = false
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MenuBook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = nb.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Abrir",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (index < matchingNotebooks.size - 1) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }

                if (notes.isEmpty() && !(currentView == NoteFilterView.TEMPLATES && (isLoadingTemplates || templatesError != null))) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when (currentView) {
                                    NoteFilterView.TRASH -> "La papelera está vacía."
                                    NoteFilterView.TEMPLATES -> "No hay plantillas en .template/."
                                    NoteFilterView.ARCHIVED -> "No hay notas archivadas en este cuaderno."
                                    NoteFilterView.ALL -> "No hay notas en este cuaderno..."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // ANCLADAS section (only in ALL view and when pinned notes exist)
                if (pinnedNotes.isNotEmpty() && currentView == NoteFilterView.ALL) {
                    item {
                        Text(
                            text = "ANCLADAS",
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                letterSpacing = (-0.3).sp
                            ),
                            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp, start = 4.dp)
                        )
                    }
                    item {
                        // .notes-group
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                pinnedNotes.forEachIndexed { index, note ->
                                    key(note.id) {
                                        SpaNoteCardItem(
                                            note = note,
                                            isSelectionMode = isSelectionMode,
                                            isSelected = selectedNoteIds.contains(note.id),
                                            onSelect = { viewModel.toggleNoteSelection(note.id) },
                                            onTagClick = { tag ->
                                                viewModel.setSelectedTag(if (selectedTag == tag) null else tag)
                                            },
                                            onClick = {
                                                if (isSelectionMode) {
                                                    viewModel.toggleNoteSelection(note.id)
                                                } else if (note.isEncrypted) {
                                                    noteToUnlock = note
                                                } else {
                                                    onOpenNote(note)
                                                }
                                            },
                                            onLongClick = {
                                                viewModel.toggleNoteSelection(note.id)
                                            }
                                        )
                                        if (index < pinnedNotes.size - 1) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // NOTAS / PLANTILLAS section
                if (displayOtherNotes.isNotEmpty()) {
                    if (pinnedNotes.isNotEmpty() && currentView == NoteFilterView.ALL) {
                        item {
                            Text(
                                text = "NOTAS",
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    letterSpacing = (-0.3).sp
                                ),
                                modifier = Modifier.padding(top = 18.dp, bottom = 6.dp, start = 4.dp)
                            )
                        }
                    }
                    item {
                        // .notes-group
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                displayOtherNotes.forEachIndexed { index, note ->
                                    key(note.id) {
                                        SpaNoteCardItem(
                                            note = note,
                                            isSelectionMode = isSelectionMode && currentView != NoteFilterView.TEMPLATES,
                                            isSelected = selectedNoteIds.contains(note.id),
                                            onSelect = { viewModel.toggleNoteSelection(note.id) },
                                            onTagClick = { tag ->
                                                viewModel.setSelectedTag(if (selectedTag == tag) null else tag)
                                            },
                                            onClick = {
                                                if (currentView == NoteFilterView.TEMPLATES) {
                                                    if (note.isEncrypted) {
                                                        noteToUnlock = note
                                                    } else {
                                                        templateNewTitle = note.title
                                                        templateToUse = note
                                                    }
                                                } else if (isSelectionMode) {
                                                    viewModel.toggleNoteSelection(note.id)
                                                } else if (note.isEncrypted) {
                                                    noteToUnlock = note
                                                } else {
                                                    onOpenNote(note)
                                                }
                                            },
                                            onLongClick = {
                                                if (currentView != NoteFilterView.TEMPLATES) {
                                                    viewModel.toggleNoteSelection(note.id)
                                                }
                                            }
                                        )
                                        if (index < displayOtherNotes.size - 1) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        }
                                    }
                                }

                                if (!isSearchingOrFiltered && otherNotes.size > notesPageLimit) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    TextButton(
                                        onClick = { notesPageLimit += 25 },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "Cargar más notas (${otherNotes.size - notesPageLimit} restantes)...",
                                            style = TextStyle(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(90.dp))
                }
            }
        }

        // Floating Quick Create Bar matching #create-wrapper
        AnimatedVisibility(
            visible = showQuickCreateBar,
            enter = slideInVertically() + fadeIn(),
            exit = slideOutVertically() + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 8.dp, end = 8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = quickCreateTitle,
                        onValueChange = { quickCreateTitle = it },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        decorationBox = { innerTextField ->
                            if (quickCreateTitle.isEmpty()) {
                                Text(
                                    text = "Nombre de la nueva nota (#tag1 #tag2)...",
                                    style = TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                            }
                            innerTextField()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .testTag("quick_create_input")
                    )

                    Button(
                        onClick = {
                            if (quickCreateTitle.isNotBlank()) {
                                val created = viewModel.createNewNote(quickCreateTitle)
                                quickCreateTitle = ""
                                showQuickCreateBar = false
                                onOpenNote(created)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("confirm_create_note_btn")
                    ) {
                        Text("CREAR", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }

                    IconButton(onClick = { showQuickCreateBar = false }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Floating Search Bar matching #search-wrapper
        AnimatedVisibility(
            visible = showSearchBar,
            enter = slideInVertically() + fadeIn(),
            exit = slideOutVertically() + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 8.dp, end = 8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = universalSearchInput,
                        onValueChange = {
                            universalSearchInput = it
                            viewModel.setSearchQuery(it)
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        decorationBox = { innerTextField ->
                            if (universalSearchInput.isEmpty()) {
                                Text(
                                    text = "Filtrar o crear nota...",
                                    style = TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                            }
                            innerTextField()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .testTag("universal_search_input")
                    )

                    IconButton(
                        onClick = {
                            if (universalSearchInput.isNotBlank()) {
                                val created = viewModel.createNewNote(universalSearchInput)
                                universalSearchInput = ""
                                viewModel.setSearchQuery("")
                                showSearchBar = false
                                onOpenNote(created)
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Crear", tint = MaterialTheme.colorScheme.primary)
                    }

                    IconButton(
                        onClick = {
                            universalSearchInput = ""
                            viewModel.setSearchQuery("")
                            showSearchBar = false
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = "Cerrar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Selection Toolbar matching #selection-toolbar
        AnimatedVisibility(
            visible = isSelectionMode,
            enter = slideInVertically() + fadeIn(),
            exit = slideOutVertically() + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 8.dp, end = 8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.clearSelection() }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cancelar selección", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        Text(
                            text = "${selectedNoteIds.size} seleccionada${if (selectedNoteIds.size == 1) "" else "s"}",
                            style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.selectAll() }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Seleccionar todo", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton(onClick = { viewModel.batchPinSelected(true) }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.PushPin, contentDescription = "Fijar seleccionadas", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton(onClick = { showBatchTagsDialog = true }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.LocalOffer, contentDescription = "Gestionar etiquetas", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton(
                            onClick = { viewModel.batchDeleteSelected() },
                            modifier = Modifier.size(42.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        val visibleCount = if (isSearchingOrFiltered) notes.size else (pinnedNotes.size + displayOtherNotes.size)
        // Floating Bottom-Left Notes Count Badge matching #notes-count
        Surface(
            shape = RoundedCornerShape(99.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 4.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 14.dp)
        ) {
            Text(
                text = if (!isSearchingOrFiltered && otherNotes.size > notesPageLimit) "$visibleCount de ${notes.size} Notas" else "$visibleCount ${if (visibleCount == 1) "Nota" else "Notas"}",
                style = TextStyle(
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        // Floating Scroll-to-Top Button matching #scroll-toggle-btn
        if (showScrollToTop) {
            Surface(
                shape = RoundedCornerShape(15.dp),
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 14.dp)
                    .size(50.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .clickable {
                        coroutineScope.launch {
                            listState.animateScrollToItem(0)
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Ir arriba",
                        tint = Color.White
                    )
                }
            }
        }

        // Green bottom banner for sync status
        AnimatedVisibility(
            visible = showSyncBanner,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF2E7D32), // Success Green
                shadowElevation = 8.dp,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = syncBannerMessage,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { showSyncBanner = false },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cerrar",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/**
 * Note row card matching .note-card from the SPA CSS
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SpaNoteCardItem(
    note: Note,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onTagClick: (String) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    val dateStr = remember(note.localModifiedAt) { dateFormat.format(Date(note.localModifiedAt)) }

    val cardBg = if (isSelected) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        note.colorHex?.let {
            try {
                Color(android.graphics.Color.parseColor(it)).copy(alpha = 0.25f)
            } catch (_: Exception) {
                null
            }
        } ?: Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardBg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
            .padding(horizontal = 15.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onSelect() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    checkmarkColor = Color.White
                ),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(20.dp)
            )
        } else {
            // .list-view-bullet: color primary or yellow if pinned
            Text(
                text = "•",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (note.isPinned) Color(0xFFFFD600) else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 10.dp)
            )
        }

        if (note.isEncrypted) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "Cifrada",
                tint = Color(0xFFF59E0B),
                modifier = Modifier
                    .size(16.dp)
                    .padding(end = 6.dp)
            )
        }

        // Title .list-view-title
        Text(
            text = note.title,
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(6.dp))

        // Clickable Tags .list-view-tag
        note.tags.take(2).forEach { tag ->
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onTagClick(tag) }
            ) {
                Text(
                    text = tag,
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        // Date .list-view-date
        Text(
            text = dateStr,
            style = TextStyle(
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            ),
            maxLines = 1
        )
    }
}
