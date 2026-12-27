package dev.leakcode.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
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

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
}

private val BULLET_RE = Regex("^\\s*[-*+]\\s+")
private val ORDERED_RE = Regex("^\\s*\\d+[.)]\\s+")

private fun splitTableRow(line: String): List<String> {
    var s = line.trim()
    if (s.startsWith("|")) s = s.removePrefix("|")
    if (s.endsWith("|")) s = s.removeSuffix("|")
    return s.split('|').map { it.trim() }
}

private fun isTableSeparator(line: String): Boolean {
    val cells = splitTableRow(line)
    return cells.isNotEmpty() && cells.all { cell ->
        cell.isNotEmpty() && cell.any { it == '-' } &&
            cell.all { it == '-' || it == ':' || it == ' ' }
    }
}

/** Parses compact markdown: headings, lists, quotes, pipe tables and paragraphs. */
private fun parseProseBlocks(text: String): List<MdBlock> {
    val lines = text.split('\n')
    val blocks = mutableListOf<MdBlock>()
    val paragraph = mutableListOf<String>()
    fun flush() {
        if (paragraph.isNotEmpty()) {
            val body = paragraph.joinToString("\n").trimEnd()
            if (body.isNotBlank()) blocks += MdBlock.Paragraph(body)
            paragraph.clear()
        }
    }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trimStart()
        val hashes = trimmed.takeWhile { it == '#' }.length
        when {
            hashes in 1..4 && trimmed.length > hashes && trimmed[hashes] == ' ' -> {
                flush()
                blocks += MdBlock.Heading(hashes, trimmed.substring(hashes + 1).trim())
                i++
            }
            line.isBlank() -> {
                flush()
                i++
            }
            trimmed.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1]) -> {
                flush()
                val header = splitTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    rows += splitTableRow(lines[i])
                    i++
                }
                blocks += MdBlock.Table(header, rows)
            }
            BULLET_RE.containsMatchIn(line) -> {
                flush()
                val items = mutableListOf<String>()
                while (i < lines.size && BULLET_RE.containsMatchIn(lines[i])) {
                    items += lines[i].replaceFirst(BULLET_RE, "")
                    i++
                }
                blocks += MdBlock.ListBlock(false, items)
            }
            ORDERED_RE.containsMatchIn(line) -> {
                flush()
                val items = mutableListOf<String>()
                while (i < lines.size && ORDERED_RE.containsMatchIn(lines[i])) {
                    items += lines[i].replaceFirst(ORDERED_RE, "")
                    i++
                }
                blocks += MdBlock.ListBlock(true, items)
            }
            trimmed.startsWith(">") -> {
                flush()
                val quote = mutableListOf<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    quote += lines[i].trimStart().removePrefix(">").trimStart()
                    i++
                }
                blocks += MdBlock.Quote(quote.joinToString("\n"))
            }
            trimmed.startsWith("```") -> {
                i++
            }
            else -> {
                paragraph += line.trimEnd()
                i++
            }
        }
    }
    flush()
    return blocks
}

/** Inline markdown: **bold**, *italic*, `code` and [links](url) in underlined red. */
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
                        val label = text.substring(i + 1, close).ifBlank {
                            text.substring(close + 2, end).trim()
                        }
                        val url = text.substring(close + 2, end).trim()
                        val linkStyle = SpanStyle(
                            color = LeakColors.RedText,
                            textDecoration = TextDecoration.Underline,
                        )
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            withLink(
                                LinkAnnotation.Url(
                                    url = url,
                                    styles = TextLinkStyles(style = linkStyle),
                                ),
                            ) {
                                append(label)
                            }
                        } else {
                            withStyle(linkStyle) { append(label) }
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
            text[i] == '*' && i + 1 < text.length && !text[i + 1].isWhitespace() -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1 && !text[end - 1].isWhitespace()) {
                    withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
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
    val lineHeight = (sizes.body.value * 1.5f).sp
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val headingSize = when (block.level) {
                        1 -> (sizes.body.value + 4).sp
                        2 -> (sizes.body.value + 2).sp
                        3 -> (sizes.body.value + 1).sp
                        else -> sizes.body
                    }
                    Text(
                        text = block.text,
                        color = LeakColors.Text,
                        fontFamily = LeakFontFamily,
                        fontSize = headingSize,
                        fontWeight = FontWeight.Bold,
                        lineHeight = (headingSize.value * 1.35f).sp,
                    )
                }
                is MdBlock.Paragraph -> Text(
                    text = inlineMarkdown(block.text),
                    color = LeakColors.Text,
                    fontFamily = LeakFontFamily,
                    fontSize = sizes.body,
                    lineHeight = lineHeight,
                )
                is MdBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    block.items.forEachIndexed { index, item ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (block.ordered) "${index + 1}." else "-",
                                color = LeakColors.RedText,
                                fontFamily = LeakFontFamily,
                                fontSize = sizes.body,
                                lineHeight = lineHeight,
                                modifier = Modifier.width(24.dp),
                            )
                            Text(
                                text = inlineMarkdown(item),
                                color = LeakColors.Text,
                                fontFamily = LeakFontFamily,
                                fontSize = sizes.body,
                                lineHeight = lineHeight,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                is MdBlock.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(LeakColors.Red, RoundedCornerShape(2.dp)),
                    )
                    Text(
                        text = inlineMarkdown(block.text),
                        color = LeakColors.Muted,
                        fontFamily = LeakFontFamily,
                        fontSize = sizes.body,
                        lineHeight = lineHeight,
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Table -> MarkdownTable(block, sizes)
            }
        }
    }
}

@Composable
private fun MarkdownTable(table: MdBlock.Table, sizes: LeakTextSizes) {
    val columns = maxOf(table.header.size, table.rows.maxOfOrNull { it.size } ?: 0)
    if (columns == 0) return
    val colWidths = (0 until columns).map { col ->
        val longest = maxOf(
            table.header.getOrNull(col)?.length ?: 0,
            table.rows.maxOfOrNull { it.getOrNull(col)?.length ?: 0 } ?: 0,
        )
        (longest * 8 + 24).coerceIn(88, 240).dp
    }
    val lineHeight = (sizes.body.value * 1.45f).sp
    val shape = RoundedCornerShape(LeakRadiusRow)
    val dividerWidth = (columns - 1).coerceAtLeast(0).dp
    val tableWidth = colWidths.fold(0.dp) { acc, width -> acc + width } + dividerWidth
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        Column(
            modifier = Modifier
                .width(tableWidth)
                .clip(shape)
                .border(1.dp, LeakColors.Border, shape)
                .background(LeakColors.Surface),
        ) {
            TableRow(
                cells = (0 until columns).map { table.header.getOrElse(it) { "" } },
                widths = colWidths,
                header = true,
                sizes = sizes,
                lineHeight = lineHeight,
            )
            table.rows.forEach { row ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(LeakColors.Border),
                )
                TableRow(
                    cells = (0 until columns).map { row.getOrElse(it) { "" } },
                    widths = colWidths,
                    header = false,
                    sizes = sizes,
                    lineHeight = lineHeight,
                )
            }
        }
    }
}

@Composable
private fun TableRow(
    cells: List<String>,
    widths: List<androidx.compose.ui.unit.Dp>,
    header: Boolean,
    sizes: LeakTextSizes,
    lineHeight: androidx.compose.ui.unit.TextUnit,
) {
    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
        cells.forEachIndexed { index, cell ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(LeakColors.Border),
                )
            }
            val rendered = if (header) AnnotatedString(cell) else inlineMarkdown(cell)
            Text(
                text = rendered,
                color = if (header) LeakColors.RedText else LeakColors.Text,
                fontFamily = LeakFontFamily,
                fontSize = sizes.meta,
                fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
                lineHeight = lineHeight,
                modifier = Modifier
                    .width(widths.getOrElse(index) { 120.dp })
                    .padding(horizontal = 10.dp, vertical = 7.dp),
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
                onClick = { wrap = !wrap },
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
