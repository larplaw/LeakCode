package dev.leakcode.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.PineBright
import dev.leakcode.ui.theme.BerryBright
import kotlinx.coroutines.delay

sealed interface MessageSegment {
    data class Prose(val text: String) : MessageSegment
    data class Code(val language: String, val code: String) : MessageSegment
}

/**
 * Splits transcript text into prose and ``` fenced code blocks. An unclosed
 * fence (mid-stream) is shown as a code block so nothing is lost.
 */
fun parseMessage(text: String): List<MessageSegment> {
    if (text.isEmpty()) return emptyList()
    val result = mutableListOf<MessageSegment>()
    val prose = mutableListOf<String>()
    val code = mutableListOf<String>()
    var language: String? = null

    fun flushProse() {
        if (prose.isNotEmpty()) {
            val body = prose.joinToString("\n").trimEnd('\n')
            if (body.isNotEmpty()) result += MessageSegment.Prose(body)
            prose.clear()
        }
    }

    for (line in text.split('\n')) {
        val current = language
        if (current == null) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                flushProse()
                language = trimmed.removePrefix("```").trim()
                code.clear()
            } else {
                prose += line
            }
        } else {
            if (line.trim() == "```") {
                result += MessageSegment.Code(current, code.joinToString("\n"))
                language = null
                code.clear()
            } else {
                code += line
            }
        }
    }
    val open = language
    if (open != null) {
        result += MessageSegment.Code(open, code.joinToString("\n"))
    } else {
        flushProse()
    }
    return result
}

/** Renders prose plus fenced code blocks for one chat message. */
@Composable
fun RichMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val segments = remember(text) { parseMessage(text) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (text.isEmpty()) {
            Text(
                "…",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        segments.forEach { segment ->
            when (segment) {
                is MessageSegment.Prose -> Text(
                    segment.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
                is MessageSegment.Code -> CodeBlock(
                    language = segment.language,
                    code = segment.code,
                )
            }
        }
    }
}

@Composable
private fun CodeBlock(
    language: String,
    code: String,
) {
    val clipboard = LocalClipboardManager.current
    var wrap by remember { mutableStateOf(true) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1400)
            copied = false
        }
    }
    val isDiff = language.equals("diff", ignoreCase = true) || language.equals("patch", ignoreCase = true)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                language.ifBlank { "code" }.lowercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp),
            )
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                },
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.heightIn(min = LeakTapTarget),
            ) {
                Text(
                    if (copied) "Copied" else "Copy",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(
                onClick = { wrap = !wrap },
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.heightIn(min = LeakTapTarget),
            ) {
                Text(
                    if (wrap) "No wrap" else "Wrap",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        val scrollModifier = if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScroll(rememberScrollState())
        if (isDiff) {
            Column(
                modifier = Modifier
                    .then(scrollModifier)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                code.split('\n').forEach { line ->
                    val (fg, bg) = when {
                        line.startsWith("+") -> PineBright to MaterialTheme.colorScheme.secondary.copy(alpha = 0.20f)
                        line.startsWith("-") -> BerryBright to MaterialTheme.colorScheme.tertiary.copy(alpha = 0.20f)
                        line.startsWith("@@") -> MaterialTheme.colorScheme.primary to Color.Transparent
                        else -> MaterialTheme.colorScheme.onSurface to Color.Transparent
                    }
                    Text(
                        line.ifEmpty { " " },
                        color = fg,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        softWrap = wrap,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg, MaterialTheme.shapes.medium)
                            .padding(horizontal = 8.dp, vertical = 1.dp),
                    )
                }
            }
        } else {
            Text(
                code.ifEmpty { " " },
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                softWrap = wrap,
                modifier = scrollModifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
