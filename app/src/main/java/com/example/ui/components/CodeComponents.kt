package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Architecture
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.DiffLineType
import com.example.core.DiffUtils
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.DiffAddedBg
import com.example.ui.theme.DiffAddedText
import com.example.ui.theme.DiffRemovedBg
import com.example.ui.theme.DiffRemovedText
import com.example.ui.theme.ForgeAmber
import com.example.ui.theme.ForgeCoral
import com.example.ui.theme.ForgeCyan
import com.example.ui.theme.ForgeEmerald
import com.example.ui.theme.ForgeViolet
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.agentAccentColor

fun agentIcon(iconKey: String): ImageVector = when (iconKey.lowercase()) {
    "architecture" -> Icons.Outlined.Architecture
    "bug" -> Icons.Outlined.BugReport
    "code" -> Icons.Outlined.Code
    "review" -> Icons.Outlined.RateReview
    "rocket" -> Icons.Outlined.RocketLaunch
    "security" -> Icons.Outlined.Security
    "test" -> Icons.Outlined.Science
    "search" -> Icons.Outlined.ManageSearch
    else -> Icons.Outlined.SmartToy
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.38f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun AgentAvatarBadge(
    iconKey: String,
    accentKey: String,
    sizeDp: Int = 32,
    modifier: Modifier = Modifier
) {
    val accent = agentAccentColor(accentKey)
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = agentIcon(iconKey),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size((sizeDp * 0.56f).dp)
        )
    }
}

@Composable
fun CodeBlockCard(
    code: String,
    title: String = "Code",
    showLineNumbers: Boolean = true,
    maxPreviewLines: Int = 180,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val lines = remember(code, maxPreviewLines) { code.lines().take(maxPreviewLines) }
    val truncated = remember(code, maxPreviewLines) { code.lines().size > maxPreviewLines }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { clipboard.setText(AnnotatedString(code)) }) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy code",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
            ) {
                lines.forEachIndexed { idx, line ->
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (showLineNumbers) {
                            Text(
                                text = (idx + 1).toString().padStart(3, ' '),
                                style = CodeTextStyle.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.width(30.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = highlightSyntaxLine(line),
                            style = CodeTextStyle.copy(fontSize = 11.5.sp),
                            softWrap = false
                        )
                    }
                }
                if (truncated) {
                    Text(
                        text = "... (${code.lines().size - maxPreviewLines} more lines)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DiffViewerCard(
    originalCode: String,
    patchedCode: String,
    filePath: String,
    modifier: Modifier = Modifier
) {
    val diffStats = remember(originalCode, patchedCode) {
        DiffUtils.computeDiff(originalCode, patchedCode)
    }
    val displayLines = remember(diffStats) {
        DiffUtils.compactContext(diffStats, contextRadius = 2).take(220)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = filePath,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                StatusPill("+${diffStats.additions}", ForgeEmerald)
                StatusPill("-${diffStats.deletions}", ForgeCoral)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
            ) {
                displayLines.forEach { line ->
                    val bg = when (line.type) {
                        DiffLineType.ADDED -> DiffAddedBg
                        DiffLineType.REMOVED -> DiffRemovedBg
                        DiffLineType.CONTEXT -> Color.Transparent
                    }
                    val fg = when (line.type) {
                        DiffLineType.ADDED -> DiffAddedText
                        DiffLineType.REMOVED -> DiffRemovedText
                        DiffLineType.CONTEXT -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    }
                    val prefix = when (line.type) {
                        DiffLineType.ADDED -> "+"
                        DiffLineType.REMOVED -> "-"
                        DiffLineType.CONTEXT -> " "
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(horizontal = 8.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = (line.oldLineNum?.toString() ?: "").padStart(3, ' '),
                            style = CodeTextStyle.copy(fontSize = 10.5.sp),
                            color = fg.copy(alpha = 0.45f),
                            modifier = Modifier.width(26.dp)
                        )
                        Text(
                            text = (line.newLineNum?.toString() ?: "").padStart(3, ' '),
                            style = CodeTextStyle.copy(fontSize = 10.5.sp),
                            color = fg.copy(alpha = 0.45f),
                            modifier = Modifier.width(26.dp)
                        )
                        Text(
                            text = prefix,
                            style = CodeTextStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                            color = fg,
                            modifier = Modifier.width(12.dp)
                        )
                        Text(
                            text = line.text,
                            style = CodeTextStyle.copy(fontSize = 11.5.sp),
                            color = fg,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RichAgentText(
    rawText: String,
    modifier: Modifier = Modifier
) {
    val segments = remember(rawText) { parseCodeSegments(rawText) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        segments.forEach { seg ->
            if (seg.isCode) {
                CodeBlockCard(
                    code = seg.content,
                    title = seg.language.ifBlank { "snippet" },
                    showLineNumbers = seg.content.lines().size > 2
                )
            } else if (seg.content.isNotBlank()) {
                Text(
                    text = seg.content.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

private data class TextSegment(val isCode: Boolean, val content: String, val language: String = "")

private fun parseCodeSegments(text: String): List<TextSegment> {
    val result = mutableListOf<TextSegment>()
    val regex = Regex("```([a-zA-Z0-9_+-]*)\\n([\\s\\S]*?)```")
    var lastEnd = 0
    for (match in regex.findAll(text)) {
        if (match.range.first > lastEnd) {
            result.add(TextSegment(false, text.substring(lastEnd, match.range.first)))
        }
        result.add(TextSegment(true, match.groupValues[2].trimEnd(), match.groupValues[1]))
        lastEnd = match.range.last + 1
    }
    if (lastEnd < text.length) {
        result.add(TextSegment(false, text.substring(lastEnd)))
    }
    return result.ifEmpty { listOf(TextSegment(false, text)) }
}

private val KOTLIN_KEYWORDS = Regex(
    "\\b(val|var|fun|class|data|object|interface|sealed|override|suspend|private|public|internal|return|if|else|when|for|while|try|catch|import|package|true|false|null|async|await|const|let|def|from)\\b"
)
private val STRING_LITERAL = Regex("\"(?:\\\\.|[^\"\\\\])*\"")
private val COMMENT_LINE = Regex("//.*$|#.*$")

private fun highlightSyntaxLine(line: String): AnnotatedString = buildAnnotatedString {
    append(line)
    val commentMatch = COMMENT_LINE.find(line)
    val codeLimit = commentMatch?.range?.first ?: line.length

    KOTLIN_KEYWORDS.findAll(line.substring(0, codeLimit)).forEach { m ->
        addStyle(SpanStyle(color = ForgeViolet, fontFamily = JetBrainsMonoFamily), m.range.first, m.range.last + 1)
    }
    STRING_LITERAL.findAll(line.substring(0, codeLimit)).forEach { m ->
        addStyle(SpanStyle(color = ForgeEmerald), m.range.first, m.range.last + 1)
    }
    if (line.trimStart().startsWith("@")) {
        val end = line.indexOfFirst { it == '(' || it == ' ' }.takeIf { it > 0 } ?: line.length
        addStyle(SpanStyle(color = ForgeAmber), 0, end)
    }
    if (commentMatch != null) {
        addStyle(SpanStyle(color = ForgeCyan.copy(alpha = 0.65f)), commentMatch.range.first, line.length)
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}
