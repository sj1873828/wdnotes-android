package com.example.util

import com.example.model.Note
import java.util.regex.Pattern

object NoteFileCodec {

    private const val TAG_SEPARATOR = "#"

    data class ParsedFilename(
        val displayName: String,
        val tags: List<String>,
        val colorHex: String?,
        val isArchived: Boolean,
        val isTrashed: Boolean,
        val isEncrypted: Boolean,
        val extension: String = "html" // "html" or "md"
    )

    fun parseFilename(fileNameWithExt: String): ParsedFilename {
        val trimmedName = fileNameWithExt.trim()
        val detectedExtension = if (
            trimmedName.endsWith(".md", ignoreCase = true) ||
            trimmedName.endsWith(".markdown", ignoreCase = true)
        ) "md" else "html"
        val baseName = trimmedName.replace(Regex("""\.(html|htm|md|markdown|txt)$""", RegexOption.IGNORE_CASE), "")

        val parts = baseName.split(TAG_SEPARATOR)
        val displayName = parts.firstOrNull()?.trim()?.ifEmpty { "Nota" } ?: "Nota"

        val tags = mutableListOf<String>()
        var colorHex: String? = null
        var isArchived = false
        var isTrashed = false
        var isEncrypted = false

        if (parts.size > 1) {
            for (i in 1 until parts.size) {
                val token = parts[i].trim()
                when {
                    token.startsWith("c_") -> {
                        colorHex = "#" + token.substring(2)
                    }
                    token == "archivada" -> isArchived = true
                    token == "papelera" -> isTrashed = true
                    token == "cifrada" -> isEncrypted = true
                    token.startsWith("d_") -> {
                        // date reminder token, optional
                    }
                    token.isNotEmpty() -> {
                        tags.add(token.replace('_', ' '))
                    }
                }
            }
        }

        return ParsedFilename(
            displayName = displayName,
            tags = tags,
            colorHex = colorHex,
            isArchived = isArchived,
            isTrashed = isTrashed,
            isEncrypted = isEncrypted,
            extension = detectedExtension
        )
    }

    fun buildFilename(
        displayName: String,
        tags: List<String>,
        colorHex: String?,
        isArchived: Boolean,
        isTrashed: Boolean,
        isEncrypted: Boolean,
        extension: String = ".html"
    ): String {
        val sanitizedTitle = sanitizeFilename(displayName).ifEmpty { "Nota" }
        val tokens = mutableListOf<String>()

        tags.forEach { tag ->
            val cleanTag = sanitizeFilename(tag.replace(' ', '_'))
            if (cleanTag.isNotEmpty() && !cleanTag.startsWith("c_") && cleanTag != "archivada" && cleanTag != "papelera" && cleanTag != "cifrada") {
                tokens.add(cleanTag)
            }
        }

        if (!colorHex.isNullOrBlank() && colorHex != "#ffffff") {
            tokens.add("c_" + colorHex.trimStart('#'))
        }

        if (isArchived) tokens.add("archivada")
        if (isTrashed) tokens.add("papelera")
        if (isEncrypted) tokens.add("cifrada")

        val base = if (tokens.isEmpty()) {
            sanitizedTitle
        } else {
            sanitizedTitle + TAG_SEPARATOR + tokens.joinToString(TAG_SEPARATOR)
        }

        val normalizedExt = if (extension.trim().trimStart('.').equals("md", ignoreCase = true)) ".md" else ".html"
        return base + normalizedExt
    }

    fun parseTitleAndTagsInput(input: String): Pair<String, List<String>> {
        val trimmed = input.trim()
        if (!trimmed.contains(TAG_SEPARATOR)) {
            val title = sanitizeFilename(trimmed).ifEmpty { "Nota" }
            return title to emptyList()
        }
        val parts = trimmed.split(TAG_SEPARATOR)
        val displayName = sanitizeFilename(parts.firstOrNull().orEmpty()).ifEmpty { "Nota" }
        val tags = parts.drop(1)
            .map { sanitizeFilename(it).replace('_', ' ').trim() }
            .filter {
                it.isNotEmpty() &&
                    !it.startsWith("c_") &&
                    it != "archivada" &&
                    it != "papelera" &&
                    it != "cifrada"
            }
            .distinct()
        return displayName to tags
    }

    fun sanitizeFilename(input: String): String {
        return input.replace(Regex("""[<>:"/\\|?*%\x00-\x1F\x7F]"""), "").trim()
    }

    /**
     * Extracts content from either raw markdown or HTML notes
     * created by the web app wdnotes.
     */
    fun extractContentFromRaw(raw: String): String {
        val trimmed = raw.trim()

        // Check for encrypted payload comments
        val encCommentPattern = Pattern.compile("<!--\\s*(ENC:v[12]:[A-Za-z0-9+/=:]+)\\s*-->")
        val encMatcher = encCommentPattern.matcher(raw)
        if (encMatcher.find()) {
            return encMatcher.group(1) ?: raw
        }

        val dataEncPattern = Pattern.compile("""data-enc=["'](ENC:v[12]:[A-Za-z0-9+/=:]+)["']""")
        val dataEncMatcher = dataEncPattern.matcher(raw)
        if (dataEncMatcher.find()) {
            return dataEncMatcher.group(1) ?: raw
        }

        if (!trimmed.startsWith("<!DOCTYPE html", ignoreCase = true) && !trimmed.contains("<html>", ignoreCase = true)) {
            return raw
        }

        return HtmlMarkdownConverter.extractBodyHtml(raw)
    }
}
