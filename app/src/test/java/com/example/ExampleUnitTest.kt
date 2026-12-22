package com.example

import com.example.ui.markdown.MarkdownBlock
import com.example.ui.markdown.MarkdownParser
import com.example.util.NoteFileCodec
import com.example.webdav.WebDavClient
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun noteFileCodec_parsesFilenameCorrectly() {
        val filename = "Mi Lista de Compras#compras#urgente#c_2f88ff#archivada.html"
        val parsed = NoteFileCodec.parseFilename(filename)

        assertEquals("Mi Lista de Compras", parsed.displayName)
        assertTrue(parsed.tags.contains("compras"))
        assertTrue(parsed.tags.contains("urgente"))
        assertEquals("#2f88ff", parsed.colorHex)
        assertTrue(parsed.isArchived)
        assertFalse(parsed.isTrashed)
    }

    @Test
    fun markdownParser_parsesCheckboxesAndToggles() {
        val markdown = """
            # Título de Prueba
            - [ ] Tarea pendiente
            - [x] Tarea hecha
        """.trimIndent()

        val blocks = MarkdownParser.parse(markdown)
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Header)
        assertTrue(blocks[1] is MarkdownBlock.Checkbox)
        assertFalse((blocks[1] as MarkdownBlock.Checkbox).isChecked)
        assertTrue((blocks[2] as MarkdownBlock.Checkbox).isChecked)

        val toggled = MarkdownParser.toggleCheckboxAtLine(markdown, 1)
        assertTrue(toggled.contains("- [x] Tarea pendiente"))
    }

    @Test
    fun webDavClient_parsesWdNotesConf() {
        val client = WebDavClient()
        val confText = """
            # Configuración de wdnotes
            NOTE_BOOK = "Notas", "/dav/Notas/html/notas/"
            NOTE_BOOK = "Trabajo", "/dav/Trabajo/html/notas/"
            NOTE_BOOK_SYNC = "Personal", "/dav/Personal/html/notas/"
            NOTE_BOOK_EXCLUDE = "Notas", "Excluido1, Excluido2"
        """.trimIndent()

        val notebooks = client.parseWdNotesConfText(confText)
        assertEquals(3, notebooks.size)
        assertEquals("Notas", notebooks[0].name)
        assertEquals("/dav/Notas/html/notas/", notebooks[0].path)
        assertEquals(2, notebooks[0].excludes.size)
        assertTrue(notebooks[2].autoSync)
    }

    @Test
    fun webDavClient_buildFullUrlResolvesAccurately() {
        val client = WebDavClient()
        val serverUrl = "http://192.168.1.116/dav/apps/wdkeep/"

        // Relative path resolves relative to directory
        val confUrl = client.buildFullUrl(serverUrl, "wdnotes.conf")
        assertEquals("http://192.168.1.116/dav/apps/wdkeep/wdnotes.conf", confUrl)

        // Absolute path resolves against host root
        val notebookUrl = client.buildFullUrl(serverUrl, "/dav/Notas/html/notas/")
        assertEquals("http://192.168.1.116/dav/Notas/html/notas/", notebookUrl)

        // Host without scheme defaults to http
        val noSchemeUrl = client.buildFullUrl("192.168.1.116/dav/apps/wdkeep/", "wdnotes.conf")
        assertEquals("http://192.168.1.116/dav/apps/wdkeep/wdnotes.conf", noSchemeUrl)

        // Absolute full URL preserved
        val fullUrl = client.buildFullUrl(serverUrl, "http://192.168.1.116/dav/Notas/html/notas/note.html")
        assertEquals("http://192.168.1.116/dav/Notas/html/notas/note.html", fullUrl)
    }

    @Test
    fun htmlMarkdownConverter_convertsHtmlToMarkdown() {
        val html = "<h1>Mi Titulo</h1><p>Parrafo con <strong>negrita</strong> y <em>cursiva</em>.</p><ul><li>Elemento 1</li><li>Elemento 2</li></ul><p><input type=\"checkbox\" checked> Hecho</p>"
        val md = com.example.util.HtmlMarkdownConverter.htmlToMarkdown(html)

        assertTrue(md.contains("# Mi Titulo"))
        assertTrue(md.contains("**negrita**"))
        assertTrue(md.contains("*cursiva*"))
        assertTrue(md.contains("- Elemento 1"))
        assertTrue(md.contains("[x] Hecho"))
    }

    @Test
    fun htmlMarkdownConverter_convertsMarkdownToHtml() {
        val md = """
            # Titulo Markdown
            Texto con **negrita**.
            - Item 1
            - Item 2
            - [x] Tarea completa
        """.trimIndent()
        val html = com.example.util.HtmlMarkdownConverter.markdownToHtml(md, "Titulo Markdown")

        assertTrue(html.contains("<h1>Titulo Markdown</h1>"))
        assertTrue(html.contains("<strong>negrita</strong>"))
        assertTrue(html.contains("<li>Item 1</li>"))
        assertTrue(html.contains("<input type=\"checkbox\" checked>"))
    }

    @Test
    fun noteFileCodec_defaultsToHtmlExtension() {
        val filename = NoteFileCodec.buildFilename("MiNota", listOf("tag1"), null, false, false, false)
        assertTrue(filename.endsWith(".html"))
    }

    @Test
    fun noteFileCodec_preservesMdAndHtmlExtensionsAndTagsInput() {
        val mdParsed = NoteFileCodec.parseFilename("Notas#dev#c_10b981.md")
        assertEquals("Notas", mdParsed.displayName)
        assertEquals(listOf("dev"), mdParsed.tags)
        assertEquals("#10b981", mdParsed.colorHex)
        assertEquals("md", mdParsed.extension)

        val mdFilename = NoteFileCodec.buildFilename("Notas", listOf("dev"), null, false, false, false, ".md")
        assertEquals("Notas#dev.md", mdFilename)

        val (title, tags) = NoteFileCodec.parseTitleAndTagsInput("Plan #android #kotlin #android")
        assertEquals("Plan", title)
        assertEquals(listOf("android", "kotlin"), tags)
    }

    @Test
    fun htmlMarkdownConverter_cleanHtmlAndExtractWikiLinks() {
        val dirty = """<h1 style="color:red">Hola</h1><p><font color="#00f" size="4">Texto <strong>limpio</strong> [[Otra Nota]]</font></p>"""
        val cleaned = com.example.util.HtmlMarkdownConverter.cleanHtmlFormatting(dirty)
        assertTrue(cleaned.contains("<h1>Hola</h1>"))
        assertTrue(cleaned.contains("<strong>limpio</strong>"))
        assertFalse(cleaned.contains("style="))
        assertFalse(cleaned.contains("<font"))

        val links = com.example.util.HtmlMarkdownConverter.extractWikiLinks(cleaned)
        assertEquals(listOf("Otra Nota"), links)
    }

    @Test
    fun noteCrypto_v1AndV2EncryptAndDecrypt() {
        val plain = "Nota secreta con acentos áéíóú 🚀"
        val pass = "miClave2026".toCharArray()
        val wrong = "claveIncorrecta".toCharArray()

        val v1 = com.example.crypto.NoteCrypto.encrypt(plain, pass.copyOf())
        assertTrue(v1.startsWith("ENC:v1:"))
        assertEquals(plain, com.example.crypto.NoteCrypto.decrypt(v1, pass.copyOf()).getOrNull())
        assertTrue(com.example.crypto.NoteCrypto.decrypt(v1, wrong.copyOf()).isFailure)

        val v2 = com.example.crypto.NoteCrypto.encryptV2(plain, pass.copyOf())
        assertTrue(v2.startsWith("ENC:v2:"))
        assertEquals(plain, com.example.crypto.NoteCrypto.decrypt(v2, pass.copyOf()).getOrNull())
        assertTrue(com.example.crypto.NoteCrypto.decrypt(v2, wrong.copyOf()).isFailure)
    }

    @Test
    fun htmlMarkdownConverter_doesNotMisclassifyMarkdownWithHtmlInsideCodeBlocks() {
        val mdWithHtmlSnippet = """
            # Ejemplo
            Usa `<div class="demo">` en línea o:
            ```html
            <p>Hola <strong>mundo</strong></p>
            ```
        """.trimIndent()

        assertFalse(com.example.util.HtmlMarkdownConverter.isHtml(mdWithHtmlSnippet))
        assertTrue(com.example.util.HtmlMarkdownConverter.isHtml("<p>HTML real</p>"))
    }

    @Test
    fun htmlMarkdownConverter_preservesCodeBlocksAndStripsCopyButton() {
        val html = """
            <h1>Guía</h1>
            <pre><button type="button" class="copy-code-btn">Copiar</button><code class="language-kotlin">fun hello() {<br>    println(&quot;Hola&quot;)<br>}</code></pre>
        """.trimIndent()

        val md = com.example.util.HtmlMarkdownConverter.htmlToMarkdown(html)
        assertTrue(md.contains("# Guía"))
        assertTrue(md.contains("```kotlin"))
        assertTrue(md.contains("fun hello() {\n    println(\"Hola\")\n}"))
        assertFalse(md.contains("Copiar"))
    }

    @Test
    fun htmlMarkdownConverter_convertsMarkdownTablesAndCodeBlocksToHtml() {
        val md = """
            | Nombre | Formato |
            | --- | --- |
            | Nota 1 | MD |
            
            ```bash
            echo "ok"
            ```
        """.trimIndent()

        val html = com.example.util.HtmlMarkdownConverter.markdownToHtml(md, "Tabla")
        assertTrue(html.contains("<table><thead><tr><th>Nombre</th><th>Formato</th></tr></thead>"))
        assertTrue(html.contains("<td>Nota 1</td><td>MD</td>"))
        assertTrue(html.contains("<pre><code class=\"language-bash\">echo &quot;ok&quot;\n</code></pre>"))
    }

    @Test
    fun webDavConfig_defaultsToMarkdownAndCombinesLocalFolders() {
        val defaultCfg = com.example.model.WebDavConfig()
        assertEquals("md", defaultCfg.defaultNoteFormat)

        val localFolder = com.example.model.Notebook(
            name = "Documentos",
            path = "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
            isLocal = true
        )
        assertTrue(localFolder.isLocalFolder)
        val combinedCfg = defaultCfg.copy(localFolders = listOf(localFolder))
        assertEquals(defaultCfg.notebooks.size + 1, combinedCfg.allNotebooks.size)
        assertFalse(combinedCfg.allNotebooks.first().isLocalFolder)
        assertTrue(combinedCfg.allNotebooks.last().isLocalFolder)
    }

    @Test
    fun noteFileCodec_supportsMarkdownAndHtmExtensions() {
        val markdownExt = NoteFileCodec.parseFilename("Diario#personal.markdown")
        assertEquals("Diario", markdownExt.displayName)
        assertEquals(listOf("personal"), markdownExt.tags)
        assertEquals("md", markdownExt.extension)

        val htmExt = NoteFileCodec.parseFilename("Resumen#trabajo.htm")
        assertEquals("Resumen", htmExt.displayName)
        assertEquals(listOf("trabajo"), htmExt.tags)
        assertEquals("html", htmExt.extension)
    }

    @Test
    fun htmlMarkdownConverter_toReadablePlainTextStripsMarkdownAndHtmlSyntax() {
        val markdownNote = """
            # Lista del día
            Texto con **negrita**, *cursiva* y [enlace](https://ejemplo.com).
            - [ ] Revisar [[Proyecto Alpha]]
            ```kotlin
            println("Hola")
            ```
        """.trimIndent()

        val spokenMd = com.example.util.HtmlMarkdownConverter.toReadablePlainText(markdownNote, "Lista del día")
        assertTrue(spokenMd.contains("Lista del día"))
        assertTrue(spokenMd.contains("Texto con negrita, cursiva y enlace."))
        assertTrue(spokenMd.contains("Revisar Proyecto Alpha"))
        assertTrue(spokenMd.contains("println(\"Hola\")"))
        assertFalse(spokenMd.contains("**"))
        assertFalse(spokenMd.contains("```"))
        assertFalse(spokenMd.contains("https://ejemplo.com"))
        assertFalse(spokenMd.contains("[["))
        assertFalse(spokenMd.contains("- [ ]"))

        val htmlNote = """
            <!DOCTYPE html><html><head><title>Guía</title></head><body>
            <h1>Guía</h1>
            <p>Usa <strong>esta</strong> función.</p>
            <pre><button type="button" class="copy-code-btn">Copiar</button><code>echo 123</code></pre>
            </body></html>
        """.trimIndent()

        val spokenHtml = com.example.util.HtmlMarkdownConverter.toReadablePlainText(htmlNote, "Guía")
        assertTrue(spokenHtml.contains("Guía"))
        assertTrue(spokenHtml.contains("Usa esta función."))
        assertTrue(spokenHtml.contains("echo 123"))
        assertFalse(spokenHtml.contains("<p>"))
        assertFalse(spokenHtml.contains("Copiar"))
    }
}
