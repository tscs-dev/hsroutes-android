package me.zincbox.tscs.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lightweight Markdown renderer for Jetpack Compose using [AnnotatedString].
 *
 * Supported syntax:
 * - Headings (`#` through `######`, rendered with visual hierarchy)
 * - Paragraphs with soft wrap and hard line breaks (two trailing spaces)
 * - Nested & multi-line unordered (`-`, `*`) and ordered (`1.`, `2.`) lists
 * - Fenced code blocks (```` ``` ```` / `~~~` with optional language label)
 * - Bold (`**text**` / `__text__`), italic (`*text*` / `_text_`), nested emphasis
 * - Inline code (`` `code` ``, ```` `` `code` `` ````) & backslash escapes (`\*`, `\_`, `` \` ``)
 * - Horizontal rules (`---`, `***`, `___`)
 * - YAML frontmatter (detected and skipped)
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val inlineCodeStyle = remember(inlineCodeBg) {
        SpanStyle(
            fontFamily = FontFamily.Monospace,
            background = inlineCodeBg,
        )
    }

    val document = remember(markdown, inlineCodeStyle) {
        parseMarkdownDocument(markdown, inlineCodeStyle)
    }

    MarkdownBlockList(
        blocks = document.blocks,
        modifier = modifier,
    )
}

// ── Immutable UI Models ───────────────────────────────────────────

@Immutable
private data class MarkdownDocument(
    val blocks: List<MdBlock>,
)

@Immutable
private sealed interface MdBlock {
    data class Heading(val level: Int, val text: AnnotatedString) : MdBlock
    data class Paragraph(val text: AnnotatedString) : MdBlock
    data class CodeBlock(val code: String, val language: String?) : MdBlock
    data class ListBlock(
        val ordered: Boolean,
        val items: List<ListItem>,
    ) : MdBlock
    data object HorizontalRule : MdBlock
}

@Immutable
private data class ListItem(
    val marker: String,
    val blocks: List<MdBlock>,
)

// ── UI Rendering & UX Spacing ─────────────────────────────────────

@Composable
private fun MarkdownBlockList(
    blocks: List<MdBlock>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                Spacer(
                    modifier = Modifier.height(
                        spacingBetween(prev = blocks[index - 1], next = block),
                    ),
                )
            }
            RenderBlock(block = block, listDepth = 0)
        }
    }
}

@Composable
private fun RenderBlock(
    block: MdBlock,
    listDepth: Int,
) {
    when (block) {
        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.titleLarge
                2 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }
            Text(
                text = block.text,
                style = style,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        is MdBlock.Paragraph -> {
            Text(
                text = block.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        is MdBlock.CodeBlock -> {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (!block.language.isNullOrBlank()) {
                        Text(
                            text = block.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Text(
                        text = block.code,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    )
                }
            }
        }

        is MdBlock.ListBlock -> {
            AlignedListLayout(
                items = block.items,
                ordered = block.ordered,
                markerColor = MaterialTheme.colorScheme.onSurfaceVariant,
                markerStyle = MaterialTheme.typography.bodyMedium,
                itemSpacing = 6.dp,
                markerGap = 8.dp,
            ) { itemBlocks ->
                itemBlocks.forEachIndexed { idx, child ->
                    if (idx > 0) {
                        val gap = if (child is MdBlock.ListBlock) 4.dp else 6.dp
                        Spacer(modifier = Modifier.height(gap))
                    }
                    RenderBlock(
                        block = child,
                        listDepth = listDepth + 1,
                    )
                }
            }
        }

        is MdBlock.HorizontalRule -> {
            HorizontalDivider()
        }
    }
}

/**
 * Single-pass two-column table layout for list blocks:
 * - Column 1 (Marker): sized to the widest marker in the group; ordered markers are right-aligned.
 * - Column 2 (Content): occupies remaining width; nested lists inherit alignment naturally.
 * - Rows align marker & content via [FirstBaseline].
 */
@Composable
private fun AlignedListLayout(
    items: List<ListItem>,
    ordered: Boolean,
    markerColor: Color,
    markerStyle: TextStyle,
    itemSpacing: Dp,
    markerGap: Dp,
    modifier: Modifier = Modifier,
    renderItemBlocks: @Composable (List<MdBlock>) -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            items.forEach { item ->
                if (ordered) {
                    Row {
                        Text(
                            text = item.marker.removeSuffix("."),
                            style = markerStyle.copy(fontFeatureSettings = "\"tnum\", \"kern\" 0"),
                            color = markerColor,
                            softWrap = false,
                        )
                        Text(
                            text = ".",
                            style = markerStyle,
                            color = markerColor,
                            softWrap = false,
                        )
                    }
                } else {
                    Text(
                        text = item.marker,
                        style = markerStyle,
                        color = markerColor,
                        softWrap = false,
                    )
                }
                Column {
                    renderItemBlocks(item.blocks)
                }
            }
        },
    ) { measurables, constraints ->
        val count = items.size
        if (count == 0) {
            return@Layout layout(0, 0) {}
        }

        val gapPx = markerGap.roundToPx()
        val spacingPx = itemSpacing.roundToPx()

        val markerConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val markerPlaceables = List(count) { idx ->
            measurables[idx * 2].measure(markerConstraints)
        }
        val markerColWidth = markerPlaceables.maxOf { it.width }

        val contentMaxWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - markerColWidth - gapPx).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val contentConstraints = constraints.copy(
            minWidth = 0,
            maxWidth = contentMaxWidth,
            minHeight = 0,
        )
        val contentPlaceables = List(count) { idx ->
            measurables[idx * 2 + 1].measure(contentConstraints)
        }

        val totalWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            markerColWidth + gapPx + contentPlaceables.maxOf { it.width }
        }

        val rowHeights = IntArray(count)
        var totalHeight = 0
        for (idx in 0 until count) {
            val h = maxOf(markerPlaceables[idx].height, contentPlaceables[idx].height)
            rowHeights[idx] = h
            totalHeight += h
            if (idx < count - 1) totalHeight += spacingPx
        }

        layout(totalWidth, totalHeight) {
            var y = 0
            for (idx in 0 until count) {
                val marker = markerPlaceables[idx]
                val content = contentPlaceables[idx]

                val markerX = if (ordered) {
                    markerColWidth - marker.width
                } else {
                    (markerColWidth - marker.width) / 2
                }

                val markerBaseline = marker[FirstBaseline]
                val contentBaseline = content[FirstBaseline]
                val markerYOffset = if (
                    markerBaseline != AlignmentLine.Unspecified &&
                    contentBaseline != AlignmentLine.Unspecified
                ) {
                    (contentBaseline - markerBaseline).coerceAtLeast(0)
                } else {
                    0
                }

                marker.placeRelative(x = markerX, y = y + markerYOffset)
                content.placeRelative(x = markerColWidth + gapPx, y = y)
                y += rowHeights[idx] + spacingPx
            }
        }
    }
}

private fun spacingBetween(prev: MdBlock, next: MdBlock): Dp = when {
    prev is MdBlock.Heading && next is MdBlock.Heading -> 6.dp
    prev is MdBlock.HorizontalRule || next is MdBlock.HorizontalRule -> 14.dp
    next is MdBlock.Heading -> when (next.level) {
        1 -> 20.dp
        2 -> 16.dp
        else -> 12.dp
    }
    prev is MdBlock.Heading -> 4.dp
    prev is MdBlock.CodeBlock || next is MdBlock.CodeBlock -> 10.dp
    prev is MdBlock.ListBlock || next is MdBlock.ListBlock -> 10.dp
    else -> 10.dp
}

// ── Block-Level Parsing (Stage A -> Stage B) ──────────────────────

private sealed interface RawBlock {
    data class Heading(val level: Int, val text: String) : RawBlock
    data class Paragraph(val text: String) : RawBlock
    data class CodeBlock(val code: String, val language: String?) : RawBlock
    data class ListBlock(
        val ordered: Boolean,
        val items: MutableList<RawListItem> = mutableListOf(),
    ) : RawBlock
    data object HorizontalRule : RawBlock
}

private class RawListItem(
    val marker: String,
    val blocks: MutableList<RawBlock> = mutableListOf(),
)

private class ListFrame(
    val ordered: Boolean,
    val baseIndent: Int,
    var contentIndent: Int,
    val block: RawBlock.ListBlock,
)

private val HEADING_RE = Regex("""^(#{1,6})\s+(.*)""")
private val UNORDERED_RE = Regex("""^[-*]\s+(.*)""")
private val ORDERED_RE = Regex("""^(\d+)\.\s+(.*)""")
private val HR_RE = Regex("""^([-*_])(?:\s*\1){2,}\s*$""")
private val FENCE_OPEN_RE = Regex("""^(`{3,}|~{3,})(.*)$""")
private val UNORDERED_BULLETS = arrayOf("•", "◦", "▪")
private const val FRONTMATTER_FENCE = "---"

private fun parseMarkdownDocument(
    raw: String,
    inlineCodeStyle: SpanStyle,
): MarkdownDocument {
    val rawBlocks = parseRawBlocks(raw)
    return MarkdownDocument(
        blocks = rawBlocks.map { it.toMdBlock(inlineCodeStyle) },
    )
}

private fun RawBlock.toMdBlock(inlineCodeStyle: SpanStyle): MdBlock = when (this) {
    is RawBlock.Heading -> MdBlock.Heading(
        level = level,
        text = renderInlineStyles(text, inlineCodeStyle),
    )
    is RawBlock.Paragraph -> MdBlock.Paragraph(
        text = renderInlineStyles(text, inlineCodeStyle),
    )
    is RawBlock.CodeBlock -> MdBlock.CodeBlock(
        code = code,
        language = language,
    )
    is RawBlock.ListBlock -> MdBlock.ListBlock(
        ordered = ordered,
        items = items.map { item ->
            ListItem(
                marker = item.marker,
                blocks = item.blocks.map { it.toMdBlock(inlineCodeStyle) },
            )
        },
    )
    is RawBlock.HorizontalRule -> MdBlock.HorizontalRule
}

private fun parseRawBlocks(raw: String): List<RawBlock> {
    val lines = raw.lines()
    var i = 0

    // Skip YAML frontmatter
    if (lines.isNotEmpty() && lines[0].trim() == FRONTMATTER_FENCE) {
        i = 1
        while (i < lines.size && lines[i].trim() != FRONTMATTER_FENCE) i++
        if (i < lines.size) i++ // skip closing ---
    }

    val rootBlocks = mutableListOf<RawBlock>()
    val listStack = mutableListOf<ListFrame>()
    val paragraphBuffer = StringBuilder()
    var pendingHardBreak = false
    var hadBlankLine = false

    // Fenced code block state
    var inCodeBlock = false
    var codeFenceChar = '`'
    var codeFenceLen = 3
    var codeBaseIndent = 0
    var codeLanguage: String? = null
    val codeLines = mutableListOf<String>()

    fun currentContainer(): MutableList<RawBlock> =
        if (listStack.isEmpty()) rootBlocks else listStack.last().block.items.last().blocks

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            currentContainer().add(RawBlock.Paragraph(paragraphBuffer.toString()))
            paragraphBuffer.clear()
        }
        pendingHardBreak = false
    }

    fun appendParagraphLine(rawAfterIndent: String) {
        val hasHardBreak = rawAfterIndent.endsWith("  ")
        val content = rawAfterIndent.trimEnd()
        if (content.isNotEmpty()) {
            if (paragraphBuffer.isNotEmpty()) {
                paragraphBuffer.append(if (pendingHardBreak) '\n' else ' ')
            }
            paragraphBuffer.append(content)
            pendingHardBreak = hasHardBreak
        }
    }

    fun popListFramesToIndent(indent: Int) {
        while (listStack.isNotEmpty() && indent < listStack.last().contentIndent) {
            listStack.removeAt(listStack.lastIndex)
        }
    }

    fun pushListItem(
        indent: Int,
        ordered: Boolean,
        markerText: String,
        contentIndent: Int,
    ) {
        flushParagraph()

        if (listStack.isEmpty()) {
            val block = RawBlock.ListBlock(ordered = ordered)
            rootBlocks.add(block)
            listStack.add(ListFrame(ordered, indent, contentIndent, block))
        } else {
            val top = listStack.last()
            if (indent >= top.baseIndent + 2) {
                // Nested sub-list attached to current list item
                val depth = listStack.size
                val effectiveMarker = if (ordered) {
                    markerText
                } else {
                    UNORDERED_BULLETS[depth % UNORDERED_BULLETS.size]
                }
                val subBlock = RawBlock.ListBlock(ordered = ordered)
                top.block.items.last().blocks.add(subBlock)
                val frame = ListFrame(ordered, indent, contentIndent, subBlock)
                listStack.add(frame)
                frame.block.items.add(RawListItem(effectiveMarker))
                return
            }

            // Return to matching outer level
            while (listStack.size > 1 && indent < listStack.last().baseIndent) {
                listStack.removeAt(listStack.lastIndex)
            }
            val target = listStack.last()
            if (target.ordered != ordered) {
                // Switching between ordered & unordered at same level
                listStack.removeAt(listStack.lastIndex)
                val newBlock = RawBlock.ListBlock(ordered = ordered)
                currentContainer().add(newBlock)
                listStack.add(ListFrame(ordered, indent, contentIndent, newBlock))
            } else {
                target.contentIndent = contentIndent
            }
        }

        val currentDepth = listStack.size - 1
        val finalMarker = if (ordered) {
            markerText
        } else {
            UNORDERED_BULLETS[currentDepth % UNORDERED_BULLETS.size]
        }
        listStack.last().block.items.add(RawListItem(finalMarker))
    }

    while (i < lines.size) {
        val rawLine = lines[i]
        val (indent, afterIndent) = leadingIndent(rawLine)
        val trimmed = afterIndent.trim()

        // Inside fenced code block
        if (inCodeBlock) {
            val isClosing = trimmed.length >= codeFenceLen && trimmed.all { it == codeFenceChar }
            if (isClosing) {
                currentContainer().add(
                    RawBlock.CodeBlock(
                        code = codeLines.joinToString("\n"),
                        language = codeLanguage,
                    ),
                )
                codeLines.clear()
                inCodeBlock = false
            } else {
                codeLines.add(stripIndentColumns(rawLine, codeBaseIndent))
            }
            i++
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            hadBlankLine = true
            i++
            continue
        }

        // Check block-level constructs
        val fenceMatch = FENCE_OPEN_RE.matchEntire(trimmed)
        val validFence = fenceMatch != null &&
                !(fenceMatch.groupValues[1][0] == '`' && fenceMatch.groupValues[2].contains('`'))

        when {
            validFence -> {
                flushParagraph()
                if (hadBlankLine || indent < 2) {
                    popListFramesToIndent(indent)
                }
                hadBlankLine = false
                val fence = fenceMatch!!.groupValues[1]
                val info = fenceMatch.groupValues[2].trim()
                inCodeBlock = true
                codeFenceChar = fence[0]
                codeFenceLen = fence.length
                codeBaseIndent = indent
                codeLanguage = info.ifEmpty { null }
                codeLines.clear()
            }

            HR_RE.matches(trimmed) -> {
                flushParagraph()
                listStack.clear()
                hadBlankLine = false
                rootBlocks.add(RawBlock.HorizontalRule)
            }

            HEADING_RE.matches(trimmed) -> {
                flushParagraph()
                listStack.clear()
                hadBlankLine = false
                val match = HEADING_RE.find(trimmed)!!
                val level = match.groupValues[1].length
                val content = match.groupValues[2].trim()
                rootBlocks.add(RawBlock.Heading(level, content))
            }

            UNORDERED_RE.matches(afterIndent) -> {
                hadBlankLine = false
                val match = UNORDERED_RE.find(afterIndent)!!
                val prefixLen = afterIndent.length - match.groupValues[1].length
                val content = match.groupValues[1]
                pushListItem(
                    indent = indent,
                    ordered = false,
                    markerText = UNORDERED_BULLETS[0],
                    contentIndent = indent + prefixLen,
                )
                appendParagraphLine(content)
            }

            ORDERED_RE.matches(afterIndent) -> {
                hadBlankLine = false
                val match = ORDERED_RE.find(afterIndent)!!
                val numStr = match.groupValues[1]
                val content = match.groupValues[2]
                val prefixLen = afterIndent.length - content.length
                pushListItem(
                    indent = indent,
                    ordered = true,
                    markerText = "$numStr.",
                    contentIndent = indent + prefixLen,
                )
                appendParagraphLine(content)
            }

            else -> {
                if (hadBlankLine) {
                    popListFramesToIndent(indent)
                }
                hadBlankLine = false
                appendParagraphLine(afterIndent)
            }
        }
        i++
    }

    if (inCodeBlock) {
        currentContainer().add(
            RawBlock.CodeBlock(
                code = codeLines.joinToString("\n"),
                language = codeLanguage,
            ),
        )
    }
    flushParagraph()
    return rootBlocks
}

private fun leadingIndent(line: String): Pair<Int, String> {
    var col = 0
    var idx = 0
    while (idx < line.length) {
        when (line[idx]) {
            ' ' -> {
                col++
                idx++
            }
            '\t' -> {
                col += 4 - (col % 4)
                idx++
            }
            else -> break
        }
    }
    return col to line.substring(idx)
}

private fun stripIndentColumns(line: String, columnsToStrip: Int): String {
    var col = 0
    var idx = 0
    while (idx < line.length && col < columnsToStrip) {
        when (line[idx]) {
            ' ' -> {
                col++
                idx++
            }
            '\t' -> {
                val nextStop = col + (4 - (col % 4))
                if (nextStop > columnsToStrip) {
                    // Partially consumed tab expands remaining spaces
                    val remainingSpaces = " ".repeat(nextStop - columnsToStrip)
                    return remainingSpaces + line.substring(idx + 1)
                }
                col = nextStop
                idx++
            }
            else -> break
        }
    }
    return line.substring(idx)
}

// ── Inline Style Recursive Scanner (Stage B) ──────────────────────

private const val ESCAPABLE_CHARS = """\`*_{}[]()#+-.!"""

private fun renderInlineStyles(
    text: String,
    inlineCodeStyle: SpanStyle,
): AnnotatedString {
    val builder = AnnotatedString.Builder()
    parseInlineSegment(
        text = text,
        start = 0,
        stopDelimiter = null,
        out = builder,
        inlineCodeStyle = inlineCodeStyle,
    )
    return builder.toAnnotatedString()
}

/**
 * Recursive character scanner for inline code, bold, italic, and backslash escapes.
 *
 * @return index right after the matched [stopDelimiter], or -1 if [stopDelimiter] was not closed.
 */
private fun parseInlineSegment(
    text: String,
    start: Int,
    stopDelimiter: String?,
    out: AnnotatedString.Builder,
    inlineCodeStyle: SpanStyle,
): Int {
    var i = start
    while (i < text.length) {
        // Check closing delimiter first
        if (stopDelimiter != null &&
            text.startsWith(stopDelimiter, i) &&
            i > start &&
            !text[i - 1].isWhitespace()
        ) {
            val afterClose = i + stopDelimiter.length
            val validUnderscoreClose = stopDelimiter[0] != '_' ||
                    afterClose >= text.length ||
                    !text[afterClose].isLetterOrDigit()
            if (validUnderscoreClose) {
                return afterClose
            }
        }

        val ch = text[i]
        when {
            // 1. Backslash escapes
            ch == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE_CHARS -> {
                out.append(text[i + 1])
                i += 2
            }

            // 2. Inline code spans (higher precedence than emphasis, no recursion inside)
            ch == '`' -> {
                var tickCount = 0
                while (i + tickCount < text.length && text[i + tickCount] == '`') tickCount++
                val closeIdx = findClosingBackticks(text, i + tickCount, tickCount)
                if (closeIdx != -1) {
                    val rawCode = text.substring(i + tickCount, closeIdx)
                    val normalized = if (
                        rawCode.length >= 2 &&
                        rawCode.startsWith(' ') &&
                        rawCode.endsWith(' ') &&
                        !rawCode.all { it == ' ' }
                    ) {
                        rawCode.substring(1, rawCode.length - 1)
                    } else {
                        rawCode
                    }
                    out.withStyle(inlineCodeStyle) {
                        append(normalized)
                    }
                    i = closeIdx + tickCount
                } else {
                    repeat(tickCount) { out.append('`') }
                    i += tickCount
                }
            }

            // 3. Emphasis (* or _)
            ch == '*' || ch == '_' -> {
                val prevIsWord = ch == '_' && i > 0 && text[i - 1].isLetterOrDigit()
                var runLen = 0
                while (i + runLen < text.length && text[i + runLen] == ch) runLen++

                val delimLen = if (runLen >= 2) 2 else 1
                val delim = ch.toString().repeat(delimLen)
                val afterOpen = i + delimLen
                val canOpen = !prevIsWord &&
                        afterOpen < text.length &&
                        !text[afterOpen].isWhitespace()

                if (canOpen) {
                    val inner = AnnotatedString.Builder()
                    val endIdx = parseInlineSegment(
                        text = text,
                        start = afterOpen,
                        stopDelimiter = delim,
                        out = inner,
                        inlineCodeStyle = inlineCodeStyle,
                    )
                    if (endIdx != -1) {
                        val style = if (delimLen == 2) {
                            SpanStyle(fontWeight = FontWeight.Bold)
                        } else {
                            SpanStyle(fontStyle = FontStyle.Italic)
                        }
                        out.withStyle(style) {
                            append(inner.toAnnotatedString())
                        }
                        i = endIdx
                        continue
                    }
                    // Unclosed opening delimiter: emit literally and continue past it
                    out.append(delim)
                    i += delimLen
                } else {
                    // Cannot open emphasis (e.g. "2 * 3" or "foo_bar"): emit full run literally
                    repeat(runLen) { out.append(ch) }
                    i += runLen
                }
            }

            else -> {
                out.append(ch)
                i++
            }
        }
    }

    return if (stopDelimiter == null) i else -1
}

private fun findClosingBackticks(
    text: String,
    start: Int,
    targetCount: Int,
): Int {
    var i = start
    while (i < text.length) {
        if (text[i] == '`') {
            var count = 0
            while (i + count < text.length && text[i + count] == '`') count++
            if (count == targetCount) return i
            i += count
        } else {
            i++
        }
    }
    return -1
}