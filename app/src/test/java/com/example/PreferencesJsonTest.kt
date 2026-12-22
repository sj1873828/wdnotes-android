package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PreferencesManager
import com.example.model.Notebook
import org.json.JSONObject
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
class PreferencesJsonTest {

    private lateinit var context: Context
    private lateinit var preferencesManager: PreferencesManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        preferencesManager = PreferencesManager(context)
    }

    @Test
    fun testExportParametersProducesValidJsonWithTypes() {
        val exportedJson = preferencesManager.exportParametersJson()
        assertTrue(exportedJson.isNotBlank())

        val root = JSONObject(exportedJson)
        assertEquals("wdnotes", root.getString("app"))
        assertEquals(1, root.getInt("version"))
        assertTrue(root.has("parameters"))

        val params = root.getJSONObject("parameters")
        assertTrue(params.has("serverUrl"))
        assertTrue(params.has("activeNotebookPath"))
        assertTrue(params.has("autoSyncOnOpen"))
        assertTrue(params.has("isDarkTheme"))
        assertTrue(params.has("notebooks"))
    }

    @Test
    fun testImportParametersValidJsonAppliesValues() {
        val customJson = """
            {
              "app": "wdnotes",
              "version": 1,
              "parameters": {
                "serverUrl": "https://custom.server.dav/remote/",
                "username": "customUser",
                "password": "secretPassword",
                "activeNotebookPath": "/dav/Custom/notas/",
                "autoSyncOnOpen": false,
                "autoRefresh10s": true,
                "lastSyncTime": 1234567890,
                "isDarkTheme": false,
                "notebooks": [
                  {
                    "name": "CustomNotebook",
                    "path": "/dav/Custom/notas/",
                    "autoSync": true,
                    "excludes": ["temp", "drafts"]
                  }
                ]
              }
            }
        """.trimIndent()

        val result = preferencesManager.importParametersJson(customJson)
        assertTrue(result.isSuccess)

        val updatedCfg = preferencesManager.loadConfig()
        assertEquals("https://custom.server.dav/remote/", updatedCfg.serverUrl)
        assertEquals("customUser", updatedCfg.username)
        assertEquals("secretPassword", updatedCfg.password)
        assertEquals("/dav/Custom/notas/", updatedCfg.activeNotebookPath)
        assertFalse(updatedCfg.autoSyncOnOpen)
        assertTrue(updatedCfg.autoRefresh10s)
        assertEquals(1234567890L, updatedCfg.lastSyncTime)
        assertFalse(preferencesManager.isDarkThemeFlow.value)
        assertEquals(1, updatedCfg.notebooks.size)
        assertEquals("CustomNotebook", updatedCfg.notebooks[0].name)
        assertEquals(listOf("temp", "drafts"), updatedCfg.notebooks[0].excludes)
    }

    @Test
    fun testImportParametersInvalidJsonFailsWithoutModifyingState() {
        val originalCfg = preferencesManager.loadConfig()

        val invalidJson = "{ this is invalid json :::"
        val result = preferencesManager.importParametersJson(invalidJson)
        assertTrue(result.isFailure)

        val currentCfg = preferencesManager.loadConfig()
        assertEquals(originalCfg.serverUrl, currentCfg.serverUrl)
        assertEquals(originalCfg.username, currentCfg.username)
    }

    @Test
    fun testImportParametersIncompatibleJsonFails() {
        val incompatibleJson = """
            {
              "someRandomField": "value"
            }
        """.trimIndent()

        val result = preferencesManager.importParametersJson(incompatibleJson)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("incompatible") == true ||
                result.exceptionOrNull()?.message?.contains("válidos") == true)
    }
}
