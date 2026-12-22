package com.example.data.repository

import com.example.data.NoteDao
import com.example.data.NoteEntity
import com.example.model.Note
import com.example.sync.ConflictChoice
import com.example.sync.SyncManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Contrato de repositorio para el acceso a notas.
 * Desacopla la lógica de almacenamiento local (Room) y sincronización (WebDAV) de la capa UI.
 */
interface NotesRepository {
    fun getActiveNotesByNotebookFlow(notebookPath: String): Flow<List<Note>>
    fun getArchivedNotesByNotebookFlow(notebookPath: String): Flow<List<Note>>
    fun getTrashedNotesByNotebookFlow(notebookPath: String): Flow<List<Note>>
    fun getConflictedNotesFlow(): Flow<List<Note>>
    fun getNoteByIdFlow(id: String): Flow<Note?>
    suspend fun getNoteById(id: String): Note?
    suspend fun saveNote(note: Note): Result<Unit>
    suspend fun deleteNote(id: String): Result<Unit>
    suspend fun emptyTrash(notebookPath: String): Result<Unit>
    suspend fun sync(notebookPath: String? = null): Result<String>
    suspend fun resolveConflict(noteId: String, choice: ConflictChoice): Result<Unit>
}

/**
 * Implementación optimizada de [NotesRepository] que despacha operaciones pesadas en [Dispatchers.IO].
 */
class NotesRepositoryImpl(
    private val noteDao: NoteDao,
    private val syncManager: SyncManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : NotesRepository {

    override fun getActiveNotesByNotebookFlow(notebookPath: String): Flow<List<Note>> =
        noteDao.getActiveNotesByNotebookFlow(notebookPath).map { list -> list.map { it.toDomain() } }

    override fun getArchivedNotesByNotebookFlow(notebookPath: String): Flow<List<Note>> =
        noteDao.getArchivedNotesByNotebookFlow(notebookPath).map { list -> list.map { it.toDomain() } }

    override fun getTrashedNotesByNotebookFlow(notebookPath: String): Flow<List<Note>> =
        noteDao.getTrashedNotesByNotebookFlow(notebookPath).map { list -> list.map { it.toDomain() } }

    override fun getConflictedNotesFlow(): Flow<List<Note>> =
        noteDao.getConflictedNotesFlow().map { list -> list.map { it.toDomain() } }

    override fun getNoteByIdFlow(id: String): Flow<Note?> =
        noteDao.getNoteByIdFlow(id).map { it?.toDomain() }

    override suspend fun getNoteById(id: String): Note? = withContext(ioDispatcher) {
        noteDao.getNoteById(id)?.toDomain()
    }

    override suspend fun saveNote(note: Note): Result<Unit> = withContext(ioDispatcher) {
        try {
            noteDao.insertOrUpdate(NoteEntity.fromDomain(note))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteNote(id: String): Result<Unit> = withContext(ioDispatcher) {
        try {
            noteDao.deleteById(id)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun emptyTrash(notebookPath: String): Result<Unit> = withContext(ioDispatcher) {
        try {
            noteDao.emptyTrashByNotebook(notebookPath)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun sync(notebookPath: String?): Result<String> = withContext(ioDispatcher) {
        syncManager.performSync(notebookPath)
    }

    override suspend fun resolveConflict(noteId: String, choice: ConflictChoice): Result<Unit> = withContext(ioDispatcher) {
        syncManager.resolveConflict(noteId, choice)
    }
}
