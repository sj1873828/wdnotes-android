package com.example.util

import java.util.regex.Pattern

object HtmlMarkdownConverter {

    /**
     * Checks if the text has HTML structure (tags, doctype, etc.)
     */
    fun isHtml(text: String): Boolean {
        val trimmed = text.trim()
        if (isHtmlEnvelope(trimmed)) return true
        // Ignore HTML snippets written inside Markdown fenced code blocks or inline code
        val withoutCode = trimmed
            .replace(Regex("""```[\s\S]*?```"""), "")
            .replace(Regex("""`[^`]*`"""), "")
        val htmlTagPattern = Pattern.compile("""<(h[1-6]|p|div|span|br|ul|ol|li|table|tr|td|th|b|strong|i|em|u|del|s|pre|code|blockquote|input|a)(\s+[^>]*)?>""", Pattern.CASE_INSENSITIVE)
        return htmlTagPattern.matcher(withoutCode).find()
    }

    /**
     * Checks if the text is a complete HTML document envelope
     */
    fun isHtmlEnvelope(text: String): Boolean {
        val lower = text.trim().lowercase()
        return lower.startsWith("<!doctype html") || lower.contains("<html")
    }

    /**
     * Extracts the body content from an HTML document or returns the text directly if not an envelope.
     */
    fun extractBodyHtml(raw: String): String {
        val trimmed = raw.trim()
        if (!isHtmlEnvelope(trimmed)) {
            return raw
        }

        val bodyMatch = Pattern.compile("<body[^>]*>(.*?)</body>", Pattern.DOTALL or Pattern.CASE_INSENSITIVE).matcher(raw)
        val bodyContent = if (bodyMatch.find()) {
            bodyMatch.group(1)?.trim() ?: trimmed
        } else {
            trimmed
        }

        // Remove encrypted payload wrappers if they were placed as div or comments
        return bodyContent
            .replace(Regex("""<div id="encrypted-note-payload"[^>]*>.*?</div>""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""<!--\s*ENC:v[12]:[A-Za-z0-9+/=:]+\s*-->"""), "")
            .trim()
    }

    /**
     * Wraps body HTML in a full HTML document matching wdnotes/wdkeep format.
     */
    fun wrapInHtmlDocument(bodyHtml: String, title: String): String {
        val safeTitle = title.replace("<", "&lt;").replace(">", "&gt;").ifEmpty { "Nota" }
        return """<!DOCTYPE html>
<html lang="es">
<head>
<meta charset="UTF-8">
<title>$safeTitle</title>
</head>
<body>
$bodyHtml
</body>
</html>"""
    }

    /**
     * Converts HTML into clean, human-readable Markdown syntax.
     */
    fun htmlToMarkdown(html: String): String {
        val body = extractBodyHtml(html)
        if (body.isBlank()) return ""

        var md = body

        // Strip scripts, styles, and HTML comments
        md = md.replace(Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
        md = md.replace(Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
        md = md.replace(Regex("""<!--.*?-->""", setOf(RegexOption.DOT_MATCHES_ALL)), "")

        // Headers
        val headerFlags = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        md = md.replace(Regex("""<h1[^>]*>(.*?)</h1>""", headerFlags)) { "\n# ${cleanInlineHtml(it.groupValues[1]).trim()}\n\n" }
        md = md.replace(Regex("""<h2[^>]*>(.*?)</h2>""", headerFlags)) { "\n## ${cleanInlineHtml(it.groupValues[1]).trim()}\n\n" }
        md = md.replace(Regex("""<h3[^>]*>(.*?)</h3>""", headerFlags)) { "\n### ${cleanInlineHtml(it.groupValues[1]).trim()}\n\n" }
        md = md.replace(Regex("""<h4[^>]*>(.*?)</h4>""", headerFlags)) { "\n#### ${cleanInlineHtml(it.groupValues[1]).trim()}\n\n" }
        md = md.replace(Regex("""<h5[^>]*>(.*?)</h5>""", headerFlags)) { "\n##### ${cleanInlineHtml(it.groupValues[1]).trim()}\n\n" }
        md = md.replace(Regex("""<h6[^>]*>(.*?)</h6>""", headerFlags)) { "\n###### ${cleanInlineHtml(it.groupValues[1]).trim()}\n\n" }

        // Code blocks
        md = md.replace(Regex("""<pre[^>]*>(?:.*?<button[^>]*class=["'][^"']*copy-code-btn[^"']*["'][^>]*>.*?</button>)?\s*<code([^>]*)>(.*?)</code>\s*</pre>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            val codeAttrs = it.groupValues[1]
            val lang = Regex("""language-([a-zA-Z0-9_+-]+)""").find(codeAttrs)?.groupValues?.get(1).orEmpty()
            val rawCode = it.groupValues[2]
                .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("""</(?:div|p)>""", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("""<[^>]+>"""), "")
            val code = decodeHtmlEntities(rawCode).trim('\n', '\r')
            "\n```$lang\n$code\n```\n\n"
        }
        md = md.replace(Regex("""<pre[^>]*>(.*?)</pre>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            val rawCode = it.groupValues[1]
                .replace(Regex("""<button[^>]*class=["'][^"']*copy-code-btn[^"']*["'][^>]*>.*?</button>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
                .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("""</(?:div|p)>""", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("""<[^>]+>"""), "")
            val code = decodeHtmlEntities(rawCode).trim('\n', '\r')
            "\n```\n$code\n```\n\n"
        }

        // Blockquotes
        md = md.replace(Regex("""<blockquote[^>]*>(.*?)</blockquote>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            val inner = cleanInlineHtml(it.groupValues[1]).trim()
            val lines = inner.lines().joinToString("\n") { line -> "> $line" }
            "\n$lines\n\n"
        }

        // Horizontal rules
        md = md.replace(Regex("""<hr\s*/?>""", RegexOption.IGNORE_CASE), "\n---\n\n")

        // Tables
        md = md.replace(Regex("""<table[^>]*>(.*?)</table>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            val tableBody = it.groupValues[1]
            val rows = Regex("""<tr[^>]*>(.*?)</tr>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).findAll(tableBody).map { r ->
                Regex("""<t[dh][^>]*>(.*?)</t[dh]>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).findAll(r.groupValues[1]).map { c ->
                    cleanInlineHtml(c.groupValues[1]).trim().replace("|", "\\|").replace("\n", " ")
                }.toList()
            }.toList()
            if (rows.isNotEmpty()) {
                val sb = StringBuilder("\n")
                sb.append("| ").append(rows[0].joinToString(" | ")).append(" |\n")
                sb.append("| ").append(rows[0].joinToString(" | ") { "---" }).append(" |\n")
                for (r in rows.drop(1)) {
                    sb.append("| ").append(r.joinToString(" | ")).append(" |\n")
                }
                sb.append("\n").toString()
            } else ""
        }

        // Checkboxes in paragraphs or list items
        md = md.replace(Regex("""<input[^>]*checked[^>]*>\s*""", RegexOption.IGNORE_CASE), "[x] ")
        md = md.replace(Regex("""<input[^>]*type=["']checkbox["'][^>]*>\s*""", RegexOption.IGNORE_CASE), "[ ] ")

        // Lists
        md = md.replace(Regex("""<li[^>]*>(.*?)</li>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            val item = cleanInlineHtml(it.groupValues[1]).trim()
            if (item.startsWith("[ ]") || item.startsWith("[x]")) {
                "- $item\n"
            } else {
                "- $item\n"
            }
        }
        md = md.replace(Regex("""</?(ul|ol)[^>]*>""", RegexOption.IGNORE_CASE), "\n")

        // Line breaks
        md = md.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")

        // Paragraphs, divs
        md = md.replace(Regex("""<p[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            val pContent = cleanInlineHtml(it.groupValues[1]).trim()
            if (pContent.isNotEmpty()) "$pContent\n\n" else "\n"
        }
        md = md.replace(Regex("""<div[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            val divContent = cleanInlineHtml(it.groupValues[1]).trim()
            if (divContent.isNotEmpty()) "$divContent\n" else "\n"
        }

        // Inline formatting
        md = cleanInlineHtml(md)

        // Strip ALL remaining HTML tags
        md = md.replace(Regex("""<[^>]+>"""), "")

        // Decode HTML entities
        md = decodeHtmlEntities(md)

        // Clean excess blank lines
        return md.replace(Regex("""\n{3,}"""), "\n\n").trim()
    }

    /**
     * Converts inline formatting tags like bold, italic, links and wikilinks.
     */
    private fun cleanInlineHtml(text: String): String {
        var res = text
        res = res.replace(Regex("""<(strong|b)[^>]*>(.*?)</\1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            "**${it.groupValues[2]}**"
        }
        res = res.replace(Regex("""<(em|i)[^>]*>(.*?)</\1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            "*${it.groupValues[2]}*"
        }
        res = res.replace(Regex("""<(del|s|strike)[^>]*>(.*?)</\1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            "~~${it.groupValues[2]}~~"
        }
        res = res.replace(Regex("""<code[^>]*>(.*?)</code>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) {
            "`${it.groupValues[1]}`"
        }
        // Wikilinks <a class="internal-link" ...>Title</a> -> [[Title]]
        res = res.replace(Regex("""<a[^>]*class=["'][^"']*internal-link[^"']*["'][^>]*>(.*?)</a>""", RegexOption.IGNORE_CASE)) {
            "[[${it.groupValues[1]}]]"
        }
        // Standard links <a href="url">text</a> -> [text](url)
        res = res.replace(Regex("""<a[^>]*href=["']([^"']*)["'][^>]*>(.*?)</a>""", RegexOption.IGNORE_CASE)) {
            val url = it.groupValues[1]
            val linkText = it.groupValues[2]
            if (url == "#!" || url.startsWith("#")) {
                "[[$linkText]]"
            } else {
                "[$linkText]($url)"
            }
        }
        return res
    }

    /**
     * Converts Markdown syntax into clean HTML for rich preview and storage.
     */
    fun markdownToHtml(markdown: String, title: String = ""): String {
        if (markdown.isBlank()) {
            return if (title.isNotBlank()) "<h1>${title.escapeHtml()}</h1><p><br></p>" else "<p><br></p>"
        }

        val lines = markdown.lines()
        val htmlSb = StringBuilder()
        var inCodeBlock = false
        var inList = false
        var listType = "" // "ul" or "ol"

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // Code block delimiter
            if (trimmed.startsWith("```")) {
                if (inCodeBlock) {
                    htmlSb.append("</code></pre>\n")
                    inCodeBlock = false
                } else {
                    if (inList) {
                        htmlSb.append("</$listType>\n")
                        inList = false
                    }
                    val lang = trimmed.removePrefix("```").trim()
                    htmlSb.append("<pre><code class=\"language-$lang\">")
                    inCodeBlock = true
                }
                i++
                continue
            }

            if (inCodeBlock) {
                htmlSb.append(line.escapeHtml()).append("\n")
                i++
                continue
            }

            // Headers
            if (trimmed.startsWith("#")) {
                if (inList) {
                    htmlSb.append("</$listType>\n")
                    inList = false
                }
                val match = Regex("""^(#{1,6})\s+(.*)$""").find(trimmed)
                if (match != null) {
                    val level = match.groupValues[1].length
                    val headerContent = parseInlineMarkdownToHtml(match.groupValues[2])
                    htmlSb.append("<h$level>$headerContent</h$level>\n")
                    i++
                    continue
                }
            }

            // Horizontal rule
            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                if (inList) {
                    htmlSb.append("</$listType>\n")
                    inList = false
                }
                htmlSb.append("<hr>\n")
                i++
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                if (inList) {
                    htmlSb.append("</$listType>\n")
                    inList = false
                }
                val quoteText = parseInlineMarkdownToHtml(trimmed.removePrefix(">").trim())
                htmlSb.append("<blockquote><p>$quoteText</p></blockquote>\n")
                i++
                continue
            }

            // Markdown table (| col1 | col2 |)
            if (trimmed.startsWith("|") && trimmed.endsWith("|")) {
                if (inList) {
                    htmlSb.append("</$listType>\n")
                    inList = false
                }
                val tableLines = mutableListOf<String>()
                while (i < lines.size) {
                    val rowTrimmed = lines[i].trim()
                    if (rowTrimmed.startsWith("|") && rowTrimmed.indexOf('|', startIndex = 1) != -1) {
                        tableLines.add(rowTrimmed)
                        i++
                    } else {
                        break
                    }
                }
                if (tableLines.isNotEmpty()) {
                    fun splitTableRow(row: String): List<String> {
                        val inner = row.removePrefix("|").removeSuffix("|")
                        return inner.split("|").map { it.trim() }
                    }
                    val headerCells = splitTableRow(tableLines[0])
                    val hasSeparator = tableLines.size >= 2 &&
                        splitTableRow(tableLines[1]).all { cell ->
                            cell.replace("-", "").replace(":", "").isBlank() && cell.contains("-")
                        }
                    val bodyStartIndex = if (hasSeparator) 2 else 1
                    htmlSb.append("<table><thead><tr>")
                    headerCells.forEach { cell ->
                        htmlSb.append("<th>").append(parseInlineMarkdownToHtml(cell)).append("</th>")
                    }
                    htmlSb.append("</tr></thead>")
                    if (bodyStartIndex < tableLines.size) {
                        htmlSb.append("<tbody>")
                        for (r in bodyStartIndex until tableLines.size) {
                            val cells = splitTableRow(tableLines[r])
                            htmlSb.append("<tr>")
                            cells.forEach { cell ->
                                htmlSb.append("<td>").append(parseInlineMarkdownToHtml(cell)).append("</td>")
                            }
                            htmlSb.append("</tr>")
                        }
                        htmlSb.append("</tbody>")
                    }
                    htmlSb.append("</table>\n")
                }
                continue
            }

            // Checkbox: "- [ ] " or "- [x] " or "[ ] " or "[x] "
            val checkboxMatch = Regex("""^(-\s+)?\[([ xX])\]\s*(.*)$""").find(trimmed)
            if (checkboxMatch != null) {
                if (inList) {
                    htmlSb.append("</$listType>\n")
                    inList = false
                }
                val isChecked = checkboxMatch.groupValues[2].equals("x", ignoreCase = true)
                val itemText = parseInlineMarkdownToHtml(checkboxMatch.groupValues[3])
                val checkedAttr = if (isChecked) " checked" else ""
                htmlSb.append("<p><input type=\"checkbox\"$checkedAttr> $itemText</p>\n")
                i++
                continue
            }

            // Unordered list item
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                if (!inList || listType != "ul") {
                    if (inList) htmlSb.append("</$listType>\n")
                    htmlSb.append("<ul>\n")
                    inList = true
                    listType = "ul"
                }
                val itemText = parseInlineMarkdownToHtml(trimmed.substring(2))
                htmlSb.append("<li>$itemText</li>\n")
                i++
                continue
            }

            // Ordered list item
            val olMatch = Regex("""^(\d+)\.\s+(.*)$""").find(trimmed)
            if (olMatch != null) {
                if (!inList || listType != "ol") {
                    if (inList) htmlSb.append("</$listType>\n")
                    htmlSb.append("<ol>\n")
                    inList = true
                    listType = "ol"
                }
                val itemText = parseInlineMarkdownToHtml(olMatch.groupValues[2])
                htmlSb.append("<li>$itemText</li>\n")
                i++
                continue
            }

            // Blank line
            if (trimmed.isEmpty()) {
                if (inList) {
                    htmlSb.append("</$listType>\n")
                    inList = false
                }
                i++
                continue
            }

            // Normal paragraph with line breaks preserved
            if (inList) {
                htmlSb.append("</$listType>\n")
                inList = false
            }
            val paragraphLines = mutableListOf<String>()
            while (i < lines.size) {
                val currentLine = lines[i]
                val currentTrimmed = currentLine.trim()
                if (currentTrimmed.isEmpty() ||
                    currentTrimmed.startsWith("#") ||
                    currentTrimmed.startsWith("```") ||
                    currentTrimmed.startsWith(">") ||
                    currentTrimmed.startsWith("|") ||
                    currentTrimmed == "---" || currentTrimmed == "***" || currentTrimmed == "___" ||
                    currentTrimmed.startsWith("- ") || currentTrimmed.startsWith("* ") || currentTrimmed.startsWith("+ ") ||
                    Regex("""^(-\s+)?\[([ xX])\]\s*""").containsMatchIn(currentTrimmed) ||
                    Regex("""^\d+\.\s+""").containsMatchIn(currentTrimmed)
                ) {
                    break
                }
                paragraphLines.add(parseInlineMarkdownToHtml(currentLine))
                i++
            }
            if (paragraphLines.isNotEmpty()) {
                htmlSb.append("<p>").append(paragraphLines.joinToString("<br>")).append("</p>\n")
            }
        }

        if (inCodeBlock) {
            htmlSb.append("</code></pre>\n")
        }
        if (inList) {
            htmlSb.append("</$listType>\n")
        }

        return htmlSb.toString().trim()
    }

    /**
     * Converts markdown inline syntax (bold, italic, code, wikilinks, links) to HTML.
     */
    private fun parseInlineMarkdownToHtml(text: String): String {
        var s = text

        // Wikilinks [[Title]] -> <a class="internal-link" href="#!">$Title</a>
        s = s.replace(Regex("""\[\[(.*?)\]\]""")) {
            val target = it.groupValues[1]
            """<a class="internal-link" href="#!" data-note-name="$target">$target</a>"""
        }

        // Standard links [text](url) -> <a href="url">$text</a>
        s = s.replace(Regex("""\[(.*?)\]\((.*?)\)""")) {
            val linkText = it.groupValues[1]
            val url = it.groupValues[2]
            """<a href="$url" target="_blank">$linkText</a>"""
        }

        // Bold **text**
        s = s.replace(Regex("""\*\*(.*?)\*\*""")) {
            "<strong>${it.groupValues[1]}</strong>"
        }

        // Italic *text*
        s = s.replace(Regex("""(?<!\*)\*(?!\*)(.*?)(?<!\*)\*(?!\*)""")) {
            "<em>${it.groupValues[1]}</em>"
        }

        // Strikethrough ~~text~~
        s = s.replace(Regex("""~~(.*?)~~""")) {
            "<del>${it.groupValues[1]}</del>"
        }

        // Inline code `code`
        s = s.replace(Regex("""`([^`]+)`""")) {
            "<code>${it.groupValues[1].escapeHtml()}</code>"
        }

        return s
    }

    /**
     * Limpia estilos inline, colores y etiquetas <font> conservando la estructura HTML (compatible con la SPA).
     */
    fun cleanHtmlFormatting(htmlString: String): String {
        if (htmlString.isBlank()) return ""
        var cleaned = extractBodyHtml(htmlString)
        // Eliminar atributos de estilo/color/fuente/tamaño dentro de las etiquetas HTML
        cleaned = cleaned.replace(
            Regex("""(<[a-zA-Z0-9:-]+[^>]*?)\s+(?:style|bgcolor|color|face|size)\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""", RegexOption.IGNORE_CASE),
            "$1"
        )
        // Ejecutar segunda pasada por si un mismo tag tenía múltiples atributos consecutivos
        cleaned = cleaned.replace(
            Regex("""(<[a-zA-Z0-9:-]+[^>]*?)\s+(?:style|bgcolor|color|face|size)\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""", RegexOption.IGNORE_CASE),
            "$1"
        )
        cleaned = cleaned.replace(Regex("""</?font[^>]*>""", RegexOption.IGNORE_CASE), "")
        return cleaned.trim()
    }

    /**
     * Extrae los títulos enlazados mediante [[WikiLinks]] o enlaces internos HTML.
     */
    fun extractWikiLinks(content: String): List<String> {
        if (content.isBlank()) return emptyList()
        val links = linkedSetOf<String>()
        Regex("""\[\[([^\[\]]+)]]""").findAll(content).forEach { match ->
            val target = match.groupValues[1].trim()
            if (target.isNotEmpty()) links.add(target)
        }
        Regex("""<a[^>]*data-note-name=["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE).findAll(content).forEach { match ->
            val target = decodeHtmlEntities(match.groupValues[1].trim())
            if (target.isNotEmpty()) links.add(target)
        }
        Regex("""<a[^>]*class=["'][^"']*internal-link[^"']*["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(content).forEach { match ->
            val target = decodeHtmlEntities(match.groupValues[1].replace(Regex("<[^>]+>"), "").trim())
            if (target.isNotEmpty()) links.add(target)
        }
        return links.toList()
    }

    /**
     * Converts HTML or Markdown note content into clean spoken plain text matching preview mode,
     * stripping Markdown/HTML syntax, URLs, wikilink brackets, and embedded UI buttons.
     */
    fun toReadablePlainText(rawContent: String, title: String = ""): String {
        val extracted = extractBodyHtml(rawContent)
        val html = when {
            extracted.isBlank() -> ""
            isHtml(extracted) -> extracted
            else -> markdownToHtml(extracted, title)
        }

        val bodyText = if (html.isBlank()) {
            ""
        } else {
            var s = html
            // Strip scripts, styles, comments, and injected copy buttons
            s = s.replace(Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            s = s.replace(Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            s = s.replace(Regex("""<!--.*?-->""", setOf(RegexOption.DOT_MATCHES_ALL)), "")
            s = s.replace(Regex("""<button[^>]*class=["'][^"']*copy-code-btn[^"']*["'][^>]*>.*?</button>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")

            // Remove wikilink brackets [[...]] so TTS reads the note title naturally
            s = s.replace("[[", "").replace("]]", "")

            // Insert natural pauses for headings, paragraphs, list items, blockquotes, rules, and table cells
            s = s.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            s = s.replace(Regex("""<hr\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            s = s.replace(Regex("""</(?:h[1-6]|p|div|li|blockquote|tr|pre)>""", RegexOption.IGNORE_CASE), "\n")
            s = s.replace(Regex("""</(?:td|th)>""", RegexOption.IGNORE_CASE), ", ")
            s = s.replace(Regex("""<input[^>]*>""", RegexOption.IGNORE_CASE), "")

            // Strip remaining HTML tags and decode entities
            s = s.replace(Regex("""<[^>]+>"""), "")
            s = decodeHtmlEntities(s)

            // Normalize blank lines and trailing commas on table rows
            s.lines()
                .map { it.trim().trimEnd(',') }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
        }

        val cleanTitle = title.replace(Regex("""#[^\s#]+"""), "").trim()
        return when {
            bodyText.isBlank() -> cleanTitle
            cleanTitle.isBlank() -> bodyText
            bodyText.lines().firstOrNull()?.equals(cleanTitle, ignoreCase = true) == true -> bodyText
            else -> "$cleanTitle.\n$bodyText"
        }
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
    }

    private fun String.escapeHtml(): String {
        return this
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
