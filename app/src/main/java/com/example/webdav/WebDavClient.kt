package com.example.webdav

import com.example.model.Notebook
import com.example.model.WebDavConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class RemoteWebDavFile(
    val name: String,
    val href: String,
    val etag: String,
    val lastModified: Long,
    val contentLength: Long,
    val isDirectory: Boolean
)

open class WebDavClient(
    protected val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {

    private val httpDateFormat = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("GMT")
    }

    open suspend fun testConnection(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        if (config.serverUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("La URL del servidor no puede estar vacía"))
        }

        try {
            // Test 1: Check wdnotes.conf first if reachable
            val confUrl = buildFullUrl(config.serverUrl, "wdnotes.conf")
            val confReqBuilder = Request.Builder().url(confUrl).get()
            if (config.username.isNotBlank()) {
                confReqBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }
            try {
                client.newCall(confReqBuilder.build()).execute().use { confResp ->
                    if (confResp.isSuccessful) {
                        return@withContext Result.success("Conexión exitosa. Archivo wdnotes.conf encontrado.")
                    }
                }
            } catch (_: Exception) {
                // Continue with PROPFIND check below
            }

            // Test 2: PROPFIND on the active notebook or root
            val testPath = if (config.activeNotebookPath.isNotBlank()) config.activeNotebookPath else ""
            val url = buildFullUrl(config.serverUrl, testPath)
            val requestBuilder = Request.Builder()
                .url(url)
                .method("PROPFIND", createPropfindBody())
                .header("Depth", "0")
                .header("Content-Type", "text/xml; charset=UTF-8")

            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                when (response.code) {
                    200, 207 -> Result.success("Conexión exitosa (Código ${response.code})")
                    401 -> Result.failure(Exception("Error 401: Usuario o contraseña incorrectos"))
                    403 -> Result.failure(Exception("Error 403: Acceso denegado"))
                    404 -> Result.failure(Exception("Error 404: La ruta '$testPath' no existe en el servidor"))
                    405 -> Result.success("Servidor conectado (Método WebDAV no permitido en esta ruta, código 405)")
                    else -> Result.failure(Exception("Servidor respondió con código ${response.code} (${response.message})"))
                }
            }
        } catch (e: Exception) {
            val errMsg = when {
                e is java.net.ConnectException -> "No se pudo conectar a ${config.serverUrl}. Verifica que el servidor esté encendido y accesible en tu red Wi-Fi."
                e is java.net.UnknownHostException -> "No se puede resolver el host. Revisa la dirección IP o dominio."
                e is java.net.SocketTimeoutException -> "Tiempo de espera agotado al conectar al servidor."
                else -> "Error de red: ${e.localizedMessage ?: e.message}"
            }
            Result.failure(Exception(errMsg))
        }
    }

    /**
     * Fetches and parses wdnotes.conf from the server root if available.
     * Matches SPA format:
     * NOTE_BOOK = "Notas", "/dav/Notas/html/notas/"
     * NOTE_BOOK_SYNC = "Personal", "/dav/Personal/html/notas/"
     * NOTE_BOOK_EXCLUDE = "Notas", "Excluido1, Excluido2"
     */
    open suspend fun fetchWdNotesConf(config: WebDavConfig): Result<List<Notebook>> = withContext(Dispatchers.IO) {
        try {
            val confUrl = buildFullUrl(config.serverUrl, "wdnotes.conf")
            val requestBuilder = Request.Builder().url(confUrl).get()
            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("No se encontró wdnotes.conf (${response.code})"))
                }
                val text = response.body?.string() ?: ""
                val notebooks = parseWdNotesConfText(text)
                if (notebooks.isNotEmpty()) {
                    Result.success(notebooks)
                } else {
                    Result.failure(Exception("wdnotes.conf no contenía directivas NOTE_BOOK válidas"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseWdNotesConfText(text: String): List<Notebook> {
        val list = mutableListOf<Notebook>()
        val excludesMap = mutableMapOf<String, List<String>>()

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#") && !line.startsWith("[")) {
                val parts = line.split("=", limit = 2)
                if (parts.size == 2) {
                    val key = parts[0].trim()
                    val value = parts[1].trim()

                    if (key == "NOTE_BOOK" || key == "NOTE_BOOK_SYNC") {
                        val match = Regex(""""([^"]+)"\s*,\s*"([^"]+)"""").find(value)
                        if (match != null) {
                            val name = match.groupValues[1]
                            val path = match.groupValues[2]
                            val autoSync = key == "NOTE_BOOK_SYNC"
                            val existingIndex = list.indexOfFirst { it.name == name || it.path == path }
                            if (existingIndex != -1) {
                                if (autoSync) list[existingIndex] = list[existingIndex].copy(autoSync = true)
                            } else {
                                list.add(Notebook(name, path, autoSync))
                            }
                        }
                    } else if (key == "NOTE_BOOK_EXCLUDE") {
                        val match = Regex(""""([^"]+)"\s*,\s*"([^"]+)"""").find(value)
                        if (match != null) {
                            val name = match.groupValues[1]
                            val excludes = match.groupValues[2].split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            excludesMap[name] = excludes
                        }
                    }
                }
            }
        }

        return list.map { nb ->
            excludesMap[nb.name]?.let { nb.copy(excludes = it) } ?: nb
        }
    }

    open suspend fun listFiles(path: String, config: WebDavConfig): Result<List<RemoteWebDavFile>> = withContext(Dispatchers.IO) {
        try {
            val url = buildFullUrl(config.serverUrl, path)
            val requestBuilder = Request.Builder()
                .url(url)
                .method("PROPFIND", createPropfindBody())
                .header("Depth", "1")
                .header("Content-Type", "text/xml; charset=UTF-8")

            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (response.code != 207 && response.code != 200) {
                    return@withContext Result.failure(Exception("Error PROPFIND: ${response.code} ${response.message}"))
                }
                val body = response.body?.string() ?: ""
                val files = parseMultiStatusXml(body, url)
                Result.success(files)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun downloadFile(fileHref: String, config: WebDavConfig): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            val targetUrl = buildFullUrl(config.serverUrl, fileHref)

            val requestBuilder = Request.Builder().url(targetUrl).get()
            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("Error al descargar: ${response.code} ${response.message}"))
                }
                val body = response.body ?: return@withContext Result.failure(Exception("Cuerpo de respuesta vacío al descargar $fileHref"))
                val content = body.string()
                val expectedLength = response.header("Content-Length")?.toLongOrNull()
                if (expectedLength != null && expectedLength > 0) {
                    val actualBytes = content.toByteArray(Charsets.UTF_8).size.toLong()
                    if (actualBytes < expectedLength) {
                        return@withContext Result.failure(Exception("Descarga incompleta de $fileHref: se recibieron $actualBytes bytes de $expectedLength esperados"))
                    }
                }
                val etag = response.header("ETag")?.trim('"', 'W', '/', ' ') ?: ""
                Result.success(Pair(content, etag))
            }
        } catch (e: Exception) {
            val errMsg = when {
                e is java.net.ConnectException -> "No se pudo conectar al servidor WebDAV al descargar"
                e is java.net.UnknownHostException -> "No se puede resolver el host del servidor WebDAV"
                e is java.net.SocketTimeoutException -> "Tiempo de espera agotado al descargar archivo"
                else -> e.localizedMessage ?: e.message ?: "Error desconocido al descargar"
            }
            Result.failure(Exception(errMsg, e))
        }
    }

    open suspend fun uploadFile(
        dirPath: String,
        fileName: String,
        content: String,
        ifMatchEtag: String?,
        config: WebDavConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val dirUrl = buildFullUrl(config.serverUrl, dirPath).trimEnd('/')
            val encodedFileName = java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
            val fullUrl = "$dirUrl/$encodedFileName"

            val mediaType = if (fileName.endsWith(".html", ignoreCase = true)) {
                "text/html; charset=UTF-8".toMediaType()
            } else {
                "text/markdown; charset=UTF-8".toMediaType()
            }

            val requestBody = content.toRequestBody(mediaType)

            // 1. Upload to a temporary file first to prevent partial/corrupted files if connection fails mid-transfer
            val tempFileName = ".tmp_${System.currentTimeMillis()}_$encodedFileName"
            val tempUrl = "$dirUrl/$tempFileName"

            val tempReqBuilder = Request.Builder()
                .url(tempUrl)
                .put(requestBody)

            if (config.username.isNotBlank()) {
                tempReqBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            var tempPutSuccess = false
            var tempEtag = ""

            try {
                client.newCall(tempReqBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        tempPutSuccess = true
                        tempEtag = resp.header("ETag")?.trim('"', 'W', '/', ' ') ?: ""
                    }
                }
            } catch (_: Exception) {
                // If temporary file upload fails, destination is untouched
            }

            if (tempPutSuccess) {
                // Attempt atomic MOVE from tempUrl to fullUrl (RFC 4918 WebDAV standard)
                val emptyBody = "".toRequestBody(null)
                val moveReqBuilder = Request.Builder()
                    .url(tempUrl)
                    .method("MOVE", emptyBody)
                    .header("Destination", fullUrl)
                    .header("Overwrite", "T")

                ifMatchEtag?.takeIf { it.isNotBlank() }?.let {
                    moveReqBuilder.header("If-Match", "\"$it\"")
                }
                if (config.username.isNotBlank()) {
                    moveReqBuilder.header("Authorization", Credentials.basic(config.username, config.password))
                }

                var moveSuccess = false
                var finalEtag = tempEtag

                try {
                    client.newCall(moveReqBuilder.build()).execute().use { moveResp ->
                        if (moveResp.isSuccessful) {
                            moveSuccess = true
                            finalEtag = moveResp.header("ETag")?.trim('"', 'W', '/', ' ')?.takeIf { it.isNotBlank() } ?: tempEtag
                        } else if (moveResp.code == 412) {
                            // Target file was modified concurrently on server
                            deleteFile(dirPath, tempFileName, config)
                            return@withContext Result.failure(PreconditionFailedException("El archivo fue modificado en el servidor (412 Precondition Failed)"))
                        }
                    }
                } catch (_: Exception) {}

                if (moveSuccess) {
                    return@withContext Result.success(finalEtag)
                }

                // If MOVE is not supported on this WebDAV server (e.g. 405 Method Not Allowed or 501),
                // clean up temporary file and proceed with direct PUT fallback below.
                deleteFile(dirPath, tempFileName, config)
            }

            // Direct upload fallback (ensures compatibility with any server that lacks MOVE support)
            val directReqBuilder = Request.Builder()
                .url(fullUrl)
                .put(content.toRequestBody(mediaType))

            ifMatchEtag?.takeIf { it.isNotBlank() }?.let {
                directReqBuilder.header("If-Match", "\"$it\"")
            }
            if (config.username.isNotBlank()) {
                directReqBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            client.newCall(directReqBuilder.build()).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val newEtag = response.header("ETag")?.trim('"', 'W', '/', ' ') ?: ""
                        Result.success(newEtag)
                    }
                    response.code == 412 -> {
                        Result.failure(PreconditionFailedException("El archivo fue modificado en el servidor (412 Precondition Failed)"))
                    }
                    else -> {
                        Result.failure(Exception("Error al subir archivo: código ${response.code}"))
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun deleteFile(dirPath: String, fileName: String, config: WebDavConfig): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val dirUrl = buildFullUrl(config.serverUrl, dirPath).trimEnd('/')
            val fullUrl = "$dirUrl/${java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")}"

            val requestBuilder = Request.Builder().url(fullUrl).delete()
            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (response.isSuccessful || response.code == 404) {
                    Result.success(Unit)
                } else {
                    Result.failure(Exception("Error al eliminar: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun moveFile(
        sourceDirPath: String,
        sourceFileName: String,
        targetDirPath: String,
        targetFileName: String,
        overwrite: Boolean = false,
        config: WebDavConfig,
        fallbackContent: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val sourceDirUrl = buildFullUrl(config.serverUrl, sourceDirPath).trimEnd('/')
            val targetDirUrl = buildFullUrl(config.serverUrl, targetDirPath).trimEnd('/')
            val encodedSource = java.net.URLEncoder.encode(sourceFileName, "UTF-8").replace("+", "%20")
            val encodedTarget = java.net.URLEncoder.encode(targetFileName, "UTF-8").replace("+", "%20")
            val sourceUrl = "$sourceDirUrl/$encodedSource"
            val destinationUrl = "$targetDirUrl/$encodedTarget"

            val emptyBody = "".toRequestBody(null)
            val requestBuilder = Request.Builder()
                .url(sourceUrl)
                .method("MOVE", emptyBody)
                .header("Destination", destinationUrl)
                .header("Overwrite", if (overwrite) "T" else "F")

            if (config.username.isNotBlank()) {
                requestBuilder.header("Authorization", Credentials.basic(config.username, config.password))
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val etag = response.header("ETag")?.trim('"', 'W', '/', ' ') ?: ""
                        return@withContext Result.success(etag)
                    }
                    response.code == 412 -> {
                        return@withContext Result.failure(Exception("Ya existe una nota con el mismo nombre en el cuaderno destino"))
                    }
                    (response.code == 405 || response.code == 501) && fallbackContent != null -> {
                        val putRes = uploadFile(targetDirPath, targetFileName, fallbackContent, null, config)
                        if (putRes.isSuccess) {
                            deleteFile(sourceDirPath, sourceFileName, config)
                            return@withContext putRes
                        }
                        return@withContext putRes
                    }
                    else -> {
                        return@withContext Result.failure(Exception("Error al mover nota (${response.code})"))
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun createPropfindBody() = """
        <?xml version="1.0" encoding="utf-8" ?>
        <D:propfind xmlns:D="DAV:">
            <D:prop>
                <D:getlastmodified/>
                <D:getetag/>
                <D:getcontentlength/>
                <D:resourcetype/>
                <D:displayname/>
            </D:prop>
        </D:propfind>
    """.trimIndent().toRequestBody("text/xml; charset=UTF-8".toMediaType())

    fun buildFullUrl(serverUrl: String, path: String): String {
        var base = serverUrl.trim()
        if (base.isEmpty()) return path
        if (!base.startsWith("http://", ignoreCase = true) && !base.startsWith("https://", ignoreCase = true)) {
            base = "http://$base"
        }
        val cleanPath = path.trim()
        if (cleanPath.startsWith("http://", ignoreCase = true) || cleanPath.startsWith("https://", ignoreCase = true)) {
            return cleanPath
        }
        return try {
            val normalizedBase = if (base.endsWith("/")) base else "$base/"
            val baseUri = java.net.URI(normalizedBase)
            baseUri.resolve(cleanPath).toString()
        } catch (_: Exception) {
            if (cleanPath.startsWith("/")) {
                val origin = Regex("""^(https?://[^/]+)""", RegexOption.IGNORE_CASE).find(base)?.groupValues?.get(1) ?: base.trimEnd('/')
                "$origin$cleanPath"
            } else {
                if (base.endsWith("/")) "$base$cleanPath" else "$base/$cleanPath"
            }
        }
    }

    private fun parseMultiStatusXml(xml: String, requestedUrl: String): List<RemoteWebDavFile> {
        val files = mutableListOf<RemoteWebDavFile>()
        try {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            var inResponse = false
            var currentHref = ""
            var currentLastModified: Long = 0L
            var currentEtag = ""
            var currentContentLength: Long = 0L
            var isDirectory = false

            while (eventType != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name?.lowercase() ?: ""
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (tag) {
                            "response" -> {
                                inResponse = true
                                currentHref = ""
                                currentLastModified = 0L
                                currentEtag = ""
                                currentContentLength = 0L
                                isDirectory = false
                            }
                            "href" -> {
                                if (inResponse) {
                                    currentHref = parser.nextText().trim()
                                }
                            }
                            "getlastmodified" -> {
                                if (inResponse) {
                                    val dateStr = parser.nextText().trim()
                                    currentLastModified = parseHttpDate(dateStr)
                                }
                            }
                            "getetag" -> {
                                if (inResponse) {
                                    currentEtag = parser.nextText().trim('"', 'W', '/', ' ')
                                }
                            }
                            "getcontentlength" -> {
                                if (inResponse) {
                                    currentContentLength = parser.nextText().toLongOrNull() ?: 0L
                                }
                            }
                            "collection" -> {
                                if (inResponse) {
                                    isDirectory = true
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tag == "response" && inResponse) {
                            inResponse = false
                            val decodedHref = java.net.URLDecoder.decode(currentHref, "UTF-8")
                            val rawName = decodedHref.trimEnd('/').substringAfterLast('/')

                            val isSelf = currentHref == requestedUrl || currentHref.trimEnd('/') == requestedUrl.trimEnd('/')
                            val isExcluded = rawName.equals("pin.txt", true) ||
                                    rawName.equals("sync.json", true) ||
                                    rawName.equals("index.html", true) ||
                                    rawName.equals("wdnotes.conf", true) ||
                                    rawName.startsWith(".")

                            if (!isDirectory && !isSelf && !isExcluded && rawName.isNotBlank()) {
                                files.add(
                                    RemoteWebDavFile(
                                        name = rawName,
                                        href = currentHref,
                                        etag = currentEtag,
                                        lastModified = currentLastModified,
                                        contentLength = currentContentLength,
                                        isDirectory = false
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {}
        return files
    }

    private fun parseHttpDate(str: String): Long {
        return try {
            synchronized(httpDateFormat) {
                httpDateFormat.parse(str)?.time ?: System.currentTimeMillis()
            }
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }
}

class PreconditionFailedException(message: String) : Exception(message)
