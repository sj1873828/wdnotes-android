package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.crypto.NoteCrypto
import com.example.data.NoteEntity
import com.example.data.PreferencesManager
import com.example.model.WebDavConfig
import com.example.sync.SyncManager
import com.example.util.HtmlMarkdownConverter
import com.example.util.NoteFileCodec
import com.example.webdav.RemoteWebDavFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NoteFormatAndCryptoTest {

    private lateinit var fakeDao: FakeNoteDao
    private lateinit var fakeWebDav: FakeWebDavClient
    private lateinit var prefsManager: PreferencesManager
    private lateinit var syncManager: SyncManager

    private val sourceNotebook = "/dav/Notas/html/notas/"
    private val targetNotebook = "/dav/Trabajo/html/notas/"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefsManager = PreferencesManager(context)
        prefsManager.saveConfig(
            WebDavConfig(
                serverUrl = "http://example.com/dav/",
                username = "u",
                password = "p",
                activeNotebookPath = sourceNotebook
            )
        )
        fakeDao = FakeNoteDao()
        fakeWebDav = FakeWebDavClient()
        syncManager = SyncManager(fakeDao, fakeWebDav, prefsManager)
    }

    @Test
    fun testParseFilenamePreservesMdAndHtmlExtensions() {
        val mdParsed = NoteFileCodec.parseFilename("Lista Compras#hogar#c_10b981.md")
        assertEquals("Lista Compras", mdParsed.displayName)
        assertEquals(listOf("hogar"), mdParsed.tags)
        assertEquals("#10b981", mdParsed.colorHex)
        assertEquals("md", mdParsed.extension)

        val htmlParsed = NoteFileCodec.parseFilename("Receta#cocina#archivada.HTML")
        assertEquals("Receta", htmlParsed.displayName)
        assertEquals(listOf("cocina"), htmlParsed.tags)
        assertTrue(htmlParsed.isArchived)
        assertEquals("html", htmlParsed.extension)
    }

    @Test
    fun testParseTitleAndTagsInputExtractsTagsCorrectly() {
        val (title, tags) = NoteFileCodec.parseTitleAndTagsInput("Proyecto Alpha #roadmap #android #roadmap")
        assertEquals("Proyecto Alpha", title)
        assertEquals(listOf("roadmap", "android"), tags)
    }

    @Test
    fun testCleanHtmlFormattingStripsInlineStylesPreservesStructure() {
        val dirtyHtml = """<h1 style="color: red;">Título</h1><p><font color="#ff0000" size="5">Texto <strong>importante</strong></font></p>"""
        val cleaned = HtmlMarkdownConverter.cleanHtmlFormatting(dirtyHtml)
        assertTrue(cleaned.contains("<h1>Título</h1>"))
        assertTrue(cleaned.contains("<strong>importante</strong>"))
        assertFalse(cleaned.contains("style="))
        assertFalse(cleaned.contains("<font"))
        assertFalse(cleaned.contains("color="))
    }

    @Test
    fun testCryptoV1AndV2RoundTripAndWrongPassword() {
        val secret = "Contenido secreto con ñ y emojis 🚀"
        val pass = "claveSegura123".toCharArray()
        val wrongPass = "otraClave".toCharArray()

        val v1 = NoteCrypto.encrypt(secret, pass)
        assertTrue(v1.startsWith("ENC:v1:"))
        assertEquals(secret, NoteCrypto.decrypt(v1, pass.copyOf()).getOrNull())
        assertTrue(NoteCrypto.decrypt(v1, wrongPass.copyOf()).isFailure)

        val v2 = NoteCrypto.encryptV2(secret, pass.copyOf())
        assertTrue(v2.startsWith("ENC:v2:"))
        assertEquals(secret, NoteCrypto.decrypt(v2, pass.copyOf()).getOrNull())
        assertTrue(NoteCrypto.decrypt(v2, wrongPass.copyOf()).isFailure)

        val wrappedHtml = """<!DOCTYPE html><html><body><div id="encrypted-note-payload" data-enc="$v2"><!-- $v2 --></div></body></html>"""
        assertTrue(NoteCrypto.isEncrypted(wrappedHtml))
        assertEquals(secret, NoteCrypto.decrypt(wrappedHtml, pass.copyOf()).getOrNull())
    }

    @Test
    fun testMarkdownNoteDownloadAndUploadPreservesRawMarkdown() = runBlocking {
        val remoteMdName = "Notas Markdown#dev.md"
        val remoteMdContent = "# Notas Markdown\n\n- Punto 1\n- [x] Hecho\n"
        val remoteHref = "$sourceNotebook$remoteMdName"
        fakeWebDav.remoteFiles[sourceNotebook] = listOf(
            RemoteWebDavFile(
                name = remoteMdName,
                href = remoteHref,
                etag = "etag-md-1",
                lastModified = 1700000000000L,
                contentLength = remoteMdContent.length.toLong(),
                isDirectory = false
            )
        )
        fakeWebDav.fileContents[remoteHref] = Pair(remoteMdContent, "etag-md-1")
        fakeWebDav.fileContents["${sourceNotebook}pin.txt"] = Pair("Notas Markdown#dev.md", "pin-etag")

        val res = syncManager.performSync(sourceNotebook)
        assertTrue(res.isSuccess)

        val downloaded = fakeDao.getAllNotes().first()
        assertEquals("md", downloaded.format)
        assertEquals(remoteMdContent, downloaded.content)
        assertTrue("Markdown note in pin.txt should be marked pinned", downloaded.isPinned)

        // Modify locally and sync back -> must upload to .md without wrapping in HTML
        val edited = downloaded.copy(content = "# Editado\n\nTexto plano", isDirty = true)
        fakeDao.insertOrUpdate(edited)

        val uploadRes = syncManager.uploadNote(edited)
        assertTrue(uploadRes.isSuccess)

        val uploadedRecord = fakeWebDav.uploadedFiles[remoteMdName]
        assertNotNull(uploadedRecord)
        assertEquals("# Editado\n\nTexto plano", uploadedRecord!!.content)
        assertFalse(uploadedRecord.content.contains("<!DOCTYPE html"))
    }

    @Test
    fun testDefaultNoteFormatExportAndImportPreferences() {
        prefsManager.setDefaultNoteFormat("md")
        assertEquals("md", prefsManager.configFlow.value.defaultNoteFormat)

        val exported = prefsManager.exportParametersJson()
        assertTrue(exported.contains("\"defaultNoteFormat\": \"md\""))

        prefsManager.setDefaultNoteFormat("html")
        assertEquals("html", prefsManager.configFlow.value.defaultNoteFormat)

        val importResult = prefsManager.importParametersJson(exported)
        assertTrue(importResult.isSuccess)
        assertEquals("md", prefsManager.configFlow.value.defaultNoteFormat)
    }

    @Test
    fun testMoveNoteOnServerUpdatesNotebookPathAndPinState() = runBlocking {
        val note = NoteEntity(
            id = "move-1",
            title = "Nota Movida",
            content = "# Hola",
            tags = emptyList(),
            colorHex = null,
            isPinned = true,
            isArchived = false,
            isTrashed = false,
            isEncrypted = false,
            encryptedPayload = null,
            etag = "etag-1",
            serverPath = "Nota Movida.md",
            notebookPath = sourceNotebook,
            format = "md",
            updatedAt = 1000L,
            localModifiedAt = 1000L,
            serverModifiedAt = 1000L,
            isDirty = false,
            hasConflict = false,
            conflictRemoteContent = null,
            conflictRemoteTitle = null,
            conflictRemoteModifiedAt = null
        )
        fakeDao.insertOrUpdate(note)

        val moveRes = syncManager.moveNoteOnServer(note, targetNotebook)
        assertTrue(moveRes.isSuccess)
        val moved = moveRes.getOrThrow()
        assertEquals(targetNotebook, moved.notebookPath)
        assertFalse(moved.isPinned)
        assertEquals("Nota Movida.md", moved.serverPath)
        assertEquals(targetNotebook, fakeDao.getNoteById("move-1")?.notebookPath)
    }
}
