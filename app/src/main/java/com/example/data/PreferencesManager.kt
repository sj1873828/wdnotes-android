package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.Notebook
import com.example.model.RecursiveSearchHistoryEntry
import com.example.model.WebDavConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("wdnotes_prefs", Context.MODE_PRIVATE)

    private val _configFlow = MutableStateFlow(loadConfig())
    val configFlow: StateFlow<WebDavConfig> = _configFlow.asStateFlow()

    private val _isDarkThemeFlow = MutableStateFlow(prefs.getBoolean(KEY_DARK_THEME, true))
    val isDarkThemeFlow: StateFlow<Boolean> = _isDarkThemeFlow.asStateFlow()

    private val _isLoggingEnabledFlow = MutableStateFlow(prefs.getBoolean(KEY_DIAGNOSTIC_LOGGING, false))
    val isLoggingEnabledFlow: StateFlow<Boolean> = _isLoggingEnabledFlow.asStateFlow()

    private val _searchHistoryFlow = MutableStateFlow(loadSearchHistory())
    val searchHistoryFlow: StateFlow<List<RecursiveSearchHistoryEntry>> = _searchHistoryFlow.asStateFlow()

    fun loadConfig(): WebDavConfig {
        val serverUrl = prefs.getString(KEY_SERVER_URL, null)?.ifBlank { "http://192.168.1.116/dav/apps/wdkeep/" }
            ?: "http://192.168.1.116/dav/apps/wdkeep/"
        val username = prefs.getString(KEY_USERNAME, "") ?: ""
        val password = prefs.getString(KEY_PASSWORD, "") ?: ""
        val activePath = prefs.getString(KEY_ACTIVE_PATH, "/dav/Notas/html/notas/") ?: "/dav/Notas/html/notas/"
        val autoSyncOpen = prefs.getBoolean(KEY_AUTO_SYNC_OPEN, true)
        val autoRefresh10s = prefs.getBoolean(KEY_AUTO_REFRESH_10S, false)
        val lastSync = prefs.getLong(KEY_LAST_SYNC_TIME, 0L)
        val savedFmt = prefs.getString(KEY_DEFAULT_NOTE_FORMAT, "md") ?: "md"
        val defaultNoteFormat = if (savedFmt.equals("html", ignoreCase = true)) "html" else "md"

        val notebooks = loadNotebooks()
        val localFolders = loadLocalFolders()

        return WebDavConfig(
            serverUrl = serverUrl,
            username = username,
            password = password,
            activeNotebookPath = activePath,
            notebooks = notebooks,
            localFolders = localFolders,
            autoSyncOnOpen = autoSyncOpen,
            autoRefresh10s = autoRefresh10s,
            lastSyncTime = lastSync,
            defaultNoteFormat = defaultNoteFormat
        )
    }

    fun saveConfig(config: WebDavConfig) {
        val normalizedFormat = if (config.defaultNoteFormat.equals("html", ignoreCase = true)) "html" else "md"
        prefs.edit()
            .putString(KEY_SERVER_URL, config.serverUrl)
            .putString(KEY_USERNAME, config.username)
            .putString(KEY_PASSWORD, config.password)
            .putString(KEY_ACTIVE_PATH, config.activeNotebookPath)
            .putBoolean(KEY_AUTO_SYNC_OPEN, config.autoSyncOnOpen)
            .putBoolean(KEY_AUTO_REFRESH_10S, config.autoRefresh10s)
            .putLong(KEY_LAST_SYNC_TIME, config.lastSyncTime)
            .putString(KEY_DEFAULT_NOTE_FORMAT, normalizedFormat)
            .putString(KEY_NOTEBOOKS_JSON, serializeNotebooks(config.notebooks))
            .putString(KEY_LOCAL_FOLDERS_JSON, serializeNotebooks(config.localFolders))
            .apply()
        _configFlow.value = config.copy(defaultNoteFormat = normalizedFormat)
    }

    fun setActiveNotebook(path: String) {
        val current = _configFlow.value
        val updated = current.copy(activeNotebookPath = path)
        prefs.edit().putString(KEY_ACTIVE_PATH, path).apply()
        _configFlow.value = updated
    }

    fun setAutoRefresh10s(enabled: Boolean) {
        val current = _configFlow.value
        val updated = current.copy(autoRefresh10s = enabled)
        prefs.edit().putBoolean(KEY_AUTO_REFRESH_10S, enabled).apply()
        _configFlow.value = updated
    }

    fun setDefaultNoteFormat(format: String) {
        val normalized = if (format.equals("html", ignoreCase = true)) "html" else "md"
        val current = _configFlow.value
        val updated = current.copy(defaultNoteFormat = normalized)
        prefs.edit().putString(KEY_DEFAULT_NOTE_FORMAT, normalized).apply()
        _configFlow.value = updated
    }

    fun updateNotebooks(notebooks: List<Notebook>) {
        val current = _configFlow.value
        val remoteOnly = notebooks.filterNot { it.isLocalFolder }
        val updated = current.copy(notebooks = remoteOnly)
        prefs.edit().putString(KEY_NOTEBOOKS_JSON, serializeNotebooks(remoteOnly)).apply()
        _configFlow.value = updated
    }

    fun addLocalFolder(folder: Notebook) {
        val normalized = folder.copy(isLocal = true)
        val current = _configFlow.value
        val updatedList = (current.localFolders.filterNot { it.path == normalized.path } + normalized)
        prefs.edit().putString(KEY_LOCAL_FOLDERS_JSON, serializeNotebooks(updatedList)).apply()
        _configFlow.value = current.copy(localFolders = updatedList)
    }

    fun removeLocalFolder(folderPath: String) {
        val current = _configFlow.value
        val updatedList = current.localFolders.filterNot { it.path == folderPath }
        val nextActive = if (current.activeNotebookPath == folderPath) {
            current.notebooks.firstOrNull()?.path
                ?: updatedList.firstOrNull()?.path
                ?: "/dav/Notas/html/notas/"
        } else {
            current.activeNotebookPath
        }
        prefs.edit()
            .putString(KEY_LOCAL_FOLDERS_JSON, serializeNotebooks(updatedList))
            .putString(KEY_ACTIVE_PATH, nextActive)
            .apply()
        _configFlow.value = current.copy(
            localFolders = updatedList,
            activeNotebookPath = nextActive
        )
    }

    fun updateLastSyncTime(time: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_TIME, time).apply()
        _configFlow.value = _configFlow.value.copy(lastSyncTime = time)
    }

    fun setDarkTheme(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, enabled).apply()
        _isDarkThemeFlow.value = enabled
    }

    fun isLoggingEnabled(): Boolean = _isLoggingEnabledFlow.value

    fun setLoggingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DIAGNOSTIC_LOGGING, enabled).apply()
        _isLoggingEnabledFlow.value = enabled
        if (enabled) {
            com.example.util.AppLogger.onLoggingEnabled()
        }
    }

    private fun serializeNotebooks(notebooks: List<Notebook>): String {
        val array = JSONArray()
        notebooks.forEach { nb ->
            val obj = JSONObject()
            obj.put("name", nb.name)
            obj.put("path", nb.path)
            obj.put("autoSync", nb.autoSync)
            val excludesArray = JSONArray()
            nb.excludes.forEach { excludesArray.put(it) }
            obj.put("excludes", excludesArray)
            array.put(obj)
        }
        return array.toString()
    }

    private fun loadNotebooks(): List<Notebook> {
        val json = prefs.getString(KEY_NOTEBOOKS_JSON, null)
        if (json.isNullOrBlank()) {
            return listOf(
                Notebook("Notas", "/dav/Notas/html/notas/"),
                Notebook("Trabajo", "/dav/Trabajo/html/notas/"),
                Notebook("Personal", "/dav/Personal/html/notas/")
            )
        }
        val list = mutableListOf<Notebook>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val name = obj.getString("name")
                val path = obj.getString("path")
                val autoSync = obj.optBoolean("autoSync", false)
                val excludes = mutableListOf<String>()
                val exArray = obj.optJSONArray("excludes")
                if (exArray != null) {
                    for (j in 0 until exArray.length()) {
                        excludes.add(exArray.getString(j))
                    }
                }
                list.add(Notebook(name, path, autoSync, excludes))
            }
        } catch (_: Exception) {
            return listOf(
                Notebook("Notas", "/dav/Notas/html/notas/"),
                Notebook("Trabajo", "/dav/Trabajo/html/notas/"),
                Notebook("Personal", "/dav/Personal/html/notas/")
            )
        }
        return if (list.isEmpty()) listOf(Notebook("Notas", "/dav/Notas/html/notas/")) else list
    }

    private fun loadLocalFolders(): List<Notebook> {
        val json = prefs.getString(KEY_LOCAL_FOLDERS_JSON, null) ?: return emptyList()
        val list = mutableListOf<Notebook>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val name = obj.getString("name")
                val path = obj.getString("path")
                val autoSync = obj.optBoolean("autoSync", false)
                list.add(Notebook(name = name, path = path, autoSync = autoSync, isLocal = true))
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return list
    }

    fun addSearchHistory(entry: RecursiveSearchHistoryEntry) {
        val current = _searchHistoryFlow.value.filter { it.query != entry.query }.toMutableList()
        current.add(0, entry)
        val trimmed = current.take(20)
        _searchHistoryFlow.value = trimmed
        saveSearchHistory(trimmed)
    }

    fun removeSearchHistory(query: String) {
        val current = _searchHistoryFlow.value.filter { it.query != query }
        _searchHistoryFlow.value = current
        saveSearchHistory(current)
    }

    private fun saveSearchHistory(history: List<RecursiveSearchHistoryEntry>) {
        val array = JSONArray()
        history.forEach { item ->
            val obj = JSONObject()
            obj.put("query", item.query)
            obj.put("scope", item.scope)
            obj.put("timestamp", item.timestamp)
            obj.put("resultCount", item.resultCount)
            array.put(obj)
        }
        prefs.edit().putString(KEY_SEARCH_HISTORY, array.toString()).apply()
    }

    private fun loadSearchHistory(): List<RecursiveSearchHistoryEntry> {
        val json = prefs.getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        val list = mutableListOf<RecursiveSearchHistoryEntry>()
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    RecursiveSearchHistoryEntry(
                        query = obj.getString("query"),
                        scope = obj.optString("scope", "current"),
                        timestamp = obj.optLong("timestamp", 0L),
                        resultCount = obj.optInt("resultCount", 0)
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun exportParametersJson(): String {
        val config = loadConfig()
        val root = JSONObject()
        root.put("app", "wdnotes")
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val params = JSONObject()
        params.put("serverUrl", config.serverUrl)
        params.put("username", config.username)
        params.put("password", config.password)
        params.put("activeNotebookPath", config.activeNotebookPath)
        params.put("autoSyncOnOpen", config.autoSyncOnOpen)
        params.put("autoRefresh10s", config.autoRefresh10s)
        params.put("lastSyncTime", config.lastSyncTime)
        params.put("defaultNoteFormat", config.defaultNoteFormat)
        params.put("isDarkTheme", _isDarkThemeFlow.value)

        val nbArray = JSONArray()
        config.notebooks.forEach { nb ->
            val nbObj = JSONObject()
            nbObj.put("name", nb.name)
            nbObj.put("path", nb.path)
            nbObj.put("autoSync", nb.autoSync)
            val exArray = JSONArray()
            nb.excludes.forEach { exArray.put(it) }
            nbObj.put("excludes", exArray)
            nbArray.put(nbObj)
        }
        params.put("notebooks", nbArray)

        val localArray = JSONArray()
        config.localFolders.forEach { lf ->
            val obj = JSONObject()
            obj.put("name", lf.name)
            obj.put("path", lf.path)
            obj.put("autoSync", lf.autoSync)
            localArray.put(obj)
        }
        params.put("localFolders", localArray)

        val histArray = JSONArray()
        _searchHistoryFlow.value.forEach { h ->
            val hObj = JSONObject()
            hObj.put("query", h.query)
            hObj.put("scope", h.scope)
            hObj.put("timestamp", h.timestamp)
            hObj.put("resultCount", h.resultCount)
            histArray.put(hObj)
        }
        params.put("searchHistory", histArray)
        params.put("diagnosticLoggingEnabled", _isLoggingEnabledFlow.value)

        root.put("parameters", params)
        return root.toString(2)
    }

    fun importParametersJson(jsonString: String): Result<String> {
        return try {
            val trimmed = jsonString.trim()
            if (trimmed.isEmpty()) {
                return Result.failure(IllegalArgumentException("El contenido JSON no puede estar vacío."))
            }

            val root = JSONObject(trimmed)
            val params = if (root.has("parameters") && !root.isNull("parameters")) {
                root.getJSONObject("parameters")
            } else {
                root
            }

            val knownKeys = listOf(
                "serverUrl", "username", "password", "activeNotebookPath",
                "autoSyncOnOpen", "autoRefresh10s", "lastSyncTime", "defaultNoteFormat",
                "isDarkTheme", "notebooks", "localFolders", "searchHistory", "diagnosticLoggingEnabled"
            )

            val hasRecognizedKeys = knownKeys.any { params.has(it) }
            if (!hasRecognizedKeys) {
                return Result.failure(IllegalArgumentException("El JSON no contiene parámetros válidos o compatibles con la aplicación."))
            }

            val currentConfig = loadConfig()
            var newServerUrl = currentConfig.serverUrl
            var newUsername = currentConfig.username
            var newPassword = currentConfig.password
            var newActivePath = currentConfig.activeNotebookPath
            var newAutoSyncOpen = currentConfig.autoSyncOnOpen
            var newAutoRefresh10s = currentConfig.autoRefresh10s
            var newLastSyncTime = currentConfig.lastSyncTime
            var newDefaultNoteFormat = currentConfig.defaultNoteFormat
            var newNotebooks = currentConfig.notebooks
            var newDarkTheme = _isDarkThemeFlow.value

            if (params.has("serverUrl") && !params.isNull("serverUrl")) {
                newServerUrl = params.getString("serverUrl")
            }
            if (params.has("username") && !params.isNull("username")) {
                newUsername = params.getString("username")
            }
            if (params.has("password") && !params.isNull("password")) {
                newPassword = params.getString("password")
            }
            if (params.has("activeNotebookPath") && !params.isNull("activeNotebookPath")) {
                newActivePath = params.getString("activeNotebookPath")
            }
            if (params.has("autoSyncOnOpen") && !params.isNull("autoSyncOnOpen")) {
                newAutoSyncOpen = params.getBoolean("autoSyncOnOpen")
            }
            if (params.has("autoRefresh10s") && !params.isNull("autoRefresh10s")) {
                newAutoRefresh10s = params.getBoolean("autoRefresh10s")
            }
            if (params.has("lastSyncTime") && !params.isNull("lastSyncTime")) {
                newLastSyncTime = params.getLong("lastSyncTime")
            }
            if (params.has("defaultNoteFormat") && !params.isNull("defaultNoteFormat")) {
                val fmt = params.getString("defaultNoteFormat")
                newDefaultNoteFormat = if (fmt.equals("md", ignoreCase = true)) "md" else "html"
            }
            if (params.has("isDarkTheme") && !params.isNull("isDarkTheme")) {
                newDarkTheme = params.getBoolean("isDarkTheme")
            }

            if (params.has("notebooks") && !params.isNull("notebooks")) {
                val nbArray = params.getJSONArray("notebooks")
                val parsedList = mutableListOf<Notebook>()
                for (i in 0 until nbArray.length()) {
                    val obj = nbArray.getJSONObject(i)
                    val name = obj.getString("name")
                    val path = obj.getString("path")
                    val autoSync = obj.optBoolean("autoSync", false)
                    val excludes = mutableListOf<String>()
                    val exArray = obj.optJSONArray("excludes")
                    if (exArray != null) {
                        for (j in 0 until exArray.length()) {
                            excludes.add(exArray.getString(j))
                        }
                    }
                    parsedList.add(Notebook(name, path, autoSync, excludes))
                }
                if (parsedList.isNotEmpty()) {
                    newNotebooks = parsedList
                }
            }

            if (params.has("searchHistory") && !params.isNull("searchHistory")) {
                val histArray = params.getJSONArray("searchHistory")
                val parsedHist = mutableListOf<RecursiveSearchHistoryEntry>()
                for (i in 0 until histArray.length()) {
                    val obj = histArray.getJSONObject(i)
                    parsedHist.add(
                        RecursiveSearchHistoryEntry(
                            query = obj.getString("query"),
                            scope = obj.optString("scope", "current"),
                            timestamp = obj.optLong("timestamp", 0L),
                            resultCount = obj.optInt("resultCount", 0)
                        )
                    )
                }
                saveSearchHistory(parsedHist)
                _searchHistoryFlow.value = parsedHist
            }

            val parsedLocalFolders = if (params.has("localFolders") && !params.isNull("localFolders")) {
                val lfArray = params.getJSONArray("localFolders")
                val parsedLf = mutableListOf<Notebook>()
                for (i in 0 until lfArray.length()) {
                    val obj = lfArray.getJSONObject(i)
                    parsedLf.add(
                        Notebook(
                            name = obj.getString("name"),
                            path = obj.getString("path"),
                            autoSync = obj.optBoolean("autoSync", false),
                            isLocal = true
                        )
                    )
                }
                parsedLf
            } else {
                currentConfig.localFolders
            }

            // Save and apply all imported parameters preserving types and values
            val updatedConfig = WebDavConfig(
                serverUrl = newServerUrl,
                username = newUsername,
                password = newPassword,
                activeNotebookPath = newActivePath,
                notebooks = newNotebooks,
                localFolders = parsedLocalFolders,
                autoSyncOnOpen = newAutoSyncOpen,
                autoRefresh10s = newAutoRefresh10s,
                lastSyncTime = newLastSyncTime,
                defaultNoteFormat = newDefaultNoteFormat
            )
            saveConfig(updatedConfig)
            setDarkTheme(newDarkTheme)
            if (params.has("diagnosticLoggingEnabled") && !params.isNull("diagnosticLoggingEnabled")) {
                setLoggingEnabled(params.getBoolean("diagnosticLoggingEnabled"))
            }

            Result.success("Parámetros importados correctamente")
        } catch (e: Exception) {
            Result.failure(Exception("JSON no válido o con estructura incompatible: ${e.localizedMessage ?: e.message}"))
        }
    }

    companion object {
        private const val KEY_SERVER_URL = "webdav_server_url"
        private const val KEY_USERNAME = "webdav_username"
        private const val KEY_PASSWORD = "webdav_password"
        private const val KEY_ACTIVE_PATH = "webdav_active_path"
        private const val KEY_NOTEBOOKS_JSON = "webdav_notebooks_json"
        private const val KEY_LOCAL_FOLDERS_JSON = "local_folders_json"
        private const val KEY_AUTO_SYNC_OPEN = "webdav_auto_sync_open"
        private const val KEY_AUTO_REFRESH_10S = "webdav_auto_refresh_10s"
        private const val KEY_LAST_SYNC_TIME = "webdav_last_sync_time"
        private const val KEY_DEFAULT_NOTE_FORMAT = "app_default_note_format"
        private const val KEY_DARK_THEME = "app_dark_theme"
        private const val KEY_SEARCH_HISTORY = "app_search_history"
        private const val KEY_DIAGNOSTIC_LOGGING = "app_diagnostic_logging"
    }
}
