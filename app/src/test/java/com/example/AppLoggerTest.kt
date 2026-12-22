package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PreferencesManager
import com.example.util.AppLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLoggerTest {

    private lateinit var context: Context
    private lateinit var preferencesManager: PreferencesManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        preferencesManager = PreferencesManager(context)
        AppLogger.init(context, preferencesManager)
        AppLogger.clearLogs()
    }

    @Test
    fun testSanitizationRedactsCredentialsAndTokens() {
        val rawInput = """
            Connecting with username=admin and password=SuperSecretPassword123!
            Header: Authorization: Basic dXNlcjpwYXNz
            Bearer token: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.xyz123
            URL: https://myuser:secretPass@webdav.example.com/remote.php
            JSON: {"token": "secret_session_token_abc", "masterPassword": "myEncKey"}
        """.trimIndent()

        val sanitized = AppLogger.sanitize(rawInput)

        assertFalse("Must not contain plain password", sanitized.contains("SuperSecretPassword123!"))
        assertFalse("Must not contain raw basic auth payload", sanitized.contains("dXNlcjpwYXNz"))
        assertFalse("Must not contain bearer token payload", sanitized.contains("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
        assertFalse("Must not contain URL password", sanitized.contains("secretPass"))
        assertFalse("Must not contain session token", sanitized.contains("secret_session_token_abc"))
        assertFalse("Must not contain encryption key", sanitized.contains("myEncKey"))

        assertTrue("Must contain [REDACTED]", sanitized.contains("[REDACTED]"))
    }

    @Test
    fun testLoggingDisabledByDefault() {
        preferencesManager.setLoggingEnabled(false)
        assertFalse("Logging should be disabled by default", AppLogger.isLoggingEnabled())

        AppLogger.i("TestTag", "Este mensaje no debe guardarse")
        AppLogger.e("TestTag", "Este error no debe guardarse")

        val logs = AppLogger.getLogs()
        assertTrue("No logs should be recorded when disabled", logs.isBlank())
        assertEquals(0L, AppLogger.getLogFileSize())
        assertEquals(0, AppLogger.getLogLineCount())
    }

    @Test
    fun testLoggingWhenEnabledAndClear() {
        preferencesManager.setLoggingEnabled(true)
        assertTrue("Logging should be enabled", AppLogger.isLoggingEnabled())

        AppLogger.i("SyncManager", "Sincronización iniciada con éxito")
        AppLogger.w("NoteCrypto", "Advertencia de clave no recomendada")
        AppLogger.e("WebDavClient", "Error capturado de red HTTP 500", RuntimeException("Fallo simulado"))

        val logs = AppLogger.getLogs()
        assertTrue("Logs must contain info message", logs.contains("Sincronización iniciada con éxito"))
        assertTrue("Logs must contain warn message", logs.contains("Advertencia de clave no recomendada"))
        assertTrue("Logs must contain error message", logs.contains("Error capturado de red HTTP 500"))
        assertTrue("Logs must contain stack trace", logs.contains("RuntimeException: Fallo simulado"))
        assertTrue("Line count should be greater than 0", AppLogger.getLogLineCount() > 0)
        assertTrue("File size should be greater than 0", AppLogger.getLogFileSize() > 0)

        // Clear logs
        val cleared = AppLogger.clearLogs()
        assertTrue("Clear logs must return true", cleared)
        assertEquals("", AppLogger.getLogs())
        assertEquals(0L, AppLogger.getLogFileSize())
        assertEquals(0, AppLogger.getLogLineCount())
    }
}
