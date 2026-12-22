package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

class MarkdownVisualTransformation(
    private val primaryColor: Color,
    private val secondaryColor: Color,
    private val mutedColor: Color,
    private val codeBgColor: Color,
    private val codeTextColor: Color
) : VisualTransformation {

    companion object {
        private val BOLD_REGEX = Regex("""\*\*(.*?)\*\*|__(.*?)__""")
        private val ITALIC_REGEX = Regex("""(?<!\*)\*(?!\*)(.*?)(?<!\*)\*(?!\*)|(?<!_)_(?!_)(.*?)(?<!_)_(?!_)""")
        private val STRIKE_REGEX = Regex("""~~(.*?)~~""")
        private val INLINE_CODE_REGEX = Regex("""`([^`]+)`""")
        private val WIKILINK_REGEX = Regex("""\[\[(.*?)\]\]""")
        private val LINK_REGEX = Regex("""\[(.*?)\]\((.*?)\)""")
        private val ORDERED_LIST_REGEX = Regex("""^\s*\d+\.\s+""")
    }

    override fun filter(text: AnnotatedString): TransformedText {
        val rawText = text.text
        if (rawText.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val builder = AnnotatedString.Builder(rawText)
        val lines = rawText.lines()
        val totalLength = rawText.length

        var currentOffset = 0
        var insideCodeBlock = false

        for (line in lines) {
            val lineStart = currentOffset
            val lineEnd = (lineStart + line.length).coerceAtMost(totalLength)

            if (lineStart < lineEnd) {
                val trimmed = line.trimStart()

                if (trimmed.startsWith("```")) {
                    insideCodeBlock = !insideCodeBlock
                    builder.addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBgColor,
                            color = codeTextColor,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        lineStart,
                        lineEnd
                    )
                } else if (insideCodeBlock) {
                    builder.addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBgColor,
                            color = codeTextColor,
                            fontSize = 13.5.sp
                        ),
                        lineStart,
                        lineEnd
                    )
                } else {
                    when {
                        // Headers
                        line.startsWith("# ") -> {
                            builder.addStyle(
                                SpanStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, color = primaryColor),
                                lineStart,
                                lineEnd
                            )
                        }
                        line.startsWith("## ") -> {
                            builder.addStyle(
                                SpanStyle(fontWeight = FontWeight.Bold, fontSize = 19.sp, color = secondaryColor),
                                lineStart,
                                lineEnd
                            )
                        }
                        line.startsWith("### ") -> {
                            builder.addStyle(
                                SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp, color = primaryColor),
                                lineStart,
                                lineEnd
                            )
                        }
                        line.startsWith("#### ") || line.startsWith("##### ") || line.startsWith("###### ") -> {
                            builder.addStyle(
                                SpanStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = primaryColor.copy(alpha = 0.85f)),
                                lineStart,
                                lineEnd
                            )
                        }
                        // Blockquotes
                        line.startsWith("> ") || line.startsWith(">") -> {
                            builder.addStyle(SpanStyle(fontStyle = FontStyle.Italic, color = mutedColor), lineStart, lineEnd)
                            val prefixEnd = (lineStart + 2).coerceAtMost(lineEnd)
                            builder.addStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold), lineStart, prefixEnd)
                        }
                        // Tasks / Checkboxes
                        line.startsWith("- [x]") || line.startsWith("- [X]") || line.startsWith("* [x]") || line.startsWith("* [X]") -> {
                            val prefixLen = 6.coerceAtMost(line.length)
                            builder.addStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold), lineStart, lineStart + prefixLen)
                            if (lineStart + prefixLen < lineEnd) {
                                builder.addStyle(SpanStyle(color = mutedColor, textDecoration = TextDecoration.LineThrough), lineStart + prefixLen, lineEnd)
                            }
                        }
                        line.startsWith("- [ ]") || line.startsWith("* [ ]") -> {
                            val prefixLen = 6.coerceAtMost(line.length)
                            builder.addStyle(SpanStyle(color = secondaryColor, fontWeight = FontWeight.Bold), lineStart, lineStart + prefixLen)
                        }
                        // Lists
                        line.startsWith("- ") || line.startsWith("* ") || line.startsWith("+ ") -> {
                            builder.addStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.ExtraBold), lineStart, (lineStart + 2).coerceAtMost(lineEnd))
                        }
                        // Tables
                        trimmed.startsWith("|") -> {
                            builder.addStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.5.sp,
                                    color = primaryColor.copy(alpha = 0.9f)
                                ),
                                lineStart,
                                lineEnd
                            )
                        }
                        // Horizontal divider
                        trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                            builder.addStyle(SpanStyle(color = mutedColor, fontWeight = FontWeight.Bold), lineStart, lineEnd)
                        }
                        else -> {
                            val match = ORDERED_LIST_REGEX.find(line)
                            if (match != null) {
                                builder.addStyle(
                                    SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold),
                                    lineStart,
                                    (lineStart + match.value.length).coerceAtMost(lineEnd)
                                )
                            }
                        }
                    }

                    // Fast character guards for inline regex matching (prevents scanning plain lines)
                    val lineLength = line.length
                    if (lineLength <= 1000) {
                        if (line.contains('*') || line.contains('_')) {
                            BOLD_REGEX.findAll(line).forEach { match ->
                                val start = lineStart + match.range.first
                                val end = (lineStart + match.range.last + 1).coerceAtMost(totalLength)
                                if (start < end) builder.addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                            }
                            ITALIC_REGEX.findAll(line).forEach { match ->
                                val start = lineStart + match.range.first
                                val end = (lineStart + match.range.last + 1).coerceAtMost(totalLength)
                                if (start < end) builder.addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
                            }
                        }

                        if (line.contains('~')) {
                            STRIKE_REGEX.findAll(line).forEach { match ->
                                val start = lineStart + match.range.first
                                val end = (lineStart + match.range.last + 1).coerceAtMost(totalLength)
                                if (start < end) builder.addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = mutedColor), start, end)
                            }
                        }

                        if (line.contains('`')) {
                            INLINE_CODE_REGEX.findAll(line).forEach { match ->
                                val start = lineStart + match.range.first
                                val end = (lineStart + match.range.last + 1).coerceAtMost(totalLength)
                                if (start < end) builder.addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBgColor, color = codeTextColor, fontSize = 13.5.sp), start, end)
                            }
                        }

                        if (line.contains('[')) {
                            WIKILINK_REGEX.findAll(line).forEach { match ->
                                val start = lineStart + match.range.first
                                val end = (lineStart + match.range.last + 1).coerceAtMost(totalLength)
                                if (start < end) builder.addStyle(SpanStyle(color = primaryColor, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium), start, end)
                            }
                            LINK_REGEX.findAll(line).forEach { match ->
                                val start = lineStart + match.range.first
                                val end = (lineStart + match.range.last + 1).coerceAtMost(totalLength)
                                if (start < end) builder.addStyle(SpanStyle(color = primaryColor, textDecoration = TextDecoration.Underline), start, end)
                            }
                        }
                    }
                }
            }

            currentOffset += line.length + 1 // Advance past '\n'
        }

        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }
}

