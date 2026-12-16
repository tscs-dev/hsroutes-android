package me.zincbox.tscs.ui.component.richtext

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

// ── Public API ────────────────────────────────────────────────────

internal fun parseMarkdownBlocks(
    raw: String,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
): List<RichBlock> {
    val rawBlocks = parseRawBlocks(raw)
    return rawBlocks.map { it.toRichBlock(inlineCodeStyle, linkStyles, linkInteractionListener) }
}

// ── Raw Block Model (stage A) ─────────────────────────────────────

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

// ── Raw → Rich conversion (stage B) ──────────────────────────────

private fun RawBlock.toRichBlock(
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
): RichBlock = when (this) {
    is RawBlock.Heading -> RichBlock.Heading(
        level = level,
        text = renderInlineMarkdown(text, inlineCodeStyle, linkStyles, linkInteractionListener),
    )
    is RawBlock.Paragraph -> {
        parseStandaloneImage(text) ?: RichBlock.Paragraph(
            text = renderInlineMarkdown(text, inlineCodeStyle, linkStyles, linkInteractionListener),
        )
    }
    is RawBlock.CodeBlock -> RichBlock.CodeBlock(code = code, language = language)
    is RawBlock.ListBlock -> RichBlock.ListBlock(
        ordered = ordered,
        items = items.map { item ->
            RichListItem(
                marker = item.marker,
                blocks = item.blocks.map { it.toRichBlock(inlineCodeStyle, linkStyles, linkInteractionListener) },
            )
        },
    )
    is RawBlock.HorizontalRule -> RichBlock.HorizontalRule
}

// ── Block-Level Parsing ───────────────────────────────────────────

private val HEADING_RE = Regex("""^(#{1,6})\s+(.*)""")
private val UNORDERED_RE = Regex("""^[-*]\s+(.*)""")
private val ORDERED_RE = Regex("""^(\d+)\.\s+(.*)""")
private val HR_RE = Regex("""^([-*_])(?:\s*\1){2,}\s*$""")
private val FENCE_OPEN_RE = Regex("""^(`{3,}|~{3,})(.*)$""")
private const val FRONTMATTER_FENCE = "---"

private fun parseRawBlocks(raw: String): List<RawBlock> {
    val lines = raw.lines()
    var i = 0

    if (lines.isNotEmpty() && lines[0].trim() == FRONTMATTER_FENCE) {
        val closeIdx = (1 until lines.size).firstOrNull { lines[it].trim() == FRONTMATTER_FENCE }
        if (closeIdx != null) {
            i = closeIdx + 1
        }
    }

    val rootBlocks = mutableListOf<RawBlock>()
    val listStack = mutableListOf<ListFrame>()
    val paragraphBuffer = StringBuilder()
    var pendingHardBreak = false
    var hadBlankLine = false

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

    fun pushListItem(indent: Int, ordered: Boolean, markerText: String, contentIndent: Int) {
        flushParagraph()
        if (listStack.isEmpty()) {
            val block = RawBlock.ListBlock(ordered = ordered)
            rootBlocks.add(block)
            listStack.add(ListFrame(ordered, indent, contentIndent, block))
        } else {
            val top = listStack.last()
            if (indent >= top.baseIndent + 2) {
                val depth = listStack.size
                val effectiveMarker = if (ordered) markerText
                else UNORDERED_BULLETS[depth % UNORDERED_BULLETS.size]
                val subBlock = RawBlock.ListBlock(ordered = ordered)
                top.block.items.last().blocks.add(subBlock)
                val frame = ListFrame(ordered, indent, contentIndent, subBlock)
                listStack.add(frame)
                frame.block.items.add(RawListItem(effectiveMarker))
                return
            }
            while (listStack.isNotEmpty() && indent < listStack.last().baseIndent) {
                listStack.removeAt(listStack.lastIndex)
            }
            if (listStack.isEmpty()) {
                val block = RawBlock.ListBlock(ordered = ordered)
                rootBlocks.add(block)
                listStack.add(ListFrame(ordered, indent, contentIndent, block))
            } else {
                val target = listStack.last()
                if (target.ordered != ordered) {
                    listStack.removeAt(listStack.lastIndex)
                    val newBlock = RawBlock.ListBlock(ordered = ordered)
                    currentContainer().add(newBlock)
                    listStack.add(ListFrame(ordered, indent, contentIndent, newBlock))
                } else {
                    target.contentIndent = contentIndent
                }
            }
        }
        val currentDepth = listStack.size - 1
        val finalMarker = if (ordered) markerText
        else UNORDERED_BULLETS[currentDepth % UNORDERED_BULLETS.size]
        listStack.last().block.items.add(RawListItem(finalMarker))
    }

    while (i < lines.size) {
        val rawLine = lines[i]
        val (indent, afterIndent) = leadingIndent(rawLine)
        val trimmed = afterIndent.trim()

        if (inCodeBlock) {
            val isClosing = trimmed.length >= codeFenceLen && trimmed.all { it == codeFenceChar }
            if (isClosing) {
                currentContainer().add(RawBlock.CodeBlock(codeLines.joinToString("\n"), codeLanguage))
                codeLines.clear()
                inCodeBlock = false
            } else {
                codeLines.add(stripIndentColumns(rawLine, codeBaseIndent))
            }
            i++
            continue
        }

        if (trimmed.isEmpty()) { flushParagraph(); hadBlankLine = true; i++; continue }

        val fenceMatch = FENCE_OPEN_RE.matchEntire(trimmed)
        val validFence = fenceMatch != null &&
                !(fenceMatch.groupValues[1][0] == '`' && fenceMatch.groupValues[2].contains('`'))

        when {
            validFence -> {
                flushParagraph()
                if (hadBlankLine || indent < 2) popListFramesToIndent(indent)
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
                if (hadBlankLine || indent < 4) popListFramesToIndent(indent)
                hadBlankLine = false
                currentContainer().add(RawBlock.HorizontalRule)
            }
            HEADING_RE.matches(trimmed) -> {
                flushParagraph()
                if (hadBlankLine || indent < 4) popListFramesToIndent(indent)
                hadBlankLine = false
                val match = HEADING_RE.find(trimmed)!!
                currentContainer().add(RawBlock.Heading(match.groupValues[1].length, match.groupValues[2].trim()))
            }
            UNORDERED_RE.matches(afterIndent) -> {
                hadBlankLine = false
                val match = UNORDERED_RE.find(afterIndent)!!
                val prefixLen = afterIndent.length - match.groupValues[1].length
                pushListItem(indent, false, UNORDERED_BULLETS[0], indent + prefixLen)
                appendParagraphLine(match.groupValues[1])
            }
            ORDERED_RE.matches(afterIndent) -> {
                hadBlankLine = false
                val match = ORDERED_RE.find(afterIndent)!!
                val content = match.groupValues[2]
                val prefixLen = afterIndent.length - content.length
                pushListItem(indent, true, "${match.groupValues[1]}.", indent + prefixLen)
                appendParagraphLine(content)
            }
            else -> {
                if (hadBlankLine) popListFramesToIndent(indent)
                hadBlankLine = false
                appendParagraphLine(afterIndent)
            }
        }
        i++
    }

    if (inCodeBlock) {
        currentContainer().add(RawBlock.CodeBlock(codeLines.joinToString("\n"), codeLanguage))
    }
    flushParagraph()
    return rootBlocks
}

private fun parseStandaloneImage(raw: String): RichBlock.Image? {
    val text = raw.trim()
    if (!text.startsWith("![")) return null

    // 查找匹配的 ']'（正确跳过反斜杠转义）
    var depth = 0
    var closeBracket = -1
    var i = 1
    while (i < text.length) {
        when (text[i]) {
            '\\' -> i += 2
            '[' -> { depth++; i++ }
            ']' -> {
                depth--
                if (depth == 0) { closeBracket = i; break }
                i++
            }
            else -> i++
        }
    }
    if (closeBracket == -1) return null
    if (closeBracket + 1 >= text.length || text[closeBracket + 1] != '(') return null

    val dest = parseLinkDestination(text, closeBracket + 1) ?: return null
    val (rawUrl, afterParenIdx) = dest
    if (afterParenIdx != text.length) return null

    val safeSrc = sanitizeImageUrl(rawUrl) ?: return null
    val alt = text.substring(2, closeBracket).trim().ifEmpty { null }
    return RichBlock.Image(src = safeSrc, alt = alt)
}

// ── Inline Rendering ──────────────────────────────────────────────

private const val ESCAPABLE_CHARS = """\`*_{}[]()#+-.!"""

private sealed class InlineNode {
    var prev: InlineNode? = null
    var next: InlineNode? = null

    class Text(var content: String) : InlineNode()
    class Code(val content: String) : InlineNode()
    class Emph(val strong: Boolean, val head: InlineNode?, val tail: InlineNode?) : InlineNode()
    class Link(val url: String, val head: InlineNode?, val tail: InlineNode?) : InlineNode()
}

private class InlineList {
    var head: InlineNode? = null
    var tail: InlineNode? = null

    fun append(node: InlineNode) {
        node.prev = tail
        node.next = null
        if (tail == null) head = node else tail!!.next = node
        tail = node
    }

    fun remove(node: InlineNode) {
        val p = node.prev
        val n = node.next
        if (p == null) head = n else p.next = n
        if (n == null) tail = p else n.prev = p
        node.prev = null
        node.next = null
    }

    fun replaceWith(node: InlineNode, replacement: InlineNode) {
        val p = node.prev
        val n = node.next
        replacement.prev = p
        replacement.next = n
        if (p == null) head = replacement else p.next = replacement
        if (n == null) tail = replacement else n.prev = replacement
    }
}

private sealed class DelimEntry {
    var prev: DelimEntry? = null
    var next: DelimEntry? = null

    class Emph(
        val node: InlineNode.Text,
        val ch: Char,
        var length: Int,
        val origLength: Int,
        val canOpen: Boolean,
        val canClose: Boolean,
    ) : DelimEntry()

    class Bracket(
        val node: InlineNode.Text,
        val isImage: Boolean,
        var active: Boolean = true,
    ) : DelimEntry()
}

private class DelimStack {
    var top: DelimEntry? = null

    fun push(entry: DelimEntry) {
        entry.prev = top
        entry.next = null
        top?.next = entry
        top = entry
    }

    fun remove(entry: DelimEntry) {
        val p = entry.prev
        val n = entry.next
        if (p != null) p.next = n
        if (n != null) n.prev = p else top = p
        entry.prev = null
        entry.next = null
    }
}

internal fun renderInlineMarkdown(
    text: String,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
): AnnotatedString {
    val nodes = InlineList()
    val stack = DelimStack()
    val plainBuf = StringBuilder()

    fun flushPlain() {
        if (plainBuf.isNotEmpty()) {
            nodes.append(InlineNode.Text(plainBuf.toString()))
            plainBuf.clear()
        }
    }

    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            // 1. 反斜杠转义
            ch == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE_CHARS -> {
                plainBuf.append(text[i + 1])
                i += 2
            }

            // 2. 行内代码（最高优先级）
            ch == '`' -> {
                var tickCount = 0
                while (i + tickCount < text.length && text[i + tickCount] == '`') tickCount++
                val closeIdx = findClosingBackticks(text, i + tickCount, tickCount)
                if (closeIdx != -1) {
                    flushPlain()
                    val rawCode = text.substring(i + tickCount, closeIdx)
                    val normalized = if (rawCode.length >= 2 && rawCode.startsWith(' ') &&
                        rawCode.endsWith(' ') && !rawCode.all { it == ' ' }
                    ) rawCode.substring(1, rawCode.length - 1) else rawCode
                    nodes.append(InlineNode.Code(normalized))
                    i = closeIdx + tickCount
                } else {
                    repeat(tickCount) { plainBuf.append('`') }
                    i += tickCount
                }
            }

            // 3. 图片/链接起始 '[' 或 '!['
            ch == '!' && i + 1 < text.length && text[i + 1] == '[' -> {
                flushPlain()
                val marker = InlineNode.Text("![")
                nodes.append(marker)
                stack.push(DelimEntry.Bracket(marker, isImage = true))
                i += 2
            }
            ch == '[' -> {
                flushPlain()
                val marker = InlineNode.Text("[")
                nodes.append(marker)
                stack.push(DelimEntry.Bracket(marker, isImage = false))
                i++
            }

            // 4. 链接结束 ']'
            ch == ']' -> {
                flushPlain()
                i = lookForLinkOrImage(text, i, nodes, stack)
            }

            // 5. '*' 或 '_' 分隔符串
            ch == '*' || ch == '_' -> {
                flushPlain()
                var runLen = 0
                while (i + runLen < text.length && text[i + runLen] == ch) runLen++
                val (canOpen, canClose) = scanFlanking(text, i, i + runLen, ch)
                val delimNode = InlineNode.Text(text.substring(i, i + runLen))
                nodes.append(delimNode)
                if (canOpen || canClose) {
                    stack.push(DelimEntry.Emph(delimNode, ch, runLen, runLen, canOpen, canClose))
                }
                i += runLen
            }

            else -> {
                plainBuf.append(ch)
                i++
            }
        }
    }
    flushPlain()

    processEmphasis(nodes, stack, stackBottom = null)

    val builder = AnnotatedString.Builder()
    emitAnnotated(nodes.head, builder, inlineCodeStyle, linkStyles, linkInteractionListener)
    return builder.toAnnotatedString()
}

private fun scanFlanking(text: String, start: Int, end: Int, ch: Char): Pair<Boolean, Boolean> {
    val before = if (start > 0) text[start - 1] else ' '
    val after = if (end < text.length) text[end] else ' '
    val beforeWs = before.isWhitespace()
    val afterWs = after.isWhitespace()
    val beforePunct = !beforeWs && !before.isLetterOrDigit()
    val afterPunct = !afterWs && !after.isLetterOrDigit()
    val left = !afterWs && (!afterPunct || beforeWs || beforePunct)
    val right = !beforeWs && (!beforePunct || afterWs || afterPunct)
    return if (ch == '*') {
        left to right
    } else {
        (left && (!right || beforePunct)) to (right && (!left || afterPunct))
    }
}

private fun lookForLinkOrImage(
    text: String,
    bracketCloseIdx: Int,
    nodes: InlineList,
    stack: DelimStack,
): Int {
    var cur = stack.top
    while (cur != null && cur !is DelimEntry.Bracket) cur = cur.prev
    if (cur == null) {
        nodes.append(InlineNode.Text("]"))
        return bracketCloseIdx + 1
    }
    if (!cur.active) {
        stack.remove(cur)
        nodes.append(InlineNode.Text("]"))
        return bracketCloseIdx + 1
    }

    val dest = if (bracketCloseIdx + 1 < text.length && text[bracketCloseIdx + 1] == '(') {
        parseLinkDestination(text, bracketCloseIdx + 1)
    } else null

    if (dest == null) {
        stack.remove(cur)
        nodes.append(InlineNode.Text("]"))
        return bracketCloseIdx + 1
    }

    val (rawUrl, afterParenIdx) = dest
    val safeUrl = sanitizeLinkUrl(rawUrl)

    // 先处理 [ ... ] 内部的强调，stackBottom 为 cur
    processEmphasis(nodes, stack, stackBottom = cur)

    // 抽出 cur.node 之后的子节点区间作为 Link 的子节点
    val childHead = cur.node.next
    val childTail = if (childHead != null) nodes.tail else null
    if (childHead != null) {
        childHead.prev = null
        cur.node.next = null
        nodes.tail = cur.node
    }

    if (safeUrl != null) {
        // 行内图片保留原降级语义：若 alt 为空显示 "image"
        val finalHead = if (cur.isImage && childHead == null) InlineNode.Text("image") else childHead
        val finalTail = if (cur.isImage && childHead == null) finalHead else childTail
        nodes.replaceWith(cur.node, InlineNode.Link(safeUrl, finalHead, finalTail))
    } else {
        // URL 不安全：保留纯文本内容，丢弃链接
        if (childHead != null) {
            nodes.replaceWith(cur.node, childHead)
            nodes.tail = childTail
        } else {
            nodes.replaceWith(cur.node, InlineNode.Text(if (cur.isImage) "image" else ""))
        }
    }

    // 如果是链接（非图片），使栈中更早的 '[' 失活，禁止链接嵌套
    if (!cur.isImage) {
        var earlier = cur.prev
        while (earlier != null) {
            if (earlier is DelimEntry.Bracket && !earlier.isImage) earlier.active = false
            earlier = earlier.prev
        }
    }
    stack.remove(cur)
    return afterParenIdx
}

/** 支持 <url> 与括号配平的 (url) 解析，允许 \( \) 转义 */
private fun parseLinkDestination(text: String, openParenIdx: Int): Pair<String, Int>? {
    var i = openParenIdx + 1
    while (i < text.length && text[i].isWhitespace()) i++
    if (i >= text.length) return null

    if (text[i] == '<') {
        val sb = StringBuilder()
        i++
        while (i < text.length && text[i] != '>') {
            if (text[i] == '\\' && i + 1 < text.length) {
                sb.append(text[i + 1]); i += 2
            } else if (text[i] == '\n') {
                return null
            } else {
                sb.append(text[i]); i++
            }
        }
        if (i >= text.length || text[i] != '>') return null
        i++
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length || text[i] != ')') return null
        return sb.toString().trim() to (i + 1)
    }

    val sb = StringBuilder()
    var parenDepth = 1
    while (i < text.length) {
        val c = text[i]
        when {
            c == '\\' && i + 1 < text.length -> {
                sb.append(text[i + 1]); i += 2
            }
            c == '(' -> { parenDepth++; sb.append(c); i++ }
            c == ')' -> {
                parenDepth--
                if (parenDepth == 0) return sb.toString().trim() to (i + 1)
                sb.append(c); i++
            }
            c.isWhitespace() -> {
                while (i < text.length && text[i].isWhitespace()) i++
                return if (i < text.length && text[i] == ')' && parenDepth == 1) {
                    sb.toString().trim() to (i + 1)
                } else null
            }
            else -> { sb.append(c); i++ }
        }
    }
    return null
}

private fun processEmphasis(nodes: InlineList, stack: DelimStack, stackBottom: DelimEntry?) {
    // openersBottom[ch][mod3][closerCanOpen] -> 剪枝下界，保证严格 O(n)
    val openersBottom = mutableMapOf<Int, DelimEntry?>()
    var closer = if (stackBottom == null) {
        var bottom = stack.top
        while (bottom?.prev != null) bottom = bottom.prev
        bottom
    } else {
        stackBottom.next
    }

    while (closer != null) {
        if (closer !is DelimEntry.Emph || !closer.canClose) {
            closer = closer.next
            continue
        }
        val key = (closer.ch.code shl 3) or ((closer.origLength % 3) shl 1) or (if (closer.canOpen) 1 else 0)
        val stopAt = openersBottom[key] ?: stackBottom

        var opener = closer.prev
        var found: DelimEntry.Emph? = null
        while (opener != null && opener != stopAt) {
            if (opener is DelimEntry.Emph && opener.canOpen && opener.ch == closer.ch) {
                val sumDiv3 = (opener.canClose || closer.canOpen) &&
                        (opener.origLength + closer.origLength) % 3 == 0 &&
                        (opener.origLength % 3 != 0 || closer.origLength % 3 != 0)
                if (!sumDiv3) {
                    found = opener
                    break
                }
            }
            opener = opener.prev
        }

        if (found == null) {
            openersBottom[key] = closer.prev
            val nextCloser = closer.next
            if (!closer.canOpen) stack.remove(closer)
            closer = nextCloser
            continue
        }

        val use = if (found.length >= 2 && closer.length >= 2) 2 else 1
        found.length -= use
        closer.length -= use
        found.node.content = found.node.content.dropLast(use)
        closer.node.content = closer.node.content.dropLast(use)

        // 把 found.node 和 closer.node 之间的节点抽成 Emph 节点
        val firstInside = found.node.next
        val lastInside = closer.node.prev
        val emphHead: InlineNode?
        val emphTail: InlineNode?
        if (firstInside != null && firstInside !== closer.node && lastInside != null) {
            firstInside.prev = null
            lastInside.next = null
            found.node.next = closer.node
            closer.node.prev = found.node
            emphHead = firstInside
            emphTail = lastInside
        } else {
            emphHead = null
            emphTail = null
        }

        val emphNode = InlineNode.Emph(strong = use == 2, head = emphHead, tail = emphTail)
        // 插入到 found.node 之后、closer.node 之前
        emphNode.prev = found.node
        emphNode.next = closer.node
        found.node.next = emphNode
        closer.node.prev = emphNode

        // 移除夹在 found 和 closer 之间的未匹配分隔符
        var mid = found.next
        while (mid != null && mid !== closer) {
            val nextMid = mid.next
            stack.remove(mid)
            mid = nextMid
        }

        if (found.length == 0) {
            nodes.remove(found.node)
            stack.remove(found)
        }
        if (closer.length == 0) {
            val nextCloser = closer.next
            nodes.remove(closer.node)
            stack.remove(closer)
            closer = nextCloser
        }
    }

    // 清理 stackBottom 之上的残留分隔符
    while (stack.top != null && stack.top !== stackBottom) {
        stack.remove(stack.top!!)
    }
}

private fun emitAnnotated(
    head: InlineNode?,
    out: AnnotatedString.Builder,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
) {
    var cur = head
    while (cur != null) {
        when (cur) {
            is InlineNode.Text -> out.append(cur.content)
            is InlineNode.Code -> out.withStyle(inlineCodeStyle) { append(cur.content) }
            is InlineNode.Emph -> {
                // In Mi Sans Bold is actually quite thin, bump it up
                val style = if (cur.strong) SpanStyle(fontWeight = FontWeight.ExtraBold)
                else SpanStyle(fontStyle = FontStyle.Italic)
                out.withStyle(style) {
                    emitAnnotated(cur.head, out, inlineCodeStyle, linkStyles, linkInteractionListener)
                }
            }
            is InlineNode.Link -> {
                out.pushLink(LinkAnnotation.Url(cur.url, linkStyles, linkInteractionListener))
                emitAnnotated(cur.head, out, inlineCodeStyle, linkStyles, linkInteractionListener)
                out.pop()
            }
        }
        cur = cur.next
    }
}

// ── Link parsing helper ───────────────────────────────────────────

private data class LinkParseResult(val text: String, val url: String, val endIndex: Int)

private fun tryParseLink(text: String, bracketStart: Int): LinkParseResult? {
    if (bracketStart >= text.length || text[bracketStart] != '[') return null
    val closeBracket = findMatchingBracket(text, bracketStart)
    if (closeBracket == -1) return null
    val afterBracket = closeBracket + 1
    if (afterBracket >= text.length || text[afterBracket] != '(') return null
    val closeParen = text.indexOf(')', afterBracket + 1)
    if (closeParen == -1) return null
    val linkText = text.substring(bracketStart + 1, closeBracket)
    val url = text.substring(afterBracket + 1, closeParen).trim()
    return LinkParseResult(linkText, url, closeParen + 1)
}

private fun findMatchingBracket(text: String, openPos: Int): Int {
    var depth = 0
    for (j in openPos until text.length) {
        when (text[j]) {
            '[' -> depth++
            ']' -> { depth--; if (depth == 0) return j }
            '\\' -> if (j + 1 < text.length) continue
        }
    }
    return -1
}

private fun findClosingBackticks(text: String, start: Int, targetCount: Int): Int {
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

// ── Indentation utilities ─────────────────────────────────────────

private fun leadingIndent(line: String): Pair<Int, String> {
    var col = 0; var idx = 0
    while (idx < line.length) {
        when (line[idx]) {
            ' ' -> { col++; idx++ }
            '\t' -> { col += 4 - (col % 4); idx++ }
            else -> break
        }
    }
    return col to line.substring(idx)
}

private fun stripIndentColumns(line: String, columnsToStrip: Int): String {
    var col = 0; var idx = 0
    while (idx < line.length && col < columnsToStrip) {
        when (line[idx]) {
            ' ' -> { col++; idx++ }
            '\t' -> {
                val nextStop = col + (4 - (col % 4))
                if (nextStop > columnsToStrip) return " ".repeat(nextStop - columnsToStrip) + line.substring(idx + 1)
                col = nextStop; idx++
            }
            else -> break
        }
    }
    return line.substring(idx)
}
