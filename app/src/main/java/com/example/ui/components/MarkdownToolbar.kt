package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MarkdownToolbar(
    onInsertText: (prefix: String, suffix: String) -> Unit,
    onInsertTable: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // H1
            ToolbarTextButton(label = "H1", onClick = { onInsertText("# ", "") })
            // H2
            ToolbarTextButton(label = "H2", onClick = { onInsertText("## ", "") })
            // H3
            ToolbarTextButton(label = "H3", onClick = { onInsertText("### ", "") })

            // Bold
            ToolbarIconButton(
                icon = Icons.Default.FormatBold,
                description = "Negrita",
                onClick = { onInsertText("**", "**") }
            )

            // Italic
            ToolbarIconButton(
                icon = Icons.Default.FormatItalic,
                description = "Cursiva",
                onClick = { onInsertText("*", "*") }
            )

            // Checkbox
            ToolbarIconButton(
                icon = Icons.Default.CheckBox,
                description = "Tarea / Checkbox",
                onClick = { onInsertText("- [ ] ", "") }
            )

            // Bullet list
            ToolbarIconButton(
                icon = Icons.Default.FormatListBulleted,
                description = "Lista con viñetas",
                onClick = { onInsertText("- ", "") }
            )

            // Numbered list
            ToolbarIconButton(
                icon = Icons.Default.FormatListNumbered,
                description = "Lista numerada",
                onClick = { onInsertText("1. ", "") }
            )

            // Code
            ToolbarIconButton(
                icon = Icons.Default.Code,
                description = "Bloque de código",
                onClick = { onInsertText("```\n", "\n```") }
            )

            // Quote
            ToolbarIconButton(
                icon = Icons.Default.FormatQuote,
                description = "Cita",
                onClick = { onInsertText("> ", "") }
            )

            // Table
            ToolbarIconButton(
                icon = Icons.Default.TableChart,
                description = "Crear tabla",
                onClick = onInsertTable
            )

            // Horizontal rule
            ToolbarIconButton(
                icon = Icons.Default.HorizontalRule,
                description = "Separador",
                onClick = { onInsertText("\n---\n", "") }
            )

            // WikiLink
            ToolbarIconButton(
                icon = Icons.Default.Link,
                description = "WikiLink a otra nota",
                onClick = { onInsertText("[[", "]]") }
            )

            // Tag
            ToolbarIconButton(
                icon = Icons.Default.Tag,
                description = "Etiqueta",
                onClick = { onInsertText("#", " ") }
            )

            // Today date
            ToolbarIconButton(
                icon = Icons.Default.Today,
                description = "Fecha actual",
                onClick = {
                    val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())
                    onInsertText(dateStr, "")
                }
            )
        }
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(36.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ToolbarTextButton(
    label: String,
    onClick: () -> Unit
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(36.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
