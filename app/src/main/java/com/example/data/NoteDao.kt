package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE notebookPath = :notebookPath AND isArchived = 0 AND isTrashed = 0 ORDER BY isPinned DESC, localModifiedAt DESC")
    fun getActiveNotesByNotebookFlow(notebookPath: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE notebookPath = :notebookPath AND isArchived = 1 AND isTrashed = 0 ORDER BY localModifiedAt DESC")
    fun getArchivedNotesByNotebookFlow(notebookPath: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE notebookPath = :notebookPath AND isTrashed = 1 ORDER BY localModifiedAt DESC")
    fun getTrashedNotesByNotebookFlow(notebookPath: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE isArchived = 0 AND isTrashed = 0 ORDER BY isPinned DESC, localModifiedAt DESC")
    fun getActiveNotesFlow(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE isArchived = 1 AND isTrashed = 0 ORDER BY localModifiedAt DESC")
    fun getArchivedNotesFlow(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE isTrashed = 1 ORDER BY localModifiedAt DESC")
    fun getTrashedNotesFlow(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE hasConflict = 1")
    fun getConflictedNotesFlow(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes")
    suspend fun getAllNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE notebookPath = :notebookPath")
    suspend fun getNotesByNotebook(notebookPath: String): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: String): NoteEntity?

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    fun getNoteByIdFlow(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE isDirty = 1")
    suspend fun getDirtyNotes(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAll(notes: List<NoteEntity>)

    @Update
    suspend fun update(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM notes WHERE isTrashed = 1")
    suspend fun emptyTrash()

    @Query("DELETE FROM notes WHERE notebookPath = :notebookPath AND isTrashed = 1")
    suspend fun emptyTrashByNotebook(notebookPath: String)

    @Query("DELETE FROM notes WHERE notebookPath = :notebookPath")
    suspend fun deleteNotesByNotebook(notebookPath: String)
}
