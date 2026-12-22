package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.markdown.MarkdownBlock
import com.example.ui.markdown.MarkdownParser

@Composable
fun MarkdownPreviewView(
    content: String,
    onToggleCheckbox: (lineIndex: Int) -> Unit,
    onWikiLinkClicked: (noteTitle: String) -> Unit,
    modifier: Modifier = Modifier,
    onCodeCopied: () -> Unit = {}
) {
    val clipboardManager = LocalClipboardManager.current
    val blocks = remember(content) { MarkdownParser.parse(content) }
    val collapsedSections = remember { mutableStateMapOf<Int, Boolean>() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (blocks.isEmpty()) {
            Text(
                text = "Nota vacía. Toca el botón de edición para escribir en Markdown.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 16.dp)
            )
        }

        var currentSectionCollapsed = false

        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Header -> {
                    val isCollapsed = collapsedSections[block.rawLineIndex] ?: false
                    currentSectionCollapsed = isCollapsed

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                collapsedSections[block.rawLineIndex] = !isCollapsed
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isCollapsed) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isCollapsed) "Expandir sección" else "Contraer sección",
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = formatInlineMarkdown(block.text, onWikiLinkClicked),
                            style = when (block.level) {
                                1 -> MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                2 -> MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                3 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                                4 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
                            }
                        )
                    }
                }

                else -> {
                    // If current section is collapsed, hide nested content
                    if (!currentSectionCollapsed) {
                        when (block) {
                            is MarkdownBlock.Paragraph -> {
                                Text(
                                    text = formatInlineMarkdown(block.text, onWikiLinkClicked),
                                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            is MarkdownBlock.Checkbox -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onToggleCheckbox(block.rawLineIndex) }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = block.isChecked,
                                        onCheckedChange = { onToggleCheckbox(block.rawLineIndex) },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = MaterialTheme.colorScheme.primary,
                                            checkmarkColor = Color.White
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = formatInlineMarkdown(block.text, onWikiLinkClicked),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            textDecoration = if (block.isChecked) TextDecoration.LineThrough else TextDecoration.None
                                        ),
                                        color = if (block.isChecked) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            is MarkdownBlock.BulletItem -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (block.indent * 16).dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "•",
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                    Text(
                                        text = formatInlineMarkdown(block.text, onWikiLinkClicked),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            is MarkdownBlock.NumberedItem -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "${block.number}.",
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                    Text(
                                        text = formatInlineMarkdown(block.text, onWikiLinkClicked),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            is MarkdownBlock.Blockquote -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                                        .padding(vertical = 6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(28.dp)
                                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = formatInlineMarkdown(block.text, onWikiLinkClicked),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            is MarkdownBlock.CodeBlock -> {
                                var copied by remember(block.code) { mutableStateOf(false) }
                                LaunchedEffect(copied) {
                                    if (copied) {
                                        delay(1800)
                                        copied = false
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = block.language.ifEmpty { "código" },
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Surface(
                                                onClick = {
                                                    clipboardManager.setText(AnnotatedString(block.code))
                                                    copied = true
                                                    onCodeCopied()
                                                },
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                                border = androidx.compose.foundation.BorderStroke(
                                                    1.dp,
                                                    if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                                )
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                                        contentDescription = "Copiar código",
                                                        modifier = Modifier.size(13.dp),
                                                        tint = if (copied) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        text = if (copied) "¡Copiado!" else "Copiar",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (copied) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(top = 4.dp)
                                        ) {
                                            Text(
                                                text = block.code,
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            is MarkdownBlock.HorizontalRule -> {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }

                            else -> {}
                        }
                    }
                }
            }
        }
    }
}

/**
 * Builds annotated string highlighting bold, italic, code inline and internal wikilinks [[Title]].
 */
@Composable
private fun formatInlineMarkdown(
    text: String,
    onWikiLinkClicked: (String) -> Unit
): AnnotatedString {
    val primaryColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant

    return remember(text, primaryColor, codeBg) {
        buildAnnotatedString {
            var i = 0
            while (i < text.length) {
                // Check for WikiLink [[Title]]
                if (text.startsWith("[[", i)) {
                    val end = text.indexOf("]]", i + 2)
                    if (end != -1) {
                        val title = text.substring(i + 2, end)
                        pushStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline))
                        append(title)
                        pop()
                        i = end + 2
                        continue
                    }
                }

                // Check for Bold **text**
                if (text.startsWith("**", i)) {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        val boldText = text.substring(i + 2, end)
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(boldText)
                        pop()
                        i = end + 2
                        continue
                    }
                }

                // Check for Italic *text*
                if (text.startsWith("*", i) && !text.startsWith("**", i)) {
                    val end = text.indexOf("*", i + 1)
                    if (end != -1) {
                        val italicText = text.substring(i + 1, end)
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        append(italicText)
                        pop()
                        i = end + 1
                        continue
                    }
                }

                // Check for inline code `code`
                if (text.startsWith("`", i)) {
                    val end = text.indexOf("`", i + 1)
                    if (end != -1) {
                        val codeText = text.substring(i + 1, end)
                        pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg))
                        append(" $codeText ")
                        pop()
                        i = end + 1
                        continue
                    }
                }

                append(text[i])
                i++
            }
        }
    }
}
