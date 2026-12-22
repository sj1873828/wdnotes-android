package com.example.model

data class Notebook(
    val name: String,
    val path: String,
    val autoSync: Boolean = false,
    val excludes: List<String> = emptyList(),
    val isLocal: Boolean = false
) {
    val isLocalFolder: Boolean
        get() = isLocal || path.startsWith("content://", ignoreCase = true)
}

data class Note(
    val id: String,
    val title: String,
    val content: String,
    val tags: List<String> = emptyList(),
    val colorHex: String? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isTrashed: Boolean = false,
    val isEncrypted: Boolean = false,
    val encryptedPayload: String? = null,
    val etag: String? = null,
    val serverPath: String? = null,
    val notebookPath: String = "/dav/Notas/html/notas/",
    val format: String = "html", // "html" or "md"
    val updatedAt: Long = System.currentTimeMillis(),
    val localModifiedAt: Long = System.currentTimeMillis(),
    val serverModifiedAt: Long = 0L,
    val isDirty: Boolean = false,
    val hasConflict: Boolean = false,
    val conflictRemoteContent: String? = null,
    val conflictRemoteTitle: String? = null,
    val conflictRemoteModifiedAt: Long? = null
)

enum class NoteFilterView {
    ALL,
    ARCHIVED,
    TRASH,
    TEMPLATES
}

data class WebDavConfig(
    val serverUrl: String = "http://192.168.1.116/dav/apps/wdkeep/",
    val username: String = "",
    val password: String = "",
    val activeNotebookPath: String = "/dav/Notas/html/notas/",
    val notebooks: List<Notebook> = listOf(
        Notebook("Notas", "/dav/Notas/html/notas/", autoSync = false),
        Notebook("Trabajo", "/dav/Trabajo/html/notas/", autoSync = false),
        Notebook("Personal", "/dav/Personal/html/notas/", autoSync = false)
    ),
    val localFolders: List<Notebook> = emptyList(),
    val autoSyncOnOpen: Boolean = true,
    val autoRefresh10s: Boolean = false,
    val lastSyncTime: Long = 0L,
    val defaultNoteFormat: String = "md"
) {
    val allNotebooks: List<Notebook>
        get() = notebooks + localFolders
}

sealed interface SyncState {
    data object Idle : SyncState
    data class Syncing(val message: String = "Sincronizando con WebDAV...") : SyncState
    data class Success(val message: String, val timestamp: Long = System.currentTimeMillis()) : SyncState
    data class Error(val error: String, val timestamp: Long = System.currentTimeMillis()) : SyncState
}

data class ConflictResolutionData(
    val noteId: String,
    val localTitle: String,
    val localContent: String,
    val localModifiedAt: Long,
    val remoteTitle: String,
    val remoteContent: String,
    val remoteModifiedAt: Long
)

data class RecursiveSearchResult(
    val noteId: String,
    val noteName: String,
    val displayName: String,
    val notebookName: String,
    val notebookPath: String,
    val matchType: String // "título" or "contenido"
)

data class RecursiveSearchHistoryEntry(
    val query: String,
    val scope: String, // "current" or "all"
    val timestamp: Long,
    val resultCount: Int
)
