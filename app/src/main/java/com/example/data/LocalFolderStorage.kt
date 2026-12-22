package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalDocumentEntry(
    val documentId: String,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val size: Long
) {
    val fingerprint: String
        get() = "$lastModified:$size"
}

/**
 * Storage Access Framework (SAF) helper for reading, writing, listing and deleting notes
 * inside user-selected local device folders without requesting broad storage permissions.
 */
class LocalFolderStorage(private val context: Context) {

    companion object {
        fun isLocalPath(path: String?): Boolean {
            return !path.isNullOrBlank() && path.startsWith("content://", ignoreCase = true)
        }

        fun isSupportedNoteFilename(name: String): Boolean {
            val lower = name.lowercase()
            return !lower.startsWith(".") && (
                lower.endsWith(".md") ||
                    lower.endsWith(".markdown") ||
                    lower.endsWith(".html") ||
                    lower.endsWith(".htm")
                )
        }
    }

    fun resolveFolderDisplayName(treeUri: Uri): String {
        try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.query(
                rootUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim()
                        if (!name.isNullOrEmpty()) return name
                    }
                }
            }
            val rawLast = docId.substringAfterLast(':').substringAfterLast('/').trim()
            if (rawLast.isNotEmpty()) return rawLast
        } catch (_: Exception) {
        }
        return treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?.ifBlank { null } ?: "Carpeta local"
    }

    suspend fun listFiles(treeUriString: String): Result<List<LocalDocumentEntry>> = withContext(Dispatchers.IO) {
        try {
            val treeUri = Uri.parse(treeUriString)
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE
            )
            val results = mutableListOf<LocalDocumentEntry>()
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext()) {
                    val docId = if (idCol >= 0) cursor.getString(idCol).orEmpty() else continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR || name.isBlank()) continue
                    val lastMod = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                    val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    results.add(
                        LocalDocumentEntry(
                            documentId = docId,
                            uri = docUri,
                            displayName = name,
                            mimeType = mime,
                            lastModified = lastMod,
                            size = size
                        )
                    )
                }
            }
            Result.success(results)
        } catch (se: SecurityException) {
            val msg = "Sin permiso para acceder a la carpeta local. Vuelve a seleccionarla en Ajustes."
            AppLogger.e("LocalFolderStorage", msg, se)
            Result.failure(Exception(msg, se))
        } catch (e: Exception) {
            val msg = "No se pudo leer la carpeta local: ${e.localizedMessage ?: e.message}"
            AppLogger.e("LocalFolderStorage", msg, e)
            Result.failure(Exception(msg, e))
        }
    }

    suspend fun readText(documentUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val text = context.contentResolver.openInputStream(documentUri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: return@withContext Result.failure(IllegalStateException("No se pudo abrir el archivo local"))
            Result.success(text)
        } catch (e: Exception) {
            AppLogger.e("LocalFolderStorage", "Error al leer archivo local: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun writeNoteFile(
        treeUriString: String,
        targetFileName: String,
        content: String,
        previousFileName: String? = null
    ): Result<LocalDocumentEntry> = withContext(Dispatchers.IO) {
        try {
            val treeUri = Uri.parse(treeUriString)
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

            val existingFiles = listFiles(treeUriString).getOrElse { emptyList() }
            val existingTarget = existingFiles.find { it.displayName == targetFileName }
            val mimeType = if (targetFileName.endsWith(".md", ignoreCase = true) ||
                targetFileName.endsWith(".markdown", ignoreCase = true)
            ) {
                "text/markdown"
            } else if (targetFileName.endsWith(".txt", ignoreCase = true)) {
                "text/plain"
            } else {
                "text/html"
            }

            val targetUri = existingTarget?.uri
                ?: DocumentsContract.createDocument(context.contentResolver, parentDocUri, mimeType, targetFileName)
                ?: return@withContext Result.failure(IllegalStateException("No se pudo crear '$targetFileName' en la carpeta local"))

            writeUtf8Safely(targetUri, content)

            // Clean up old file if note was renamed or changed extension (.html <-> .md)
            if (!previousFileName.isNullOrBlank() && previousFileName != targetFileName) {
                val oldEntry = existingFiles.find { it.displayName == previousFileName }
                if (oldEntry != null) {
                    try {
                        DocumentsContract.deleteDocument(context.contentResolver, oldEntry.uri)
                    } catch (_: Exception) {
                    }
                }
            }

            val refreshed = listFiles(treeUriString).getOrNull()?.find { it.uri == targetUri || it.displayName == targetFileName }
                ?: LocalDocumentEntry(
                    documentId = DocumentsContract.getDocumentId(targetUri),
                    uri = targetUri,
                    displayName = targetFileName,
                    mimeType = mimeType,
                    lastModified = System.currentTimeMillis(),
                    size = content.toByteArray(Charsets.UTF_8).size.toLong()
                )
            Result.success(refreshed)
        } catch (se: SecurityException) {
            val msg = "Sin permiso de escritura en la carpeta local. Vuelve a seleccionarla en Ajustes."
            AppLogger.e("LocalFolderStorage", msg, se)
            Result.failure(Exception(msg, se))
        } catch (e: Exception) {
            AppLogger.e("LocalFolderStorage", "Error al guardar '$targetFileName' en carpeta local: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun deleteFile(treeUriString: String, fileName: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val files = listFiles(treeUriString).getOrElse { return@withContext Result.success(Unit) }
            val target = files.find { it.displayName == fileName } ?: return@withContext Result.success(Unit)
            DocumentsContract.deleteDocument(context.contentResolver, target.uri)
            Result.success(Unit)
        } catch (e: Exception) {
            AppLogger.e("LocalFolderStorage", "Error al eliminar '$fileName' de carpeta local: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun readPinFile(treeUriString: String): List<String> = withContext(Dispatchers.IO) {
        val files = listFiles(treeUriString).getOrNull() ?: return@withContext emptyList()
        val pinEntry = files.find { it.displayName.equals("pin.txt", ignoreCase = true) } ?: return@withContext emptyList()
        val raw = readText(pinEntry.uri).getOrNull() ?: return@withContext emptyList()
        raw.lineSequence()
            .map { it.trim().replace(Regex("""\.(html|htm|md|markdown)$""", RegexOption.IGNORE_CASE), "").lowercase() }
            .filter { it.isNotBlank() }
            .toList()
    }

    suspend fun writePinFile(treeUriString: String, pinnedNames: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        writeNoteFile(treeUriString, "pin.txt", pinnedNames.joinToString("\n"))
            .map { Unit }
    }

    private fun writeUtf8Safely(uri: Uri, content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        val modes = listOf("wt", "rwt", "w")
        var lastError: Throwable? = null
        for (mode in modes) {
            try {
                context.contentResolver.openOutputStream(uri, mode)?.use { out ->
                    out.write(bytes)
                    out.flush()
                    return
                }
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw IllegalStateException("No se pudo escribir en el archivo local", lastError)
    }
}
