package com.example.ui.markdown

sealed class MarkdownBlock {
    data class Header(val level: Int, val text: String, val rawLineIndex: Int) : MarkdownBlock()
    data class Paragraph(val text: String, val rawLineIndex: Int) : MarkdownBlock()
    data class Checkbox(val isChecked: Boolean, val text: String, val rawLineIndex: Int) : MarkdownBlock()
    data class BulletItem(val text: String, val indent: Int, val rawLineIndex: Int) : MarkdownBlock()
    data class NumberedItem(val number: String, val text: String, val rawLineIndex: Int) : MarkdownBlock()
    data class Blockquote(val text: String, val rawLineIndex: Int) : MarkdownBlock()
    data class CodeBlock(val language: String, val code: String, val startLineIndex: Int) : MarkdownBlock()
    data class HorizontalRule(val rawLineIndex: Int) : MarkdownBlock()
}

object MarkdownParser {

    fun parse(content: String): List<MarkdownBlock> {
        val lines = content.lines()
        val blocks = mutableListOf<MarkdownBlock>()
        var inCodeBlock = false
        var codeLang = ""
        val codeLines = mutableListOf<String>()
        var codeStartLine = 0

        for (index in lines.indices) {
            val line = lines[index]
            val trimmed = line.trim()

            // Code block handling
            if (trimmed.startsWith("```")) {
                if (inCodeBlock) {
                    // Close code block
                    blocks.add(MarkdownBlock.CodeBlock(codeLang, codeLines.joinToString("\n"), codeStartLine))
                    codeLines.clear()
                    inCodeBlock = false
                } else {
                    inCodeBlock = true
                    codeLang = trimmed.removePrefix("```").trim()
                    codeStartLine = index
                }
                continue
            }

            if (inCodeBlock) {
                codeLines.add(line)
                continue
            }

            // Empty line
            if (trimmed.isEmpty()) {
                continue
            }

            // Horizontal rule
            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                blocks.add(MarkdownBlock.HorizontalRule(index))
                continue
            }

            // Headers
            if (trimmed.startsWith("#")) {
                val headerMatch = Regex("""^(#{1,6})\s+(.*)$""").find(trimmed)
                if (headerMatch != null) {
                    val level = headerMatch.groupValues[1].length
                    val text = headerMatch.groupValues[2]
                    blocks.add(MarkdownBlock.Header(level, text, index))
                    continue
                }
            }

            // Checkbox item: - [ ] or - [x] or * [ ] or * [x]
            val checkboxMatch = Regex("""^[-*]\s*\[([ xX])](\s+.*)$""").find(trimmed)
            if (checkboxMatch != null) {
                val isChecked = checkboxMatch.groupValues[1].lowercase() == "x"
                val text = checkboxMatch.groupValues[2].trim()
                blocks.add(MarkdownBlock.Checkbox(isChecked, text, index))
                continue
            }

            // Bullet list
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
                val indent = line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0) / 2
                val text = trimmed.substring(2).trim()
                blocks.add(MarkdownBlock.BulletItem(text, indent, index))
                continue
            }

            // Numbered list: 1. 2.
            val numberedMatch = Regex("""^(\d+)\.\s+(.*)$""").find(trimmed)
            if (numberedMatch != null) {
                blocks.add(MarkdownBlock.NumberedItem(numberedMatch.groupValues[1], numberedMatch.groupValues[2], index))
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                val text = trimmed.removePrefix(">").trim()
                blocks.add(MarkdownBlock.Blockquote(text, index))
                continue
            }

            // Fallback: Paragraph
            blocks.add(MarkdownBlock.Paragraph(line, index))
        }

        // Close unclosed code block if file ends inside code
        if (inCodeBlock && codeLines.isNotEmpty()) {
            blocks.add(MarkdownBlock.CodeBlock(codeLang, codeLines.joinToString("\n"), codeStartLine))
        }

        return blocks
    }

    /**
     * Toggles a checkbox on a specific line of the raw note text.
     */
    fun toggleCheckboxAtLine(rawText: String, lineIndex: Int): String {
        val lines = rawText.lines().toMutableList()
        if (lineIndex in lines.indices) {
            val targetLine = lines[lineIndex]
            val toggledLine = when {
                targetLine.contains("[ ]") -> targetLine.replaceFirst("[ ]", "[x]")
                targetLine.contains("[x]") -> targetLine.replaceFirst("[x]", "[ ]")
                targetLine.contains("[X]") -> targetLine.replaceFirst("[X]", "[ ]")
                else -> targetLine
            }
            lines[lineIndex] = toggledLine
        }
        return lines.joinToString("\n")
    }

    /**
     * Extract wikilinks from text e.g. [[My Note]]
     */
    fun extractWikiLinks(text: String): List<String> {
        val regex = Regex("""\[\[(.*?)\]\]""")
        return regex.findAll(text).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
    }
}
