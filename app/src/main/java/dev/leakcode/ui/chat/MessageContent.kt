package dev.leakcode.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakFontFamily
import dev.leakcode.ui.theme.LeakIconButton
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadiusRow
import dev.leakcode.ui.theme.LeakTextSizes
import dev.leakcode.ui.theme.LocalLeakTextSizes
import dev.leakcode.ui.theme.rememberTapHaptic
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

private data class ProseBlock(val text: String, val heading: Int = 0)

private fun parseProseBlocks(text: String): List<ProseBlock> {
    val blocks = mutableListOf<ProseBlock>()
    val paragraph = mutableListOf<String>()
    fun flush() {
        if (paragraph.isNotEmpty()) {
            val body = paragraph.joinToString("\n").trimEnd()
            if (body.isNotBlank()) blocks += ProseBlock(body)
            paragraph.clear()
        }
    }
    for (line in text.split('\n')) {
        val trimmed = line.trimStart()
        val hashes = trimmed.takeWhile { it == '#' }.length
        if (hashes in 1..4 && trimmed.length > hashes && trimmed[hashes] == ' ') {
            flush()
            blocks += ProseBlock(trimmed.substring(hashes + 1).trim(), hashes)
        } else if (line.isBlank()) {
            flush()
        } else {
            paragraph += line.trimEnd()
        }
    }
    flush()
    return blocks
}

/** Inline markdown: **bold**, `code` and [links](url) rendered as label text. */
private fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = LeakColors.Text)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    withStyle(
                        SpanStyle(
                            color = LeakColors.RedText,
                            background = LeakColors.SurfaceRaised,
                        ),
                    ) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '[' -> {
                val close = text.indexOf(']', i + 1)
                if (close > i && close + 1 < text.length && text[close + 1] == '(') {
                    val end = text.indexOf(')', close + 2)
                    if (end > close) {
                        withStyle(SpanStyle(color = LeakColors.RedText)) {
                            append(text.substring(i + 1, close))
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                } else {
                    append(text[i])
                    i++
                }
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

/** Renders prose plus fenced code blocks for one chat message. */
@Composable
fun RichMessage(
    text: String,
    modifier: Modifier = Modifier,
    wrapCode: Boolean = true,
) {
    val segments = remember(text) { parseMessage(text) }
    val sizes = LocalLeakTextSizes.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (text.isEmpty()) {
            Text(
                "…",
                color = LeakColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        segments.forEach { segment ->
            when (segment) {
                is MessageSegment.Prose -> ProseText(segment.text, sizes)
                is MessageSegment.Code -> CodeBlock(
                    language = segment.language,
                    code = segment.code,
                    wrapDefault = wrapCode,
                    sizes = sizes,
                )
            }
        }
    }
}

@Composable
private fun ProseText(text: String, sizes: LeakTextSizes) {
    val blocks = remember(text) { parseProseBlocks(text) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            val baseSize = when (block.heading) {
                1 -> (sizes.body.value + 4).sp
                2 -> (sizes.body.value + 2).sp
                3 -> (sizes.body.value + 1).sp
                else -> sizes.body
            }
            val weight = if (block.heading > 0) FontWeight.Bold else FontWeight.Normal
            Text(
                text = if (block.heading > 0) block.text else inlineMarkdown(block.text),
                color = LeakColors.Text,
                fontFamily = LeakFontFamily,
                fontSize = baseSize,
                fontWeight = weight,
                lineHeight = (baseSize.value * 1.5f).sp,
            )
        }
    }
}

private val CODE_KEYWORDS = setOf(
    "abstract", "and", "as", "async", "await", "break", "case", "catch", "class", "companion",
    "const", "constructor", "continue", "data", "def", "default", "do", "else", "enum", "export",
    "extends", "false", "final", "finally", "fn", "for", "from", "fun", "function", "if", "impl",
    "import", "in", "init", "instanceof", "interface", "internal", "is", "lateinit", "let", "loop",
    "match", "mod", "mut", "new", "nil", "none", "null", "object", "open", "operator", "override",
    "package", "private", "protected", "pub", "public", "return", "sealed", "self", "static",
    "struct", "super", "suspend", "switch", "this", "throw", "trait", "true", "try", "type",
    "typeof", "undefined", "use", "val", "var", "void", "when", "where", "while", "yield",
)

private fun highlightCode(code: String, language: String): AnnotatedString = buildAnnotatedString {
    val keyword = SpanStyle(color = LeakColors.RedText, fontWeight = FontWeight.Bold)
    val stringStyle = SpanStyle(color = LeakColors.Success)
    val numberStyle = SpanStyle(color = LeakColors.Warning)
    val commentStyle = SpanStyle(color = LeakColors.Muted)
    val hashComment = language.lowercase() !in setOf("c", "cpp", "c++", "objc", "rust", "swift", "kotlin", "java")
    code.split('\n').forEachIndexed { lineIndex, line ->
        if (lineIndex > 0) append('\n')
        val trimmed = line.trimStart()
        val isCommentLine = trimmed.startsWith("//") || trimmed.startsWith("/*") ||
            trimmed.startsWith("*") || trimmed.startsWith("<!--") ||
            (trimmed.startsWith("#") && hashComment && !trimmed.startsWith("#include"))
        if (isCommentLine) {
            withStyle(commentStyle) { append(line) }
            return@forEachIndexed
        }
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' || c == '\'' -> {
                    val quote = c
                    var j = i + 1
                    while (j < line.length) {
                        if (line[j] == '\\') {
                            j += 2
                        } else if (line[j] == quote) {
                            j++
                            break
                        } else {
                            j++
                        }
                    }
                    val end = j.coerceAtMost(line.length)
                    withStyle(stringStyle) { append(line.substring(i, end)) }
                    i = end
                }
                c == '/' && i + 1 < line.length && line[i + 1] == '/' -> {
                    withStyle(commentStyle) { append(line.substring(i)) }
                    i = line.length
                }
                c.isDigit() && (i == 0 || !(line[i - 1].isLetterOrDigit() || line[i - 1] == '_')) -> {
                    var j = i + 1
                    while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '.' || line[j] == '_')) j++
                    withStyle(numberStyle) { append(line.substring(i, j)) }
                    i = j
                }
                c.isLetter() || c == '_' -> {
                    var j = i + 1
                    while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                    val word = line.substring(i, j)
                    if (word in CODE_KEYWORDS) {
                        withStyle(keyword) { append(word) }
                    } else {
                        append(word)
                    }
                    i = j
                }
                else -> {
                    append(c)
                    i++
                }
            }
        }
    }
}

private fun highlightDiff(code: String): AnnotatedString = buildAnnotatedString {
    code.split('\n').forEachIndexed { index, line ->
        if (index > 0) append('\n')
        val style = when {
            line.startsWith("+") -> SpanStyle(
                color = LeakColors.Success,
                background = LeakColors.Success.copy(alpha = 0.12f),
            )
            line.startsWith("-") -> SpanStyle(
                color = LeakColors.RedText,
                background = LeakColors.RedText.copy(alpha = 0.12f),
            )
            line.startsWith("@@") -> SpanStyle(color = LeakColors.RedText, fontWeight = FontWeight.Bold)
            else -> SpanStyle(color = LeakColors.Text)
        }
        withStyle(style) { append(line.ifEmpty { " " }) }
    }
}

@Composable
private fun CodeBlock(
    language: String,
    code: String,
    wrapDefault: Boolean,
    sizes: LeakTextSizes,
) {
    val clipboard = LocalClipboardManager.current
    val haptic = rememberTapHaptic()
    var wrap by remember(wrapDefault) { mutableStateOf(wrapDefault) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    val isDiff = language.equals("diff", ignoreCase = true) || language.equals("patch", ignoreCase = true)
    val shape = RoundedCornerShape(LeakRadiusRow)
    val highlighted = remember(code, language, isDiff) {
        if (isDiff) highlightDiff(code) else highlightCode(code, language)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeakColors.CodeSurface)
            .border(1.dp, LeakColors.Border, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = language.trim().lowercase().ifBlank { "code" },
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
                modifier = Modifier.weight(1f),
            )
            LeakIconButton(
                icon = LeakIcons.WrapText,
                contentDescription = if (wrap) "Disable code wrapping" else "Wrap code",
                tint = if (wrap) LeakColors.RedText else LeakColors.Muted,
                iconSize = 18.dp,
                onClick = {
                    haptic()
                    wrap = !wrap
                },
            )
            LeakIconButton(
                icon = if (copied) LeakIcons.CopyCheck else LeakIcons.Copy,
                contentDescription = if (copied) "Code copied" else "Copy code",
                tint = if (copied) LeakColors.Success else LeakColors.Muted,
                iconSize = 18.dp,
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(LeakColors.Border),
        )
        Text(
            text = highlighted,
            color = LeakColors.Text,
            fontFamily = LeakFontFamily,
            fontSize = sizes.code,
            lineHeight = (sizes.code.value * 1.55f).sp,
            softWrap = wrap,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .then(if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState())),
        )
    }
}
