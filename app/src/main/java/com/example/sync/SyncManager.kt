package com.example.sync

import com.example.crypto.NoteCrypto
import com.example.data.LocalFolderStorage
import com.example.data.NoteDao
import com.example.data.NoteEntity
import com.example.data.PreferencesManager
import com.example.model.Note
import com.example.model.SyncState
import com.example.model.WebDavConfig
import com.example.util.HtmlMarkdownConverter
import com.example.util.NoteFileCodec
import com.example.webdav.PreconditionFailedException
import com.example.webdav.RemoteWebDavFile
import com.example.webdav.WebDavClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ConflictChoice {
    KEEP_LOCAL,
    KEEP_REMOTE,
    MERGE_BOTH
}

class SyncManager(
    private val noteDao: NoteDao,
    private val webDavClient: WebDavClient,
    private val preferencesManager: PreferencesManager,
    private val localFolderStorage: LocalFolderStorage? = null
) {
    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    // Concurrency control: prevents simultaneous or overlapping sync runs
    private val syncMutex = Mutex()

    companion object {
        fun computeSha256(input: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(input.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }

    suspend fun performSync(targetDirectory: String? = null): Result<String> = withContext(Dispatchers.IO) {
        // 1. Prevent simultaneous / duplicate sync executions
        if (!syncMutex.tryLock()) {
            val busyMsg = "Ya hay una sincronización en curso. Espera a que finalice."
            com.example.util.AppLogger.w("SyncManager", busyMsg)
            return@withContext Result.failure(IllegalStateException(busyMsg))
        }

        try {
            val config = preferencesManager.loadConfig()
            val activeDir = targetDirectory ?: config.activeNotebookPath

            if (LocalFolderStorage.isLocalPath(activeDir)) {
                return@withContext performLocalFolderSync(activeDir)
            }

            if (config.serverUrl.isBlank()) {
                val msg = "Configura el servidor WebDAV en Ajustes antes de sincronizar"
                _syncState.value = SyncState.Error(msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            com.example.util.AppLogger.i("SyncManager", "Iniciando sincronización en $activeDir")
            _syncState.value = SyncState.Syncing("Comprobando archivos en $activeDir...")

            // 2. Discover notebooks if wdnotes.conf is present on server
            val confRes = webDavClient.fetchWdNotesConf(config)
            if (confRes.isSuccess) {
                val serverNotebooks = confRes.getOrNull() ?: emptyList()
                if (serverNotebooks.isNotEmpty()) {
                    preferencesManager.updateNotebooks(serverNotebooks)
                }
            }

            // 3. Fetch remote files from server
            val remoteFilesResult = webDavClient.listFiles(activeDir, config)
            if (remoteFilesResult.isFailure) {
                val ex = remoteFilesResult.exceptionOrNull()
                val friendlyError = mapUserFriendlyError(ex, config.serverUrl, activeDir)
                com.example.util.AppLogger.e("SyncManager", "Fallo al listar archivos remotos: $friendlyError", ex)
                _syncState.value = SyncState.Error(friendlyError)
                return@withContext Result.failure(Exception(friendlyError, ex))
            }
            val remoteFiles = remoteFilesResult.getOrNull() ?: emptyList()

            // 4. Fetch pinned notes from pin.txt on server
            val pinnedNames = mutableSetOf<String>()
            val pinFilePath = if (activeDir.endsWith("/")) "${activeDir}pin.txt" else "$activeDir/pin.txt"
            val pinDownload = webDavClient.downloadFile(pinFilePath, config)
            if (pinDownload.isSuccess) {
                val (pinContent, _) = pinDownload.getOrThrow()
                pinContent.lineSequence()
                    .map { it.trim().replace(Regex("""\.(html|md)$""", RegexOption.IGNORE_CASE), "").lowercase() }
                    .filter { it.isNotBlank() }
                    .forEach { pinnedNames.add(it) }
            } else {
                val rootPinDownload = webDavClient.downloadFile("pin.txt", config)
                if (rootPinDownload.isSuccess) {
                    val (pinContent, _) = rootPinDownload.getOrThrow()
                    pinContent.lineSequence()
                        .map { it.trim().replace(Regex("""\.(html|md)$""", RegexOption.IGNORE_CASE), "").lowercase() }
                        .filter { it.isNotBlank() }
                        .forEach { pinnedNames.add(it) }
                }
            }

            fun checkIsPinned(fileName: String, displayName: String): Boolean {
                val cleanName = fileName.removeSuffix(".html").removeSuffix(".md").trim().lowercase()
                val cleanDisplay = displayName.trim().lowercase()
                return pinnedNames.contains(cleanName) || pinnedNames.contains(cleanDisplay)
            }

            // 5. Load local notes for this notebook
            _syncState.value = SyncState.Syncing("Analizando diferencias locales y remotas...")
            val localNotes = noteDao.getNotesByNotebook(activeDir).associateBy { it.id }.toMutableMap()

            // Update pin state from pin.txt if clean locally
            for (existing in localNotes.values) {
                val shouldBePinned = checkIsPinned(existing.serverPath ?: existing.title, existing.title)
                if (existing.isPinned != shouldBePinned && !existing.isDirty) {
                    val updatedPinned = existing.copy(isPinned = shouldBePinned)
                    noteDao.insertOrUpdate(updatedPinned)
                    localNotes[updatedPinned.id] = updatedPinned
                }
            }

            var downloadedCount = 0
            var uploadedCount = 0
            var conflictCount = 0
            val matchedLocalIds = mutableSetOf<String>()

            // 6. Process each remote file against local database
            for (remoteFile in remoteFiles) {
                val parsedRemote = NoteFileCodec.parseFilename(remoteFile.name)

                // Find local note by exact serverPath, or generated filename, or matching title
                val existingLocal = localNotes.values.find { local ->
                    local.id !in matchedLocalIds && (
                        local.serverPath == remoteFile.name ||
                        local.serverPath == remoteFile.href ||
                        NoteFileCodec.buildFilename(local.title, local.tags, local.colorHex, local.isArchived, local.isTrashed, local.isEncrypted, ".html") == remoteFile.name ||
                        NoteFileCodec.buildFilename(local.title, local.tags, local.colorHex, local.isArchived, local.isTrashed, local.isEncrypted, ".md") == remoteFile.name ||
                        local.title.equals(parsedRemote.displayName, ignoreCase = true)
                    )
                }

                if (existingLocal == null) {
                    // CASE A: ONLY REMOTE EXISTS (New file on server) -> Download and create local note
                    val downloadRes = webDavClient.downloadFile(remoteFile.href, config)
                    if (downloadRes.isSuccess) {
                        val (rawContent, etag) = downloadRes.getOrThrow()
                        val extractedContent = NoteFileCodec.extractContentFromRaw(rawContent)
                        val isEnc = parsedRemote.isEncrypted || NoteCrypto.isEncrypted(extractedContent)
                        val isPinnedNote = checkIsPinned(remoteFile.name, parsedRemote.displayName)

                        val newEntity = NoteEntity(
                            id = UUID.randomUUID().toString(),
                            title = parsedRemote.displayName,
                            content = extractedContent,
                            tags = parsedRemote.tags,
                            colorHex = parsedRemote.colorHex,
                            isPinned = isPinnedNote,
                            isArchived = parsedRemote.isArchived,
                            isTrashed = parsedRemote.isTrashed,
                            isEncrypted = isEnc,
                            encryptedPayload = if (isEnc) extractedContent else null,
                            etag = etag.ifBlank { remoteFile.etag },
                            serverPath = remoteFile.name,
                            notebookPath = activeDir,
                            format = parsedRemote.extension,
                            updatedAt = System.currentTimeMillis(),
                            localModifiedAt = remoteFile.lastModified.takeIf { it > 0 } ?: System.currentTimeMillis(),
                            serverModifiedAt = remoteFile.lastModified,
                            isDirty = false,
                            hasConflict = false,
                            conflictRemoteContent = null,
                            conflictRemoteTitle = null,
                            conflictRemoteModifiedAt = null
                        )
                        noteDao.insertOrUpdate(newEntity)
                        localNotes[newEntity.id] = newEntity
                        matchedLocalIds.add(newEntity.id)
                        downloadedCount++
                    } else {
                        com.example.util.AppLogger.e("SyncManager", "Error al descargar archivo nuevo ${remoteFile.name}: ${downloadRes.exceptionOrNull()?.message}")
                    }
                } else {
                    // CASE B: BOTH EXIST
                    matchedLocalIds.add(existingLocal.id)

                    val remoteEtag = remoteFile.etag.ifBlank { existingLocal.etag ?: "" }
                    val remoteEtagChanged = existingLocal.etag.orEmpty().isNotBlank() && remoteEtag.isNotBlank() && existingLocal.etag.orEmpty() != remoteEtag
                    val remoteTimestampChanged = remoteFile.lastModified > 0 && existingLocal.serverModifiedAt > 0 && remoteFile.lastModified != existingLocal.serverModifiedAt
                    val remoteMightBeChanged = remoteEtagChanged ||
                            (existingLocal.etag.isNullOrBlank() && remoteEtag.isNotBlank()) ||
                            (remoteFile.etag.isBlank() && remoteTimestampChanged)
                    val localChanged = existingLocal.isDirty

                    when {
                        // Subcase B1: Neither changed since last sync -> No transfer needed
                        !remoteMightBeChanged && !localChanged -> {
                            // Up to date. Do not transfer.
                        }

                        // Subcase B2: Remote changed, but local did NOT change -> Download and update local copy
                        remoteMightBeChanged && !localChanged -> {
                            val downloadRes = webDavClient.downloadFile(remoteFile.href, config)
                            if (downloadRes.isSuccess) {
                                val (rawContent, etag) = downloadRes.getOrThrow()
                                val extractedContent = NoteFileCodec.extractContentFromRaw(rawContent)
                                val localHash = computeSha256(existingLocal.content.trim())
                                val remoteHash = computeSha256(extractedContent.trim())

                                if (localHash == remoteHash &&
                                    existingLocal.title == parsedRemote.displayName &&
                                    existingLocal.format == parsedRemote.extension
                                ) {
                                    // Hashes match exactly: content is already identical
                                    val updatedMetadata = existingLocal.copy(
                                        etag = etag.ifBlank { remoteFile.etag },
                                        serverPath = remoteFile.name,
                                        format = parsedRemote.extension,
                                        serverModifiedAt = remoteFile.lastModified,
                                        isDirty = false,
                                        hasConflict = false
                                    )
                                    noteDao.insertOrUpdate(updatedMetadata)
                                    localNotes[updatedMetadata.id] = updatedMetadata
                                } else {
                                    val isEnc = parsedRemote.isEncrypted || NoteCrypto.isEncrypted(extractedContent)
                                    val updatedLocal = existingLocal.copy(
                                        title = parsedRemote.displayName,
                                        content = extractedContent,
                                        tags = parsedRemote.tags,
                                        colorHex = parsedRemote.colorHex,
                                        isArchived = parsedRemote.isArchived,
                                        isTrashed = parsedRemote.isTrashed,
                                        isEncrypted = isEnc,
                                        encryptedPayload = if (isEnc) extractedContent else null,
                                        etag = etag.ifBlank { remoteFile.etag },
                                        serverPath = remoteFile.name,
                                        format = parsedRemote.extension,
                                        serverModifiedAt = remoteFile.lastModified,
                                        localModifiedAt = remoteFile.lastModified.takeIf { it > 0 } ?: System.currentTimeMillis(),
                                        isDirty = false,
                                        hasConflict = false
                                    )
                                    noteDao.insertOrUpdate(updatedLocal)
                                    localNotes[updatedLocal.id] = updatedLocal
                                    downloadedCount++
                                }
                            } else {
                                com.example.util.AppLogger.e("SyncManager", "Fallo al descargar actualización de ${remoteFile.name}: ${downloadRes.exceptionOrNull()?.message}")
                            }
                        }

                        // Subcase B3: Local changed, but remote did NOT change -> Upload to server (handled in upload phase below)
                        !remoteMightBeChanged && localChanged -> {
                            // Will be uploaded in Step 7
                        }

                        // Subcase B4: BOTH changed -> Potential conflict! Compare hashes to be certain
                        remoteMightBeChanged && localChanged -> {
                            val downloadRes = webDavClient.downloadFile(remoteFile.href, config)
                            if (downloadRes.isSuccess) {
                                val (rawContent, etag) = downloadRes.getOrThrow()
                                val extractedContent = NoteFileCodec.extractContentFromRaw(rawContent)
                                val localHash = computeSha256(existingLocal.content.trim())
                                val remoteHash = computeSha256(extractedContent.trim())
                                val titlesMatch = existingLocal.title == parsedRemote.displayName

                                if (localHash == remoteHash && titlesMatch) {
                                    // Both modified to the same content: no conflict
                                    val updated = existingLocal.copy(
                                        etag = etag.ifBlank { remoteFile.etag },
                                        serverPath = remoteFile.name,
                                        serverModifiedAt = remoteFile.lastModified,
                                        isDirty = false,
                                        hasConflict = false
                                    )
                                    noteDao.insertOrUpdate(updated)
                                    localNotes[updated.id] = updated
                                } else {
                                    // TRUE CONFLICT: Do NOT overwrite either copy automatically!
                                    com.example.util.AppLogger.w("SyncManager", "Conflicto detectado en nota '${existingLocal.title}' (id=${existingLocal.id})")
                                    val conflicted = existingLocal.copy(
                                        hasConflict = true,
                                        conflictRemoteContent = extractedContent,
                                        conflictRemoteTitle = parsedRemote.displayName,
                                        conflictRemoteModifiedAt = remoteFile.lastModified,
                                        etag = etag.ifBlank { remoteFile.etag },
                                        serverPath = remoteFile.name
                                    )
                                    noteDao.insertOrUpdate(conflicted)
                                    localNotes[conflicted.id] = conflicted
                                    conflictCount++
                                }
                            } else {
                                com.example.util.AppLogger.e("SyncManager", "Fallo al descargar para comprobar conflicto en ${remoteFile.name}: ${downloadRes.exceptionOrNull()?.message}")
                            }
                        }
                    }
                }
            }

            // 7. Handle local notes that do not exist remotely
            val remoteFileNames = remoteFiles.map { it.name }.toSet()
            for (localNote in localNotes.values) {
                if (localNote.id !in matchedLocalIds) {
                    if (localNote.title.startsWith("Bienvenido a wdnotes") || localNote.tags.contains("tutorial")) {
                        continue
                    }
                    if (!localNote.isDirty && !localNote.serverPath.isNullOrBlank() && localNote.serverPath !in remoteFileNames) {
                        // The file was deleted on the remote server and local has no unsaved changes -> Delete locally
                        com.example.util.AppLogger.i("SyncManager", "Eliminando nota local eliminada en servidor: ${localNote.title}")
                        noteDao.deleteById(localNote.id)
                    }
                }
            }

            // 8. Process local dirty notes -> Upload to server
            _syncState.value = SyncState.Syncing("Subiendo cambios locales...")
            val latestLocalNotes = noteDao.getNotesByNotebook(activeDir)
            for (localNote in latestLocalNotes) {
                if (localNote.isDirty && !localNote.hasConflict) {
                    if (localNote.title.startsWith("Bienvenido a wdnotes") || localNote.tags.contains("tutorial")) {
                        continue
                    }

                    val extSuffix = if (localNote.format.equals("md", ignoreCase = true)) ".md" else ".html"
                    val remoteFileName = NoteFileCodec.buildFilename(
                        displayName = localNote.title,
                        tags = localNote.tags,
                        colorHex = localNote.colorHex,
                        isArchived = localNote.isArchived,
                        isTrashed = localNote.isTrashed,
                        isEncrypted = localNote.isEncrypted,
                        extension = extSuffix
                    )

                    val contentToUpload = serializeNotePayload(localNote)

                    val isPathChanging = !localNote.serverPath.isNullOrBlank() && localNote.serverPath != remoteFileName
                    val uploadRes = webDavClient.uploadFile(
                        dirPath = activeDir,
                        fileName = remoteFileName,
                        content = contentToUpload,
                        ifMatchEtag = if (isPathChanging) null else localNote.etag,
                        config = config
                    )

                    if (uploadRes.isSuccess) {
                        val newEtag = uploadRes.getOrThrow()

                        // If note was renamed or changed format, clean up the old file on server to prevent orphan duplicates
                        if (!localNote.serverPath.isNullOrBlank() && localNote.serverPath != remoteFileName) {
                            try {
                                webDavClient.deleteFile(activeDir, localNote.serverPath, config)
                            } catch (_: Exception) {}
                        }

                        val updated = localNote.copy(
                            etag = newEtag.ifBlank { localNote.etag },
                            serverPath = remoteFileName,
                            serverModifiedAt = System.currentTimeMillis(),
                            isDirty = false
                        )
                        noteDao.insertOrUpdate(updated)
                        uploadedCount++
                    } else {
                        val ex = uploadRes.exceptionOrNull()
                        if (ex is PreconditionFailedException) {
                            // File was modified on server concurrently
                            val conflictDownload = webDavClient.downloadFile(remoteFileName, config)
                            val (remoteContent, remoteEtag) = conflictDownload.getOrElse { Pair(localNote.content, "") }
                            val conflicted = localNote.copy(
                                hasConflict = true,
                                conflictRemoteContent = remoteContent,
                                conflictRemoteTitle = localNote.title,
                                conflictRemoteModifiedAt = System.currentTimeMillis(),
                                etag = remoteEtag
                            )
                            noteDao.insertOrUpdate(conflicted)
                            conflictCount++
                        } else {
                            com.example.util.AppLogger.e("SyncManager", "Fallo al subir nota '${localNote.title}': ${ex?.message}")
                            // Keep isDirty = true so the failed note will be retried on next sync
                        }
                    }
                }
            }

            // 9. Update sync.json metadata descriptor on server (matching SPA format) only if changes were made
            if (downloadedCount > 0 || uploadedCount > 0) {
                uploadSyncJson(activeDir, config)
            }

            // 10. Clean up welcome note if real notes exist
            val allAfterSync = noteDao.getAllNotes()
            val welcomeNotes = allAfterSync.filter { it.title.startsWith("Bienvenido a wdnotes") || it.tags.contains("tutorial") }
            val otherNotes = allAfterSync.filter { !it.title.startsWith("Bienvenido a wdnotes") && !it.tags.contains("tutorial") }
            if (otherNotes.isNotEmpty() && welcomeNotes.isNotEmpty()) {
                welcomeNotes.forEach { wn ->
                    noteDao.deleteById(wn.id)
                }
            }

            val now = System.currentTimeMillis()
            preferencesManager.updateLastSyncTime(now)

            val totalNotesChanged = downloadedCount + uploadedCount
            val summary = when {
                conflictCount > 0 -> "Sincronizado ($downloadedCount recibidas, $uploadedCount enviadas). ¡Hay $conflictCount conflicto(s) pendiente(s)!"
                totalNotesChanged == 1 -> "Sincronización: 1 nota actualizada ($downloadedCount descargada, $uploadedCount enviada)"
                totalNotesChanged > 1 -> "Sincronización: $totalNotesChanged notas actualizadas ($downloadedCount descargadas, $uploadedCount enviadas)"
                else -> "Sincronización completada: Todo al día"
            }

            com.example.util.AppLogger.i("SyncManager", "Resultado: $summary")
            _syncState.value = SyncState.Success(summary, now)
            Result.success(summary)
        } catch (e: Exception) {
            val friendlyError = mapUserFriendlyError(e, preferencesManager.loadConfig().serverUrl, targetDirectory ?: "")
            com.example.util.AppLogger.e("SyncManager", "Fallo general en sincronización: $friendlyError", e)
            _syncState.value = SyncState.Error(friendlyError)
            Result.failure(Exception(friendlyError, e))
        } finally {
            syncMutex.unlock()
        }
    }

    private fun mapUserFriendlyError(throwable: Throwable?, serverUrl: String, path: String): String {
        val msg = throwable?.message.orEmpty()
        return when {
            throwable is java.net.ConnectException -> "No se pudo conectar a $serverUrl. Verifica la red o que el servidor esté activo."
            throwable is java.net.UnknownHostException -> "No se puede resolver el host del servidor WebDAV. Revisa la URL en Ajustes."
            throwable is java.net.SocketTimeoutException -> "Tiempo de espera agotado al comunicar con el servidor WebDAV."
            msg.contains("401", ignoreCase = true) -> "Error 401: Usuario o contraseña incorrectos en WebDAV."
            msg.contains("403", ignoreCase = true) -> "Error 403: Acceso denegado en el servidor WebDAV."
            msg.contains("404", ignoreCase = true) -> "Error 404: La ruta '$path' no existe en el servidor WebDAV."
            msg.isNotBlank() -> msg
            else -> "Error de red o comunicación con el servidor WebDAV"
        }
    }

    private suspend fun performLocalFolderSync(treeUriString: String): Result<String> {
        val storage = localFolderStorage
        if (storage == null) {
            val err = "Gestor de carpetas locales no disponible"
            _syncState.value = SyncState.Error(err)
            return Result.failure(IllegalStateException(err))
        }

        com.example.util.AppLogger.i("SyncManager", "Sincronizando carpeta local: $treeUriString")
        _syncState.value = SyncState.Syncing("Leyendo carpeta local...")

        val listRes = storage.listFiles(treeUriString)
        if (listRes.isFailure) {
            val errMsg = listRes.exceptionOrNull()?.message ?: "Error al leer carpeta local"
            _syncState.value = SyncState.Error(errMsg)
            return Result.failure(Exception(errMsg, listRes.exceptionOrNull()))
        }

        val diskFiles = (listRes.getOrNull() ?: emptyList())
            .filter { LocalFolderStorage.isSupportedNoteFilename(it.displayName) }

        val pinnedNames = storage.readPinFile(treeUriString).toSet()
        fun checkIsPinned(fileName: String, displayName: String): Boolean {
            val cleanName = fileName.replace(Regex("""\.(html|htm|md|markdown)$""", RegexOption.IGNORE_CASE), "")
                .trim().lowercase()
            val cleanDisplay = displayName.trim().lowercase()
            return pinnedNames.contains(cleanName) || pinnedNames.contains(cleanDisplay)
        }

        val cachedNotes = noteDao.getNotesByNotebook(treeUriString).associateBy { it.id }.toMutableMap()
        for (existing in cachedNotes.values) {
            val shouldBePinned = checkIsPinned(existing.serverPath ?: existing.title, existing.title)
            if (existing.isPinned != shouldBePinned && !existing.isDirty) {
                val updated = existing.copy(isPinned = shouldBePinned)
                noteDao.insertOrUpdate(updated)
                cachedNotes[updated.id] = updated
            }
        }

        var importedCount = 0
        var exportedCount = 0
        var conflictCount = 0
        val matchedIds = mutableSetOf<String>()

        for (file in diskFiles) {
            val parsed = NoteFileCodec.parseFilename(file.displayName)
            val existingLocal = cachedNotes.values.find { local ->
                local.id !in matchedIds && (
                    local.serverPath == file.displayName ||
                        NoteFileCodec.buildFilename(local.title, local.tags, local.colorHex, local.isArchived, local.isTrashed, local.isEncrypted, ".html") == file.displayName ||
                        NoteFileCodec.buildFilename(local.title, local.tags, local.colorHex, local.isArchived, local.isTrashed, local.isEncrypted, ".md") == file.displayName ||
                        local.title.equals(parsed.displayName, ignoreCase = true)
                    )
            }

            if (existingLocal == null) {
                val readRes = storage.readText(file.uri)
                if (readRes.isSuccess) {
                    val rawContent = readRes.getOrThrow()
                    val extracted = NoteFileCodec.extractContentFromRaw(rawContent)
                    val isEnc = parsed.isEncrypted || NoteCrypto.isEncrypted(extracted)
                    val isPinnedNote = checkIsPinned(file.displayName, parsed.displayName)

                    val entity = NoteEntity(
                        id = UUID.randomUUID().toString(),
                        title = parsed.displayName,
                        content = extracted,
                        tags = parsed.tags,
                        colorHex = parsed.colorHex,
                        isPinned = isPinnedNote,
                        isArchived = parsed.isArchived,
                        isTrashed = parsed.isTrashed,
                        isEncrypted = isEnc,
                        encryptedPayload = if (isEnc) extracted else null,
                        etag = file.fingerprint,
                        serverPath = file.displayName,
                        notebookPath = treeUriString,
                        format = parsed.extension,
                        updatedAt = System.currentTimeMillis(),
                        localModifiedAt = file.lastModified.takeIf { it > 0 } ?: System.currentTimeMillis(),
                        serverModifiedAt = file.lastModified,
                        isDirty = false,
                        hasConflict = false,
                        conflictRemoteContent = null,
                        conflictRemoteTitle = null,
                        conflictRemoteModifiedAt = null
                    )
                    noteDao.insertOrUpdate(entity)
                    cachedNotes[entity.id] = entity
                    matchedIds.add(entity.id)
                    importedCount++
                }
            } else {
                matchedIds.add(existingLocal.id)
                val diskFingerprintChanged = existingLocal.etag.orEmpty() != file.fingerprint ||
                    (file.lastModified > 0 && existingLocal.serverModifiedAt > 0 && file.lastModified != existingLocal.serverModifiedAt)
                val localChanged = existingLocal.isDirty

                when {
                    !diskFingerprintChanged && !localChanged -> {
                        // Already up to date
                    }
                    diskFingerprintChanged && !localChanged -> {
                        val readRes = storage.readText(file.uri)
                        if (readRes.isSuccess) {
                            val extracted = NoteFileCodec.extractContentFromRaw(readRes.getOrThrow())
                            val localHash = computeSha256(existingLocal.content.trim())
                            val diskHash = computeSha256(extracted.trim())
                            if (localHash == diskHash &&
                                existingLocal.title == parsed.displayName &&
                                existingLocal.format == parsed.extension
                            ) {
                                val updated = existingLocal.copy(
                                    etag = file.fingerprint,
                                    serverPath = file.displayName,
                                    serverModifiedAt = file.lastModified,
                                    isDirty = false,
                                    hasConflict = false
                                )
                                noteDao.insertOrUpdate(updated)
                                cachedNotes[updated.id] = updated
                            } else {
                                val isEnc = parsed.isEncrypted || NoteCrypto.isEncrypted(extracted)
                                val updated = existingLocal.copy(
                                    title = parsed.displayName,
                                    content = extracted,
                                    tags = parsed.tags,
                                    colorHex = parsed.colorHex,
                                    isArchived = parsed.isArchived,
                                    isTrashed = parsed.isTrashed,
                                    isEncrypted = isEnc,
                                    encryptedPayload = if (isEnc) extracted else null,
                                    etag = file.fingerprint,
                                    serverPath = file.displayName,
                                    format = parsed.extension,
                                    serverModifiedAt = file.lastModified,
                                    localModifiedAt = file.lastModified.takeIf { it > 0 } ?: System.currentTimeMillis(),
                                    isDirty = false,
                                    hasConflict = false
                                )
                                noteDao.insertOrUpdate(updated)
                                cachedNotes[updated.id] = updated
                                importedCount++
                            }
                        }
                    }
                    diskFingerprintChanged && localChanged -> {
                        val readRes = storage.readText(file.uri)
                        if (readRes.isSuccess) {
                            val extracted = NoteFileCodec.extractContentFromRaw(readRes.getOrThrow())
                            val localHash = computeSha256(existingLocal.content.trim())
                            val diskHash = computeSha256(extracted.trim())
                            if (localHash == diskHash && existingLocal.title == parsed.displayName) {
                                val updated = existingLocal.copy(
                                    etag = file.fingerprint,
                                    serverPath = file.displayName,
                                    serverModifiedAt = file.lastModified,
                                    isDirty = false,
                                    hasConflict = false
                                )
                                noteDao.insertOrUpdate(updated)
                                cachedNotes[updated.id] = updated
                            } else {
                                val conflicted = existingLocal.copy(
                                    hasConflict = true,
                                    conflictRemoteContent = extracted,
                                    conflictRemoteTitle = parsed.displayName,
                                    conflictRemoteModifiedAt = file.lastModified,
                                    etag = file.fingerprint,
                                    serverPath = file.displayName
                                )
                                noteDao.insertOrUpdate(conflicted)
                                cachedNotes[conflicted.id] = conflicted
                                conflictCount++
                            }
                        }
                    }
                }
            }
        }

        // Remove cached notes whose files were deleted externally from the local folder
        val diskFileNames = diskFiles.map { it.displayName }.toSet()
        for (localNote in cachedNotes.values) {
            if (localNote.id !in matchedIds) {
                if (localNote.title.startsWith("Bienvenido a wdnotes") || localNote.tags.contains("tutorial")) {
                    continue
                }
                if (!localNote.isDirty && !localNote.serverPath.isNullOrBlank() && localNote.serverPath !in diskFileNames) {
                    noteDao.deleteById(localNote.id)
                }
            }
        }

        // Write dirty notes in Room back to the local folder
        val latestCached = noteDao.getNotesByNotebook(treeUriString)
        for (localNote in latestCached) {
            if (localNote.isDirty && !localNote.hasConflict) {
                if (localNote.title.startsWith("Bienvenido a wdnotes") || localNote.tags.contains("tutorial")) {
                    continue
                }
                val extSuffix = if (localNote.format.equals("md", ignoreCase = true)) ".md" else ".html"
                val fileName = NoteFileCodec.buildFilename(
                    displayName = localNote.title,
                    tags = localNote.tags,
                    colorHex = localNote.colorHex,
                    isArchived = localNote.isArchived,
                    isTrashed = localNote.isTrashed,
                    isEncrypted = localNote.isEncrypted,
                    extension = extSuffix
                )
                val payload = serializeNotePayload(localNote)
                val writeRes = storage.writeNoteFile(treeUriString, fileName, payload, localNote.serverPath)
                if (writeRes.isSuccess) {
                    val entry = writeRes.getOrThrow()
                    noteDao.insertOrUpdate(
                        localNote.copy(
                            etag = entry.fingerprint,
                            serverPath = entry.displayName,
                            serverModifiedAt = entry.lastModified,
                            isDirty = false
                        )
                    )
                    exportedCount++
                }
            }
        }

        // Clean up welcome note if real notes exist
        val allAfterSync = noteDao.getAllNotes()
        val welcomeNotes = allAfterSync.filter { it.title.startsWith("Bienvenido a wdnotes") || it.tags.contains("tutorial") }
        val otherNotes = allAfterSync.filter { !it.title.startsWith("Bienvenido a wdnotes") && !it.tags.contains("tutorial") }
        if (otherNotes.isNotEmpty() && welcomeNotes.isNotEmpty()) {
            welcomeNotes.forEach { noteDao.deleteById(it.id) }
        }

        val now = System.currentTimeMillis()
        preferencesManager.updateLastSyncTime(now)
        val totalChanged = importedCount + exportedCount
        val summary = when {
            conflictCount > 0 -> "Carpeta local actualizada ($importedCount leídas, $exportedCount guardadas). ¡Hay $conflictCount conflicto(s)!"
            totalChanged == 1 -> "Carpeta local actualizada (1 nota sincronizada)"
            totalChanged > 1 -> "Carpeta local actualizada ($totalChanged notas sincronizadas)"
            else -> "Carpeta local al día"
        }
        _syncState.value = SyncState.Success(summary, now)
        return Result.success(summary)
    }

    suspend fun resolveConflict(noteId: String, choice: ConflictChoice): Result<Unit> = withContext(Dispatchers.IO) {
        val noteEntity = noteDao.getNoteById(noteId)
            ?: return@withContext Result.failure(IllegalArgumentException("Nota no encontrada"))

        val config = preferencesManager.loadConfig()

        when (choice) {
            ConflictChoice.KEEP_LOCAL -> {
                val resolved = noteEntity.copy(
                    hasConflict = false,
                    conflictRemoteContent = null,
                    conflictRemoteTitle = null,
                    conflictRemoteModifiedAt = null,
                    isDirty = true,
                    localModifiedAt = System.currentTimeMillis()
                )
                noteDao.insertOrUpdate(resolved)

                if (LocalFolderStorage.isLocalPath(resolved.notebookPath)) {
                    val extSuffix = if (resolved.format.equals("md", ignoreCase = true)) ".md" else ".html"
                    val targetFileName = NoteFileCodec.buildFilename(
                        displayName = resolved.title,
                        tags = resolved.tags,
                        colorHex = resolved.colorHex,
                        isArchived = resolved.isArchived,
                        isTrashed = resolved.isTrashed,
                        isEncrypted = resolved.isEncrypted,
                        extension = extSuffix
                    )
                    val payload = serializeNotePayload(resolved)
                    val writeRes = localFolderStorage?.writeNoteFile(
                        resolved.notebookPath,
                        targetFileName,
                        payload,
                        resolved.serverPath
                    )
                    if (writeRes?.isSuccess == true) {
                        val entry = writeRes.getOrThrow()
                        noteDao.insertOrUpdate(
                            resolved.copy(
                                etag = entry.fingerprint,
                                serverPath = entry.displayName,
                                serverModifiedAt = entry.lastModified,
                                isDirty = false
                            )
                        )
                    }
                } else if (config.serverUrl.isNotBlank()) {
                    val extSuffix = if (resolved.format.equals("md", ignoreCase = true)) ".md" else ".html"
                    val remoteFileName = NoteFileCodec.buildFilename(
                        displayName = resolved.title,
                        tags = resolved.tags,
                        colorHex = resolved.colorHex,
                        isArchived = resolved.isArchived,
                        isTrashed = resolved.isTrashed,
                        isEncrypted = resolved.isEncrypted,
                        extension = extSuffix
                    )
                    val contentToUpload = serializeNotePayload(resolved)
                    val uploadRes = webDavClient.uploadFile(resolved.notebookPath, remoteFileName, contentToUpload, null, config)
                    if (uploadRes.isSuccess) {
                        noteDao.insertOrUpdate(resolved.copy(etag = uploadRes.getOrThrow(), serverPath = remoteFileName, isDirty = false))
                    }
                }
            }

            ConflictChoice.KEEP_REMOTE -> {
                val remoteContent = noteEntity.conflictRemoteContent ?: noteEntity.content
                val remoteTitle = noteEntity.conflictRemoteTitle ?: noteEntity.title
                val isEnc = NoteCrypto.isEncrypted(remoteContent)
                val remoteFormat = if (
                    noteEntity.serverPath?.endsWith(".md", ignoreCase = true) == true ||
                    noteEntity.serverPath?.endsWith(".markdown", ignoreCase = true) == true
                ) "md" else noteEntity.format
                val resolved = noteEntity.copy(
                    title = remoteTitle,
                    content = remoteContent,
                    format = remoteFormat,
                    hasConflict = false,
                    conflictRemoteContent = null,
                    conflictRemoteTitle = null,
                    conflictRemoteModifiedAt = null,
                    isDirty = false,
                    isEncrypted = isEnc,
                    encryptedPayload = if (isEnc) remoteContent else null,
                    localModifiedAt = noteEntity.conflictRemoteModifiedAt ?: System.currentTimeMillis(),
                    serverModifiedAt = noteEntity.conflictRemoteModifiedAt ?: System.currentTimeMillis()
                )
                noteDao.insertOrUpdate(resolved)
            }

            ConflictChoice.MERGE_BOTH -> {
                val remoteContent = noteEntity.conflictRemoteContent ?: ""
                val merged = if (noteEntity.format.equals("md", ignoreCase = true)) {
                    val remoteMd = if (HtmlMarkdownConverter.isHtml(remoteContent)) {
                        HtmlMarkdownConverter.htmlToMarkdown(remoteContent)
                    } else remoteContent
                    noteEntity.content + "\n\n---\n### 🌐 Versión del servidor:\n\n" + remoteMd
                } else {
                    noteEntity.content + "\n\n<hr><h3>🌐 Versión del servidor:</h3>\n\n" + remoteContent
                }
                val resolved = noteEntity.copy(
                    content = merged,
                    hasConflict = false,
                    conflictRemoteContent = null,
                    conflictRemoteTitle = null,
                    conflictRemoteModifiedAt = null,
                    isDirty = true,
                    localModifiedAt = System.currentTimeMillis()
                )
                noteDao.insertOrUpdate(resolved)
            }
        }
        Result.success(Unit)
    }

    suspend fun updatePinnedNotesOnServer(notebookPath: String, pinnedNames: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (LocalFolderStorage.isLocalPath(notebookPath)) {
                return@withContext localFolderStorage?.writePinFile(notebookPath, pinnedNames) ?: Result.success(Unit)
            }
            val config = preferencesManager.loadConfig()
            if (config.serverUrl.isBlank()) return@withContext Result.success(Unit)
            val text = pinnedNames.joinToString("\n")
            val res = webDavClient.uploadFile(notebookPath, "pin.txt", text, null, config)
            if (res.isSuccess) Result.success(Unit) else Result.failure(res.exceptionOrNull() ?: Exception("Error"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Uploads all dirty notes across all notebooks when connectivity is restored.
     */
    suspend fun syncAllDirtyNotes(): Result<Int> = withContext(Dispatchers.IO) {
        val dirtyNotes = noteDao.getDirtyNotes()
        if (dirtyNotes.isEmpty()) return@withContext Result.success(0)
        val config = preferencesManager.loadConfig()

        val notebooksWithDirty = dirtyNotes.map { it.notebookPath.ifBlank { config.activeNotebookPath } }.distinct()
        var syncedNotebooks = 0
        for (nb in notebooksWithDirty) {
            if (LocalFolderStorage.isLocalPath(nb) || config.serverUrl.isNotBlank()) {
                val res = performSync(nb)
                if (res.isSuccess) syncedNotebooks++
            }
        }
        Result.success(syncedNotebooks)
    }

    /**
     * Uploads a single note immediately to the WebDAV server or writes to a local folder after saving locally.
     */
    suspend fun uploadNote(noteEntity: NoteEntity): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val config = preferencesManager.loadConfig()
            if (noteEntity.title.startsWith("Bienvenido a wdnotes") || noteEntity.tags.contains("tutorial")) {
                return@withContext Result.success(Unit)
            }
            val activeDir = noteEntity.notebookPath.ifBlank { config.activeNotebookPath }
            val extSuffix = if (noteEntity.format.equals("md", ignoreCase = true)) ".md" else ".html"
            val remoteFileName = NoteFileCodec.buildFilename(
                displayName = noteEntity.title,
                tags = noteEntity.tags,
                colorHex = noteEntity.colorHex,
                isArchived = noteEntity.isArchived,
                isTrashed = noteEntity.isTrashed,
                isEncrypted = noteEntity.isEncrypted,
                extension = extSuffix
            )
            val contentToUpload = serializeNotePayload(noteEntity)

            if (LocalFolderStorage.isLocalPath(activeDir)) {
                val storage = localFolderStorage
                    ?: return@withContext Result.failure(IllegalStateException("Gestor de carpetas locales no disponible"))
                val writeRes = storage.writeNoteFile(
                    treeUriString = activeDir,
                    targetFileName = remoteFileName,
                    content = contentToUpload,
                    previousFileName = noteEntity.serverPath
                )
                return@withContext if (writeRes.isSuccess) {
                    val entry = writeRes.getOrThrow()
                    noteDao.insertOrUpdate(
                        noteEntity.copy(
                            etag = entry.fingerprint,
                            serverPath = entry.displayName,
                            serverModifiedAt = entry.lastModified,
                            isDirty = false
                        )
                    )
                    Result.success(Unit)
                } else {
                    Result.failure(writeRes.exceptionOrNull() ?: Exception("Error al guardar en carpeta local"))
                }
            }

            if (config.serverUrl.isBlank()) {
                return@withContext Result.success(Unit)
            }

            val isPathChanging = !noteEntity.serverPath.isNullOrBlank() && noteEntity.serverPath != remoteFileName
            val uploadRes = webDavClient.uploadFile(
                dirPath = activeDir,
                fileName = remoteFileName,
                content = contentToUpload,
                ifMatchEtag = if (isPathChanging) null else noteEntity.etag,
                config = config
            )

            if (uploadRes.isSuccess) {
                val newEtag = uploadRes.getOrThrow()

                // If renamed or converted format, clean up old file on server
                if (!noteEntity.serverPath.isNullOrBlank() && noteEntity.serverPath != remoteFileName) {
                    try {
                        webDavClient.deleteFile(activeDir, noteEntity.serverPath, config)
                    } catch (_: Exception) {}
                }

                val updated = noteEntity.copy(
                    etag = newEtag.ifBlank { noteEntity.etag },
                    serverPath = remoteFileName,
                    serverModifiedAt = System.currentTimeMillis(),
                    isDirty = false
                )
                noteDao.insertOrUpdate(updated)
                Result.success(Unit)
            } else {
                val ex = uploadRes.exceptionOrNull()
                if (ex is PreconditionFailedException) {
                    val conflictDownload = webDavClient.downloadFile(remoteFileName, config)
                    val (remoteContent, remoteEtag) = conflictDownload.getOrElse { Pair(noteEntity.content, "") }
                    val conflicted = noteEntity.copy(
                        hasConflict = true,
                        conflictRemoteContent = remoteContent,
                        conflictRemoteTitle = noteEntity.title,
                        conflictRemoteModifiedAt = System.currentTimeMillis(),
                        etag = remoteEtag
                    )
                    noteDao.insertOrUpdate(conflicted)
                }
                Result.failure(ex ?: Exception("Fallo al subir nota"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Moves a note file on WebDAV to another notebook, updating Room, pin.txt and sync.json.
     */
    suspend fun moveNoteOnServer(noteEntity: NoteEntity, targetNotebookPath: String): Result<NoteEntity> = withContext(Dispatchers.IO) {
        val config = preferencesManager.loadConfig()
        val sourceNotebookPath = noteEntity.notebookPath.ifBlank { config.activeNotebookPath }
        if (sourceNotebookPath == targetNotebookPath) {
            return@withContext Result.success(noteEntity)
        }
        val extSuffix = if (noteEntity.format.equals("md", ignoreCase = true)) ".md" else ".html"
        val currentFileName = noteEntity.serverPath ?: NoteFileCodec.buildFilename(
            displayName = noteEntity.title,
            tags = noteEntity.tags,
            colorHex = noteEntity.colorHex,
            isArchived = noteEntity.isArchived,
            isTrashed = noteEntity.isTrashed,
            isEncrypted = noteEntity.isEncrypted,
            extension = extSuffix
        )

        val now = System.currentTimeMillis()
        val isSourceLocal = LocalFolderStorage.isLocalPath(sourceNotebookPath)
        val isTargetLocal = LocalFolderStorage.isLocalPath(targetNotebookPath)
        val payload = serializeNotePayload(noteEntity)

        if (isSourceLocal || isTargetLocal) {
            val storage = localFolderStorage
                ?: return@withContext Result.failure(IllegalStateException("Gestor de carpetas locales no disponible"))

            var resultingEtag = noteEntity.etag
            var resultingServerPath = currentFileName
            var resultingServerMod = now
            var resultingDirty = false

            if (isTargetLocal) {
                val writeRes = storage.writeNoteFile(targetNotebookPath, currentFileName, payload, null)
                if (writeRes.isFailure) {
                    return@withContext Result.failure(writeRes.exceptionOrNull() ?: Exception("Error al mover a carpeta local"))
                }
                val entry = writeRes.getOrThrow()
                resultingEtag = entry.fingerprint
                resultingServerPath = entry.displayName
                resultingServerMod = entry.lastModified
            } else {
                if (config.serverUrl.isNotBlank()) {
                    val uploadRes = webDavClient.uploadFile(targetNotebookPath, currentFileName, payload, null, config)
                    if (uploadRes.isFailure) {
                        return@withContext Result.failure(uploadRes.exceptionOrNull() ?: Exception("Error al subir al cuaderno destino"))
                    }
                    resultingEtag = uploadRes.getOrThrow().ifBlank { noteEntity.etag }
                } else {
                    resultingDirty = true
                }
            }

            if (isSourceLocal) {
                storage.deleteFile(sourceNotebookPath, currentFileName)
            } else if (config.serverUrl.isNotBlank()) {
                try {
                    webDavClient.deleteFile(sourceNotebookPath, currentFileName, config)
                } catch (_: Exception) {}
            }

            val movedEntity = noteEntity.copy(
                notebookPath = targetNotebookPath,
                serverPath = resultingServerPath,
                etag = resultingEtag,
                isPinned = false,
                isDirty = resultingDirty,
                localModifiedAt = now,
                updatedAt = now,
                serverModifiedAt = resultingServerMod
            )
            noteDao.insertOrUpdate(movedEntity)

            if (noteEntity.isPinned) {
                val remainingPinned = noteDao.getNotesByNotebook(sourceNotebookPath)
                    .filter { it.isPinned && it.id != noteEntity.id }
                    .map { it.title }
                updatePinnedNotesOnServer(sourceNotebookPath, remainingPinned)
            }
            if (!isSourceLocal) uploadSyncJson(sourceNotebookPath, config)
            if (!isTargetLocal) uploadSyncJson(targetNotebookPath, config)

            return@withContext Result.success(movedEntity)
        }

        if (config.serverUrl.isBlank()) {
            val movedLocal = noteEntity.copy(
                notebookPath = targetNotebookPath,
                isPinned = false,
                isDirty = true,
                localModifiedAt = now,
                updatedAt = now
            )
            noteDao.insertOrUpdate(movedLocal)
            return@withContext Result.success(movedLocal)
        }

        val moveRes = webDavClient.moveFile(
            sourceDirPath = sourceNotebookPath,
            sourceFileName = currentFileName,
            targetDirPath = targetNotebookPath,
            targetFileName = currentFileName,
            overwrite = false,
            config = config,
            fallbackContent = payload
        )
        if (moveRes.isFailure) {
            return@withContext Result.failure(moveRes.exceptionOrNull() ?: Exception("Error al mover la nota"))
        }

        val newEtag = moveRes.getOrNull().orEmpty().ifBlank { noteEntity.etag }
        val movedEntity = noteEntity.copy(
            notebookPath = targetNotebookPath,
            serverPath = currentFileName,
            etag = newEtag,
            isPinned = false,
            isDirty = false,
            localModifiedAt = now,
            updatedAt = now,
            serverModifiedAt = now
        )
        noteDao.insertOrUpdate(movedEntity)

        if (noteEntity.isPinned) {
            val remainingPinned = noteDao.getNotesByNotebook(sourceNotebookPath)
                .filter { it.isPinned && it.id != noteEntity.id }
                .map { it.title }
            updatePinnedNotesOnServer(sourceNotebookPath, remainingPinned)
        }

        uploadSyncJson(sourceNotebookPath, config)
        uploadSyncJson(targetNotebookPath, config)

        Result.success(movedEntity)
    }

    /**
     * Deletes a remote note file (or local folder file) and updates sync.json.
     */
    suspend fun deleteRemoteNote(noteEntity: NoteEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val config = preferencesManager.loadConfig()
        val notebookDir = noteEntity.notebookPath.ifBlank { config.activeNotebookPath }
        val extSuffix = if (noteEntity.format.equals("md", ignoreCase = true)) ".md" else ".html"
        val fileName = noteEntity.serverPath ?: NoteFileCodec.buildFilename(
            displayName = noteEntity.title,
            tags = noteEntity.tags,
            colorHex = noteEntity.colorHex,
            isArchived = noteEntity.isArchived,
            isTrashed = noteEntity.isTrashed,
            isEncrypted = noteEntity.isEncrypted,
            extension = extSuffix
        )
        if (LocalFolderStorage.isLocalPath(notebookDir)) {
            return@withContext localFolderStorage?.deleteFile(notebookDir, fileName) ?: Result.success(Unit)
        }
        if (config.serverUrl.isBlank()) return@withContext Result.success(Unit)
        val res = webDavClient.deleteFile(notebookDir, fileName, config)
        if (res.isSuccess && !notebookDir.endsWith("/.template/")) {
            uploadSyncJson(notebookDir, config)
        }
        res
    }

    /**
     * Fetches template notes from `<notebookPath>/.template/`.
     */
    suspend fun fetchTemplateNotes(notebookPath: String): Result<List<Note>> = withContext(Dispatchers.IO) {
        if (LocalFolderStorage.isLocalPath(notebookPath)) {
            return@withContext Result.success(emptyList())
        }
        val config = preferencesManager.loadConfig()
        if (config.serverUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Servidor WebDAV no configurado"))
        }
        val baseDir = if (notebookPath.endsWith("/")) notebookPath else "$notebookPath/"
        val templateDir = "${baseDir}.template/"
        val listRes = webDavClient.listFiles(templateDir, config)
        if (listRes.isFailure) {
            return@withContext Result.failure(listRes.exceptionOrNull() ?: Exception("No se pudieron cargar las plantillas"))
        }
        val files = (listRes.getOrNull() ?: emptyList()).filter {
            it.name.endsWith(".html", ignoreCase = true) || it.name.endsWith(".md", ignoreCase = true)
        }
        val templates = mutableListOf<Note>()
        for (file in files) {
            val parsed = NoteFileCodec.parseFilename(file.name)
            val dl = webDavClient.downloadFile(file.href, config)
            if (dl.isSuccess) {
                val (raw, etag) = dl.getOrThrow()
                val extracted = NoteFileCodec.extractContentFromRaw(raw)
                val isEnc = parsed.isEncrypted || NoteCrypto.isEncrypted(extracted)
                templates.add(
                    Note(
                        id = "template:${templateDir}${file.name}",
                        title = parsed.displayName,
                        content = extracted,
                        tags = parsed.tags,
                        colorHex = parsed.colorHex,
                        isPinned = false,
                        isArchived = false,
                        isTrashed = false,
                        isEncrypted = isEnc,
                        encryptedPayload = if (isEnc) extracted else null,
                        etag = etag.ifBlank { file.etag },
                        serverPath = file.name,
                        notebookPath = templateDir,
                        format = parsed.extension,
                        updatedAt = file.lastModified,
                        localModifiedAt = file.lastModified,
                        serverModifiedAt = file.lastModified,
                        isDirty = false
                    )
                )
            }
        }
        Result.success(templates)
    }

    suspend fun uploadSyncJson(notebookPath: String, config: WebDavConfig = preferencesManager.loadConfig()) {
        if (LocalFolderStorage.isLocalPath(notebookPath) || config.serverUrl.isBlank() || notebookPath.endsWith("/.template/")) return
        try {
            val currentNotes = noteDao.getNotesByNotebook(notebookPath)
            val syncArray = JSONArray()
            val isoFormat = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            currentNotes.forEach { n ->
                val fmt = if (n.format.equals("md", ignoreCase = true)) "md" else "html"
                val fn = NoteFileCodec.buildFilename(
                    displayName = n.title,
                    tags = n.tags,
                    colorHex = n.colorHex,
                    isArchived = n.isArchived,
                    isTrashed = n.isTrashed,
                    isEncrypted = n.isEncrypted,
                    extension = ".$fmt"
                )
                val obj = JSONObject()
                obj.put("name", fn.replace(Regex("""\.(html|md)$""", RegexOption.IGNORE_CASE), ""))
                obj.put("fullName", fn)
                obj.put("ext", fmt)
                obj.put("path", n.serverPath ?: fn)
                obj.put("date", isoFormat.format(Date(n.localModifiedAt)))
                obj.put("etag", n.etag ?: "")
                obj.put("isEncrypted", n.isEncrypted)
                syncArray.put(obj)
            }
            webDavClient.uploadFile(notebookPath, "sync.json", syncArray.toString(), null, config)
        } catch (_: Exception) {}
    }

    fun serializeNotePayload(noteEntity: NoteEntity): String {
        val fmt = if (noteEntity.format.equals("md", ignoreCase = true)) "md" else "html"
        if (noteEntity.isEncrypted && noteEntity.encryptedPayload != null) {
            val cipher = noteEntity.encryptedPayload
            return if (fmt == "md") {
                cipher
            } else {
                """<!DOCTYPE html><html lang="es"><head><meta charset="UTF-8"><title>${noteEntity.title}</title></head><body><div id="encrypted-note-payload" data-enc="$cipher"><!-- $cipher --></div></body></html>"""
            }
        }
        return if (fmt == "md") {
            if (HtmlMarkdownConverter.isHtml(noteEntity.content)) {
                HtmlMarkdownConverter.htmlToMarkdown(noteEntity.content)
            } else {
                noteEntity.content
            }
        } else {
            if (HtmlMarkdownConverter.isHtmlEnvelope(noteEntity.content)) {
                noteEntity.content
            } else {
                val body = if (HtmlMarkdownConverter.isHtml(noteEntity.content)) {
                    noteEntity.content
                } else {
                    HtmlMarkdownConverter.markdownToHtml(noteEntity.content, noteEntity.title)
                }
                HtmlMarkdownConverter.wrapInHtmlDocument(body, noteEntity.title)
            }
        }
    }
}
