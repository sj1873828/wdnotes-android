package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.Note

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val content: String,
    val tags: List<String>,
    val colorHex: String?,
    val isPinned: Boolean,
    val isArchived: Boolean,
    val isTrashed: Boolean,
    val isEncrypted: Boolean,
    val encryptedPayload: String?,
    val etag: String?,
    val serverPath: String?,
    val notebookPath: String,
    val format: String = "html",
    val updatedAt: Long,
    val localModifiedAt: Long,
    val serverModifiedAt: Long,
    val isDirty: Boolean,
    val hasConflict: Boolean,
    val conflictRemoteContent: String?,
    val conflictRemoteTitle: String?,
    val conflictRemoteModifiedAt: Long?
) {
    fun toDomain(): Note = Note(
        id = id,
        title = title,
        content = content,
        tags = tags,
        colorHex = colorHex,
        isPinned = isPinned,
        isArchived = isArchived,
        isTrashed = isTrashed,
        isEncrypted = isEncrypted,
        encryptedPayload = encryptedPayload,
        etag = etag,
        serverPath = serverPath,
        notebookPath = notebookPath,
        format = format,
        updatedAt = updatedAt,
        localModifiedAt = localModifiedAt,
        serverModifiedAt = serverModifiedAt,
        isDirty = isDirty,
        hasConflict = hasConflict,
        conflictRemoteContent = conflictRemoteContent,
        conflictRemoteTitle = conflictRemoteTitle,
        conflictRemoteModifiedAt = conflictRemoteModifiedAt
    )

    companion object {
        fun fromDomain(note: Note): NoteEntity = NoteEntity(
            id = note.id,
            title = note.title,
            content = note.content,
            tags = note.tags,
            colorHex = note.colorHex,
            isPinned = note.isPinned,
            isArchived = note.isArchived,
            isTrashed = note.isTrashed,
            isEncrypted = note.isEncrypted,
            encryptedPayload = note.encryptedPayload,
            etag = note.etag,
            serverPath = note.serverPath,
            notebookPath = note.notebookPath,
            format = note.format,
            updatedAt = note.updatedAt,
            localModifiedAt = note.localModifiedAt,
            serverModifiedAt = note.serverModifiedAt,
            isDirty = note.isDirty,
            hasConflict = note.hasConflict,
            conflictRemoteContent = note.conflictRemoteContent,
            conflictRemoteTitle = note.conflictRemoteTitle,
            conflictRemoteModifiedAt = note.conflictRemoteModifiedAt
        )
    }
}
