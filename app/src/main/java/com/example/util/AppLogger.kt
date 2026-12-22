package com.example.util

import android.content.Context
import android.os.Build
import com.example.data.PreferencesManager
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Diagnostic logger for the application.
 *
 * Requirements:
 * - Disabled by default.
 * - Persistent toggle state via PreferencesManager.
 * - Stores diagnostic logs in a private local file inside the app sandbox (filesDir).
 * - Redacts sensitive data (passwords, tokens, credentials, auth headers).
 * - Captures uncaught exceptions before process exit and delegates to the default handler.
 * - Caps file size to MAX_LOG_SIZE_BYTES (256 KB) with rolling truncation of oldest lines.
 * - Provides helper methods to copy, clear, and inspect logs.
 */
object AppLogger {

    private const val LOG_FILE_NAME = "diagnostic_logs.txt"
    private const val MAX_LOG_SIZE_BYTES = 256 * 1024L // 256 KB limit
    private const val TRUNCATE_RETAIN_BYTES = 128 * 1024L // Keep newest 128 KB on overflow

    private val lock = ReentrantLock()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var preferencesManager: PreferencesManager? = null

    private var defaultUncaughtHandler: Thread.UncaughtExceptionHandler? = null
    private var isHandlerInstalled = false

    /**
     * Initializes the AppLogger with application context and PreferencesManager.
     * Hooks the UncaughtExceptionHandler to capture fatal crashes while preserving normal crash behavior.
     */
    fun init(context: Context, prefs: PreferencesManager) {
        this.appContext = context.applicationContext
        this.preferencesManager = prefs

        installUncaughtExceptionHandler()
    }

    private fun installUncaughtExceptionHandler() {
        lock.withLock {
            if (isHandlerInstalled) return
            defaultUncaughtHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    if (isLoggingEnabled()) {
                        logFatalSync(thread.name, throwable)
                    }
                } catch (_: Throwable) {
                    // Fail-safe: Ensure crash propagation even if file write fails
                } finally {
                    defaultUncaughtHandler?.uncaughtException(thread, throwable)
                }
            }
            isHandlerInstalled = true
        }
    }

    fun isLoggingEnabled(): Boolean {
        return preferencesManager?.isLoggingEnabled() ?: false
    }

    /**
     * Called when the user toggles the logging switch to ON in settings.
     */
    fun onLoggingEnabled() {
        if (!isLoggingEnabled()) return
        val timestamp = getTimestamp()
        val sessionHeader = buildString {
            append("\n=======================================================\n")
            append("=== REGISTRO DE DIAGNÓSTICO REANUDADO [$timestamp] ===\n")
            append("=== Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT}) ===\n")
            append("=======================================================\n")
        }
        writeRaw(sessionHeader)
    }

    // --- Logging API ---

    fun d(tag: String, message: String) {
        log("DEBUG", tag, message, null)
    }

    fun i(tag: String, message: String) {
        log("INFO", tag, message, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        log("WARN", tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        log("ERROR", tag, message, throwable)
    }

    /**
     * Synchronously write fatal crash details before process termination.
     */
    private fun logFatalSync(threadName: String, throwable: Throwable) {
        val timestamp = getTimestamp()
        val stackTrace = getStackTraceString(throwable)
        val entry = buildString {
            append("\n***************** CRASH NO CONTROLADO *****************\n")
            append("[$timestamp] [FATAL] [Thread: $threadName] ${throwable.javaClass.name}: ${throwable.message}\n")
            append(stackTrace)
            append("\n********************************************************\n")
        }
        writeRaw(entry)
    }

    private fun log(level: String, tag: String, message: String, throwable: Throwable?) {
        if (!isLoggingEnabled()) return

        val timestamp = getTimestamp()
        val sanitizedMessage = sanitize(message)
        val entry = buildString {
            append("[$timestamp] [$level] [$tag] $sanitizedMessage\n")
            if (throwable != null) {
                append(sanitize(getStackTraceString(throwable)))
                append("\n")
            }
        }

        writeRaw(entry)
    }

    // --- File Storage and Rolling Management ---

    private fun getLogFile(): File? {
        val ctx = appContext ?: return null
        return File(ctx.filesDir, LOG_FILE_NAME)
    }

    private fun writeRaw(text: String) {
        lock.withLock {
            try {
                val file = getLogFile() ?: return

                // Check size limit before appending
                if (file.exists() && file.length() + text.toByteArray(StandardCharsets.UTF_8).size > MAX_LOG_SIZE_BYTES) {
                    pruneLogFile(file)
                }

                FileOutputStream(file, true).use { fos ->
                    OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                        writer.write(text)
                        writer.flush()
                    }
                }
            } catch (e: Exception) {
                // Private file write failure must not break app flow
                android.util.Log.e("AppLogger", "Error writing diagnostic log", e)
            }
        }
    }

    /**
     * Keeps the newest ~128 KB of log entries and prepends a truncation notice.
     */
    private fun pruneLogFile(file: File) {
        try {
            val totalBytes = file.length()
            if (totalBytes <= TRUNCATE_RETAIN_BYTES) return

            val bytesToSkip = totalBytes - TRUNCATE_RETAIN_BYTES
            val bytes = file.readBytes()

            var startIdx = bytesToSkip.toInt()
            // Seek forward to the next newline to avoid cutting in the middle of a line
            while (startIdx < bytes.size && bytes[startIdx] != '\n'.code.toByte()) {
                startIdx++
            }
            if (startIdx < bytes.size && bytes[startIdx] == '\n'.code.toByte()) {
                startIdx++
            }

            val retainedBytes = if (startIdx < bytes.size) {
                bytes.copyOfRange(startIdx, bytes.size)
            } else {
                ByteArray(0)
            }

            val notice = "[... Registros antiguos truncados para mantener el límite de tamaño de archivo (256 KB) ...]\n"
            file.writeText(notice, StandardCharsets.UTF_8)
            if (retainedBytes.isNotEmpty()) {
                file.appendBytes(retainedBytes)
            }
        } catch (e: Exception) {
            android.util.Log.e("AppLogger", "Error pruning diagnostic log", e)
        }
    }

    // --- Content Retrieval & Management ---

    fun getLogs(): String {
        lock.withLock {
            val file = getLogFile() ?: return ""
            if (!file.exists() || file.length() == 0L) return ""
            return try {
                file.readText(StandardCharsets.UTF_8)
            } catch (e: Exception) {
                "Error al leer registros de diagnóstico: ${e.localizedMessage ?: e.message}"
            }
        }
    }

    fun clearLogs(): Boolean {
        lock.withLock {
            val file = getLogFile() ?: return false
            return try {
                if (file.exists()) {
                    file.delete()
                } else {
                    true
                }
            } catch (e: Exception) {
                false
            }
        }
    }

    fun getLogFileSize(): Long {
        val file = getLogFile() ?: return 0L
        return if (file.exists()) file.length() else 0L
    }

    fun getLogLineCount(): Int {
        val file = getLogFile() ?: return 0
        if (!file.exists() || file.length() == 0L) return 0
        return try {
            file.useLines { it.count() }
        } catch (_: Exception) {
            0
        }
    }

    fun formatFileSize(bytes: Long): String {
        return when {
            bytes <= 0L -> "0 B"
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    // --- Sanitization & Helpers ---

    /**
     * Redacts passwords, tokens, API keys, credentials, and authorization headers.
     */
    fun sanitize(raw: String): String {
        var text = raw

        // 1. Redact HTTP Authorization headers: Basic <base64>, Bearer <token>
        text = text.replace(Regex("""(?i)\b(Basic|Bearer)\s+[A-Za-z0-9+/=._-]+""")) { match ->
            "${match.groupValues[1]} [REDACTED]"
        }

        // 2. Redact credentials embedded in URLs: http://user:pass@host
        text = text.replace(Regex("""(https?://)([^:]+):([^@]+)@""")) { match ->
            "${match.groupValues[1]}[USER]:[REDACTED]@"
        }

        // 3. Redact key-value pairs matching sensitive field names
        text = text.replace(Regex("""(?i)\b("?(?:password|passwd|pwd|pass|secret|token|apiKey|api_key|masterPassword|auth_token)"?\s*[:=]\s*)"?([^"',\s;]+)"?""")) { match ->
            "${match.groupValues[1]}\"[REDACTED]\""
        }

        return text
    }

    private fun getTimestamp(): String {
        return synchronized(dateFormat) {
            dateFormat.format(Date())
        }
    }

    private fun getStackTraceString(throwable: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        throwable.printStackTrace(pw)
        pw.flush()
        return sw.toString()
    }
}
