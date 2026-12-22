package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.NoteDao
import com.example.data.NoteEntity
import com.example.data.PreferencesManager
import com.example.model.Note
import com.example.model.SyncState
import com.example.model.WebDavConfig
import com.example.sync.ConflictChoice
import com.example.sync.SyncManager
import com.example.webdav.PreconditionFailedException
import com.example.webdav.RemoteWebDavFile
import com.example.webdav.WebDavClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncManagerTest {

    private lateinit var fakeDao: FakeNoteDao
    private lateinit var fakeWebDav: FakeWebDavClient
    private lateinit var prefsManager: PreferencesManager
    private lateinit var syncManager: SyncManager

    private val testNotebook = "/dav/Notas/html/notas/"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefsManager = PreferencesManager(context)
        prefsManager.saveConfig(
            WebDavConfig(
                serverUrl = "http://example.com/dav/",
                username = "testuser",
                password = "testpassword",
                activeNotebookPath = testNotebook
            )
        )
        fakeDao = FakeNoteDao()
        fakeWebDav = FakeWebDavClient()
        syncManager = SyncManager(fakeDao, fakeWebDav, prefsManager)
    }

    // 1. Caso: Archivo solo local -> Sube al servidor y limpia isDirty
    @Test
    fun testOnlyLocalFile_isUploadedToServer() = runBlocking {
        val localNote = NoteEntity(
            id = "note-local-1",
            title = "Nota Solo Local",
            content = "<p>Contenido local nuevo</p>",
            tags = listOf("trabajo"),
            colorHex = "#2F88FF",
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = null,
            serverPath = null,
            notebookPath = testNotebook,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = System.currentTimeMillis(),
            serverModifiedAt = 0L,
            isDirty = true,
            hasConflict = false,
            conflictRemoteContent = null,
            conflictRemoteTitle = null,
            conflictRemoteModifiedAt = null
        )
        fakeDao.insertOrUpdate(localNote)

        // Remote server starts empty
        fakeWebDav.remoteFiles[testNotebook] = emptyList()

        val result = syncManager.performSync(testNotebook)
        assertTrue("Sync should succeed", result.isSuccess)

        // Verify note file was uploaded
        val noteUploads = fakeWebDav.uploadedFiles.filterKeys { it != "sync.json" }
        assertEquals(1, noteUploads.size)
        val uploaded = noteUploads.values.first()
        assertTrue(uploaded.content.contains("Contenido local nuevo"))

        // Verify local note state updated
        val updatedNote = fakeDao.getNoteById("note-local-1")
        assertNotNull(updatedNote)
        assertFalse("isDirty should be cleared after upload", updatedNote!!.isDirty)
        assertNotNull("etag should be set", updatedNote.etag)
        assertNotNull("serverPath should be assigned", updatedNote.serverPath)
    }

    // 2. Caso: Archivo solo remoto -> Descarga y crea copia local
    @Test
    fun testOnlyRemoteFile_isDownloadedAndCreatedLocally() = runBlocking {
        val remoteFileName = "Nota Remota#servidor#c_10b981.html"
        val remoteHtml = "<h1>Nota Remota</h1><p>Contenido descargado del servidor</p>"
        val remoteHref = "$testNotebook$remoteFileName"
        val remoteEtag = "remote-etag-123"

        fakeWebDav.remoteFiles[testNotebook] = listOf(
            RemoteWebDavFile(
                name = remoteFileName,
                href = remoteHref,
                etag = remoteEtag,
                lastModified = 1700000000000L,
                contentLength = remoteHtml.length.toLong(),
                isDirectory = false
            )
        )
        fakeWebDav.fileContents[remoteHref] = Pair(remoteHtml, remoteEtag)

        val result = syncManager.performSync(testNotebook)
        assertTrue("Sync should succeed", result.isSuccess)

        // Local notes should now contain the downloaded note
        val allLocal = fakeDao.getAllNotes()
        assertEquals(1, allLocal.size)
        val downloadedNote = allLocal.first()
        assertEquals("Nota Remota", downloadedNote.title)
        assertTrue(downloadedNote.content.contains("Contenido descargado del servidor"))
        assertEquals("remote-etag-123", downloadedNote.etag)
        assertEquals(remoteFileName, downloadedNote.serverPath)
        assertFalse(downloadedNote.isDirty)
        assertFalse(downloadedNote.hasConflict)
    }

    // 3. Caso: Cambios en solo una copia
    // 3a. Solo local cambió -> Sube actualización al servidor
    @Test
    fun testOnlyLocalChanged_uploadsUpdateToServer() = runBlocking {
        val fileName = "Nota Existente.html"
        val initialContent = "<p>Versión 1</p>"
        val initialEtag = "etag-v1"

        // Server has version 1
        fakeWebDav.remoteFiles[testNotebook] = listOf(
            RemoteWebDavFile(
                name = fileName,
                href = "$testNotebook$fileName",
                etag = initialEtag,
                lastModified = 1700000000000L,
                contentLength = initialContent.length.toLong(),
                isDirectory = false
            )
        )
        fakeWebDav.fileContents["$testNotebook$fileName"] = Pair(initialContent, initialEtag)

        // Local has version 2 (dirty)
        val localNote = NoteEntity(
            id = "note-sync-1",
            title = "Nota Existente",
            content = "<p>Versión 2 modificada localmente</p>",
            tags = emptyList(),
            colorHex = null,
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = initialEtag,
            serverPath = fileName,
            notebookPath = testNotebook,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = System.currentTimeMillis(),
            serverModifiedAt = 1700000000000L,
            isDirty = true,
            hasConflict = false,
            conflictRemoteContent = null,
            conflictRemoteTitle = null,
            conflictRemoteModifiedAt = null
        )
        fakeDao.insertOrUpdate(localNote)

        val result = syncManager.performSync(testNotebook)
        assertTrue(result.isSuccess)

        // Server should receive version 2
        val uploaded = fakeWebDav.uploadedFiles[fileName]
        assertNotNull(uploaded)
        assertTrue(uploaded!!.content.contains("Versión 2 modificada localmente"))

        val updatedLocal = fakeDao.getNoteById("note-sync-1")
        assertFalse("isDirty should be cleared", updatedLocal!!.isDirty)
    }

    // 3b. Solo remoto cambió -> Descarga y actualiza local
    @Test
    fun testOnlyRemoteChanged_downloadsUpdateToLocal() = runBlocking {
        val fileName = "Nota Colaborativa.html"
        val serverV2Content = "<h1>Nota Colaborativa</h1><p>Cambios hechos desde otro PC</p>"
        val serverV2Etag = "etag-v2-remote"

        // Server has v2 with new etag
        fakeWebDav.remoteFiles[testNotebook] = listOf(
            RemoteWebDavFile(
                name = fileName,
                href = "$testNotebook$fileName",
                etag = serverV2Etag,
                lastModified = 1700005000000L,
                contentLength = serverV2Content.length.toLong(),
                isDirectory = false
            )
        )
        fakeWebDav.fileContents["$testNotebook$fileName"] = Pair(serverV2Content, serverV2Etag)

        // Local has v1 and is clean (!isDirty)
        val localNote = NoteEntity(
            id = "note-sync-2",
            title = "Nota Colaborativa",
            content = "<p>Versión 1 local antigua</p>",
            tags = emptyList(),
            colorHex = null,
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = "etag-v1-old",
            serverPath = fileName,
            notebookPath = testNotebook,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = 1700000000000L,
            serverModifiedAt = 1700000000000L,
            isDirty = false,
            hasConflict = false,
            conflictRemoteContent = null,
            conflictRemoteTitle = null,
            conflictRemoteModifiedAt = null
        )
        fakeDao.insertOrUpdate(localNote)

        val result = syncManager.performSync(testNotebook)
        assertTrue(result.isSuccess)

        val updatedLocal = fakeDao.getNoteById("note-sync-2")
        assertNotNull(updatedLocal)
        assertTrue(updatedLocal!!.content.contains("Cambios hechos desde otro PC"))
        assertEquals(serverV2Etag, updatedLocal.etag)
        assertFalse(updatedLocal.isDirty)
        assertFalse(updatedLocal.hasConflict)
    }

    // 4. Caso: Conflicto entre ambas copias (ambas cambiaron con contenido diferente)
    @Test
    fun testConflict_whenBothChanged_doesNotOverwrite_andMarksConflict() = runBlocking {
        val fileName = "Nota en Conflicto.html"
        val remoteContent = "<h1>Nota en Conflicto</h1><p>Edición remota desde la web</p>"
        val remoteEtag = "remote-etag-conflict-99"

        fakeWebDav.remoteFiles[testNotebook] = listOf(
            RemoteWebDavFile(
                name = fileName,
                href = "$testNotebook$fileName",
                etag = remoteEtag,
                lastModified = 1700008000000L,
                contentLength = remoteContent.length.toLong(),
                isDirectory = false
            )
        )
        fakeWebDav.fileContents["$testNotebook$fileName"] = Pair(remoteContent, remoteEtag)

        // Local has different unsynced edits (isDirty = true)
        val localNote = NoteEntity(
            id = "note-conflict-1",
            title = "Nota en Conflicto",
            content = "<p>Edición local en el teléfono</p>",
            tags = emptyList(),
            colorHex = null,
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = "initial-etag-base",
            serverPath = fileName,
            notebookPath = testNotebook,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = System.currentTimeMillis(),
            serverModifiedAt = 1700000000000L,
            isDirty = true,
            hasConflict = false,
            conflictRemoteContent = null,
            conflictRemoteTitle = null,
            conflictRemoteModifiedAt = null
        )
        fakeDao.insertOrUpdate(localNote)

        val result = syncManager.performSync(testNotebook)
        assertTrue(result.isSuccess)

        // Neither local nor remote should be destroyed
        val noteAfterSync = fakeDao.getNoteById("note-conflict-1")
        assertNotNull(noteAfterSync)
        assertTrue("Conflict must be flagged", noteAfterSync!!.hasConflict)
        assertEquals("<p>Edición local en el teléfono</p>", noteAfterSync.content)
        assertNotNull("Remote content must be saved for comparison", noteAfterSync.conflictRemoteContent)
        assertTrue(noteAfterSync.conflictRemoteContent!!.contains("Edición remota desde la web"))

        // Remote copy on server was NOT overwritten
        val uploaded = fakeWebDav.uploadedFiles[fileName]
        assertNull("Local copy should NOT have overwritten the remote copy during conflict", uploaded)
    }

    // 5. Caso: Archivo sin cambios -> No transfiere nada
    @Test
    fun testNoChanges_transfersNoFiles() = runBlocking {
        val fileName = "Nota Sin Cambios.html"
        val content = "<p>Texto idéntico</p>"
        val etag = "etag-identical-100"

        fakeWebDav.remoteFiles[testNotebook] = listOf(
            RemoteWebDavFile(
                name = fileName,
                href = "$testNotebook$fileName",
                etag = etag,
                lastModified = 1700000000000L,
                contentLength = content.length.toLong(),
                isDirectory = false
            )
        )
        fakeWebDav.fileContents["$testNotebook$fileName"] = Pair(content, etag)

        val localNote = NoteEntity(
            id = "note-unchanged-1",
            title = "Nota Sin Cambios",
            content = content,
            tags = emptyList(),
            colorHex = null,
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = etag,
            serverPath = fileName,
            notebookPath = testNotebook,
            updatedAt = 1700000000000L,
            localModifiedAt = 1700000000000L,
            serverModifiedAt = 1700000000000L,
            isDirty = false,
            hasConflict = false,
            conflictRemoteContent = null,
            conflictRemoteTitle = null,
            conflictRemoteModifiedAt = null
        )
        fakeDao.insertOrUpdate(localNote)

        val result = syncManager.performSync(testNotebook)
        assertTrue(result.isSuccess)
        assertEquals(0, fakeWebDav.uploadedFiles.size)
        assertEquals("Sincronización completada: Todo al día", result.getOrNull())
    }

    // 6. Caso: Fallos de red o transferencia -> Informa de error y mantiene copias intactas
    @Test
    fun testNetworkFailure_preservesLocalAndRemoteUntouched_andReportsError() = runBlocking {
        val localNote = NoteEntity(
            id = "note-net-err-1",
            title = "Nota Intacta",
            content = "<p>Texto seguro</p>",
            tags = emptyList(),
            colorHex = null,
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = "etag-1",
            serverPath = "Nota Intacta.html",
            notebookPath = testNotebook,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = System.currentTimeMillis(),
            serverModifiedAt = 0L,
            isDirty = true,
            hasConflict = false,
            conflictRemoteContent = null,
            conflictRemoteTitle = null,
            conflictRemoteModifiedAt = null
        )
        fakeDao.insertOrUpdate(localNote)

        // Simulate network failure on listFiles
        fakeWebDav.simulateNetworkError = true

        val result = syncManager.performSync(testNotebook)
        assertTrue("Sync should return failure result on network error", result.isFailure)
        assertTrue(syncManager.syncState.value is SyncState.Error)

        // Local note remains 100% intact with isDirty = true
        val localAfter = fakeDao.getNoteById("note-net-err-1")
        assertNotNull(localAfter)
        assertEquals("<p>Texto seguro</p>", localAfter!!.content)
        assertTrue("isDirty must stay true when sync fails", localAfter.isDirty)
    }

    // 7. Caso: Resolución de conflicto -> Elegir versión local vs remota
    @Test
    fun testResolveConflict_keepLocal_uploadsLocalAndClearsConflict() = runBlocking {
        val conflictedNote = NoteEntity(
            id = "note-resolve-1",
            title = "Nota",
            content = "<p>Versión local elegida</p>",
            tags = emptyList(),
            colorHex = null,
            isPinned = false,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = "old-etag",
            serverPath = "Nota.html",
            notebookPath = testNotebook,
            updatedAt = System.currentTimeMillis(),
            localModifiedAt = System.currentTimeMillis(),
            serverModifiedAt = 0L,
            isDirty = true,
            hasConflict = true,
            conflictRemoteContent = "<p>Versión remota descartada</p>",
            conflictRemoteTitle = "Nota Remota",
            conflictRemoteModifiedAt = 1700000000000L
        )
        fakeDao.insertOrUpdate(conflictedNote)

        val res = syncManager.resolveConflict("note-resolve-1", ConflictChoice.KEEP_LOCAL)
        assertTrue(res.isSuccess)

        val resolved = fakeDao.getNoteById("note-resolve-1")
        assertNotNull(resolved)
        assertFalse(resolved!!.hasConflict)
        assertEquals("<p>Versión local elegida</p>", resolved.content)
        assertNull(resolved.conflictRemoteContent)
    }
}

// In-memory fake NoteDao for fast, deterministic unit testing
class FakeNoteDao : NoteDao {
    val notes = mutableMapOf<String, NoteEntity>()

    override fun getActiveNotesByNotebookFlow(notebookPath: String): Flow<List<NoteEntity>> =
        flowOf(notes.values.filter { it.notebookPath == notebookPath && !it.isArchived && !it.isTrashed })

    override fun getArchivedNotesByNotebookFlow(notebookPath: String): Flow<List<NoteEntity>> =
        flowOf(notes.values.filter { it.notebookPath == notebookPath && it.isArchived && !it.isTrashed })

    override fun getTrashedNotesByNotebookFlow(notebookPath: String): Flow<List<NoteEntity>> =
        flowOf(notes.values.filter { it.notebookPath == notebookPath && it.isTrashed })

    override fun getActiveNotesFlow(): Flow<List<NoteEntity>> =
        flowOf(notes.values.filter { !it.isArchived && !it.isTrashed })

    override fun getArchivedNotesFlow(): Flow<List<NoteEntity>> =
        flowOf(notes.values.filter { it.isArchived && !it.isTrashed })

    override fun getTrashedNotesFlow(): Flow<List<NoteEntity>> =
        flowOf(notes.values.filter { it.isTrashed })

    override fun getConflictedNotesFlow(): Flow<List<NoteEntity>> =
        flowOf(notes.values.filter { it.hasConflict })

    override suspend fun getAllNotes(): List<NoteEntity> = notes.values.toList()

    override suspend fun getNotesByNotebook(notebookPath: String): List<NoteEntity> =
        notes.values.filter { it.notebookPath == notebookPath }

    override suspend fun getNoteById(id: String): NoteEntity? = notes[id]

    override fun getNoteByIdFlow(id: String): Flow<NoteEntity?> = flowOf(notes[id])

    override suspend fun getDirtyNotes(): List<NoteEntity> = notes.values.filter { it.isDirty }

    override suspend fun insertOrUpdate(note: NoteEntity) {
        notes[note.id] = note
    }

    override suspend fun insertOrUpdateAll(notes: List<NoteEntity>) {
        notes.forEach { insertOrUpdate(it) }
    }

    override suspend fun update(note: NoteEntity) {
        notes[note.id] = note
    }

    override suspend fun deleteById(id: String) {
        notes.remove(id)
    }

    override suspend fun emptyTrash() {
        notes.values.filter { it.isTrashed }.forEach { notes.remove(it.id) }
    }

    override suspend fun emptyTrashByNotebook(notebookPath: String) {
        notes.values.filter { it.notebookPath == notebookPath && it.isTrashed }.forEach { notes.remove(it.id) }
    }

    override suspend fun deleteNotesByNotebook(notebookPath: String) {
        notes.values.filter { it.notebookPath == notebookPath }.forEach { notes.remove(it.id) }
    }
}

// In-memory fake WebDavClient for fast, deterministic unit testing
class FakeWebDavClient : WebDavClient() {
    val remoteFiles = mutableMapOf<String, List<RemoteWebDavFile>>()
    val fileContents = mutableMapOf<String, Pair<String, String>>() // href -> (content, etag)
    val uploadedFiles = mutableMapOf<String, UploadedRecord>() // filename -> UploadedRecord
    var simulateNetworkError = false
    var simulateAuthError = false

    data class UploadedRecord(val dirPath: String, val content: String, val etag: String)

    override suspend fun listFiles(path: String, config: WebDavConfig): Result<List<RemoteWebDavFile>> {
        if (simulateNetworkError) return Result.failure(java.net.ConnectException("Failed to connect"))
        if (simulateAuthError) return Result.failure(Exception("Error 401: Unauthorized"))
        return Result.success(remoteFiles[path] ?: emptyList())
    }

    override suspend fun downloadFile(fileHref: String, config: WebDavConfig): Result<Pair<String, String>> {
        if (simulateNetworkError) return Result.failure(java.net.ConnectException("Failed to connect"))
        val content = fileContents[fileHref] ?: fileContents[fileHref.substringAfterLast("/")]
        return if (content != null) {
            Result.success(content)
        } else {
            Result.failure(Exception("File not found: $fileHref"))
        }
    }

    override suspend fun uploadFile(
        dirPath: String,
        fileName: String,
        content: String,
        ifMatchEtag: String?,
        config: WebDavConfig
    ): Result<String> {
        if (simulateNetworkError) return Result.failure(java.net.ConnectException("Failed to connect"))
        val newEtag = "etag-up-${UUID.randomUUID().toString().take(6)}"
        uploadedFiles[fileName] = UploadedRecord(dirPath, content, newEtag)
        return Result.success(newEtag)
    }

    override suspend fun deleteFile(dirPath: String, fileName: String, config: WebDavConfig): Result<Unit> {
        uploadedFiles.remove(fileName)
        return Result.success(Unit)
    }

    override suspend fun moveFile(
        sourceDirPath: String,
        sourceFileName: String,
        targetDirPath: String,
        targetFileName: String,
        overwrite: Boolean,
        config: WebDavConfig,
        fallbackContent: String?
    ): Result<String> {
        if (simulateNetworkError) return Result.failure(java.net.ConnectException("Failed to connect"))
        val newEtag = "etag-mv-${UUID.randomUUID().toString().take(6)}"
        uploadedFiles.remove(sourceFileName)
        uploadedFiles[targetFileName] = UploadedRecord(targetDirPath, fallbackContent.orEmpty(), newEtag)
        return Result.success(newEtag)
    }
}
