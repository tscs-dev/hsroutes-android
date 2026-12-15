package me.zincbox.tscs.ui.component.richtext

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlHandler
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlParser

// ── Public API ────────────────────────────────────────────────────

internal fun parseHtmlBlocks(
    html: String,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
): List<RichBlock> {
    val tree = buildHtmlTree(html)
    val body = findBody(tree) ?: tree
    return convertChildrenToBlocks(body, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth = 0)
}

private fun convertChildrenToBlocks(
    parent: HtmlNode.Element,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
    listDepth: Int = 0,
): List<RichBlock> {
    val blocks = mutableListOf<RichBlock>()
    val inlineBuffer = mutableListOf<HtmlNode>()

    fun flushInline() {
        if (inlineBuffer.isEmpty()) return
        emitParagraphAndInlineImages(
            nodes = inlineBuffer,
            blocks = blocks,
            inlineCodeStyle = inlineCodeStyle,
            linkStyles = linkStyles,
            linkInteractionListener = linkInteractionListener,
        )
        inlineBuffer.clear()
    }

    for (child in parent.children) {
        when {
            child is HtmlNode.Text -> inlineBuffer.add(child)
            child is HtmlNode.Element && child.tag in BLOCK_TAGS -> {
                flushInline()
                convertBlockElement(child, blocks, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth)
            }
            child is HtmlNode.Element && child.tag in INLINE_TAGS -> inlineBuffer.add(child)
            child is HtmlNode.Element -> {
                if (hasBlockChildren(child)) {
                    flushInline()
                    blocks.addAll(
                        convertChildrenToBlocks(child, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth),
                    )
                } else {
                    inlineBuffer.add(child)
                }
            }
        }
    }
    flushInline()
    return blocks
}

private fun convertBlockElement(
    element: HtmlNode.Element,
    blocks: MutableList<RichBlock>,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
    listDepth: Int,
) {
    when (element.tag) {
        "p" -> convertParagraphElement(element, blocks, inlineCodeStyle, linkStyles, linkInteractionListener)

        "h1", "h2", "h3", "h4", "h5", "h6" -> {
            val level = element.tag[1].digitToInt()
            val text = renderInlineChildren(element, inlineCodeStyle, linkStyles, linkInteractionListener)
            if (text.isNotBlank()) blocks.add(RichBlock.Heading(level, text))
        }

        "pre" -> {
            val codeEl = element.children.firstOrNull {
                it is HtmlNode.Element && it.tag == "code"
            } as? HtmlNode.Element
            val source = codeEl ?: element
            val language = codeEl?.attributes?.get("class")
                ?.removePrefix("language-")?.takeIf { it.isNotBlank() }
            val code = collectRawText(source)
            blocks.add(RichBlock.CodeBlock(code = code.trimEnd('\n'), language = language))
        }

        "hr" -> blocks.add(RichBlock.HorizontalRule)

        "img" -> buildImageBlock(element)?.let { blocks.add(it) }

        "figure" -> {
            val imgElement = findDescendant(element, "img")
            if (imgElement != null) {
                buildImageBlock(imgElement)?.let { blocks.add(it) }
            } else {
                blocks.addAll(
                    convertChildrenToBlocks(element, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth),
                )
            }
        }

        "ul" -> convertList(element, ordered = false, listDepth, blocks, inlineCodeStyle, linkStyles, linkInteractionListener)
        "ol" -> convertList(element, ordered = true, listDepth, blocks, inlineCodeStyle, linkStyles, linkInteractionListener)

        "blockquote" -> {
            val children = convertChildrenToBlocks(element, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth)
            if (children.isNotEmpty()) blocks.add(RichBlock.Blockquote(children))
        }

        "div", "section", "article", "header", "footer", "main", "nav" -> {
            val bannerVariant = parseBannerClass(element.attributes["class"])
            val children = convertChildrenToBlocks(element, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth)
            if (bannerVariant != null) {
                if (children.isNotEmpty()) blocks.add(RichBlock.Banner(bannerVariant, children))
            } else {
                blocks.addAll(children)
            }
        }

        "li" -> blocks.addAll(
            convertChildrenToBlocks(element, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth),
        )

        "table" -> {
            val rows = collectTableText(element)
            if (rows.isNotBlank()) {
                blocks.add(RichBlock.CodeBlock(code = rows, language = null))
            }
        }

        else -> blocks.addAll(
            convertChildrenToBlocks(element, inlineCodeStyle, linkStyles, linkInteractionListener, listDepth),
        )
    }
}

private fun convertParagraphElement(
    p: HtmlNode.Element,
    blocks: MutableList<RichBlock>,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
) {
    emitParagraphAndInlineImages(
        nodes = p.children,
        blocks = blocks,
        inlineCodeStyle = inlineCodeStyle,
        linkStyles = linkStyles,
        linkInteractionListener = linkInteractionListener,
    )
}

/** 将行内节点序列按独立 <img> / <a><img></a> 拆分为 Paragraph 与 Image */
private fun emitParagraphAndInlineImages(
    nodes: List<HtmlNode>,
    blocks: MutableList<RichBlock>,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
) {
    val inlineBuf = mutableListOf<HtmlNode>()

    fun flushInline() {
        if (inlineBuf.isEmpty()) return
        val text = renderInlineNodes(inlineBuf, inlineCodeStyle, linkStyles, linkInteractionListener)
        if (text.isNotBlank()) blocks.add(RichBlock.Paragraph(text))
        inlineBuf.clear()
    }

    for (child in nodes) {
        val standaloneImg = extractStandaloneImage(child)
        if (standaloneImg != null) {
            flushInline()
            buildImageBlock(standaloneImg)?.let { blocks.add(it) }
        } else {
            inlineBuf.add(child)
        }
    }
    flushInline()
}

private fun extractStandaloneImage(node: HtmlNode): HtmlNode.Element? {
    if (node !is HtmlNode.Element) return null
    if (node.tag == "img") return node
    if (node.tag == "a") {
        val meaningful = node.children.filterNot { it is HtmlNode.Text && it.content.isBlank() }
        val single = meaningful.singleOrNull() as? HtmlNode.Element
        if (single?.tag == "img") return single
    }
    return null
}

private fun buildImageBlock(element: HtmlNode.Element): RichBlock.Image? {
    val safeSrc = element.attributes["src"]?.let(::sanitizeImageUrl) ?: return null
    val alt = element.attributes["alt"]?.takeIf { it.isNotBlank() }
    val width = parsePositiveIntAttr(element.attributes["width"])
    val height = parsePositiveIntAttr(element.attributes["height"])
    return RichBlock.Image(src = safeSrc, alt = alt, width = width, height = height)
}

private fun parsePositiveIntAttr(raw: String?): Int? {
    val value = raw?.trim()?.removeSuffix("px")?.trim()?.toIntOrNull() ?: return null
    return value.takeIf { it > 0 }
}

private fun convertList(
    element: HtmlNode.Element,
    ordered: Boolean,
    listDepth: Int,
    blocks: MutableList<RichBlock>,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
) {
    val startIndex = if (ordered) {
        element.attributes["start"]?.toIntOrNull() ?: 1
    } else 1

    val bullet = UNORDERED_BULLETS[listDepth % UNORDERED_BULLETS.size]
    val items = mutableListOf<RichListItem>()
    var idx = startIndex
    for (child in element.children) {
        if (child !is HtmlNode.Element || child.tag != "li") continue
        val marker = if (ordered) "$idx." else bullet
        val itemBlocks = convertChildrenToBlocks(
            child,
            inlineCodeStyle,
            linkStyles,
            linkInteractionListener,
            listDepth = listDepth + 1,
        )
        items.add(
            RichListItem(
                marker = marker,
                blocks = itemBlocks.ifEmpty { listOf(RichBlock.Paragraph(AnnotatedString(""))) },
            ),
        )
        idx++
    }
    if (items.isNotEmpty()) {
        blocks.add(RichBlock.ListBlock(ordered = ordered, items = items))
    }
}

// ── Minimal DOM Tree ──────────────────────────────────────────────

private sealed class HtmlNode {
    data class Element(
        val tag: String,
        val attributes: Map<String, String>,
        val children: MutableList<HtmlNode> = mutableListOf(),
    ) : HtmlNode()

    data class Text(val content: String) : HtmlNode()
}

private val DISCARD_TAGS = setOf("head", "style", "script", "noscript")
private val VOID_ELEMENTS = setOf(
    "br", "hr", "img", "input", "meta", "link", "area",
    "base", "col", "embed", "source", "track", "wbr",
)

private fun buildHtmlTree(html: String): HtmlNode.Element {
    val root = HtmlNode.Element("root", emptyMap())
    val stack = mutableListOf(root)
    val discardStack = mutableListOf<String>()

    val handler = object : KsoupHtmlHandler {
        override fun onOpenTag(name: String, attributes: Map<String, String>, isImplied: Boolean) {
            val tag = name.lowercase()
            if (discardStack.isNotEmpty()) {
                if (tag !in VOID_ELEMENTS) discardStack.add(tag)
                return
            }
            if (tag in DISCARD_TAGS) {
                if (tag !in VOID_ELEMENTS) discardStack.add(tag)
                return
            }
            val element = HtmlNode.Element(tag, attributes)
            stack.last().children.add(element)
            if (tag !in VOID_ELEMENTS) stack.add(element)
        }

        override fun onCloseTag(name: String, isImplied: Boolean) {
            val tag = name.lowercase()
            if (tag in VOID_ELEMENTS) return
            if (discardStack.isNotEmpty()) {
                val idx = discardStack.lastIndexOf(tag)
                if (idx != -1) {
                    while (discardStack.size > idx) discardStack.removeAt(discardStack.lastIndex)
                }
                return
            }
            val idx = (stack.lastIndex downTo 1).firstOrNull { stack[it].tag == tag } ?: return
            while (stack.size > idx) stack.removeAt(stack.lastIndex)
        }

        override fun onText(text: String) {
            if (discardStack.isNotEmpty() || text.isEmpty()) return
            stack.last().children.add(HtmlNode.Text(text))
        }
    }
    KsoupHtmlParser(handler = handler).parseComplete(html)
    return root
}

private fun findBody(root: HtmlNode.Element): HtmlNode.Element? {
    for (child in root.children) {
        if (child is HtmlNode.Element) {
            if (child.tag == "body") return child
            findBody(child)?.let { return it }
        }
    }
    return null
}
private val BLOCK_TAGS = setOf(
    "p", "h1", "h2", "h3", "h4", "h5", "h6",
    "ul", "ol", "li",
    "blockquote", "pre", "hr", "img", "figure",
    "div", "section", "article", "header", "footer", "main", "nav",
    "table", "thead", "tbody", "tfoot", "tr", "td", "th",
)
private val INLINE_TAGS = setOf(
    "strong", "b", "em", "i", "u", "s", "del", "strike",
    "code", "a", "br", "span", "sub", "sup", "small", "mark",
    "abbr", "time", "cite", "dfn", "var", "kbd", "samp",
)

private fun hasBlockChildren(element: HtmlNode.Element): Boolean =
    element.children.any { it is HtmlNode.Element && it.tag in BLOCK_TAGS }

// ── Banner Class Parsing ──────────────────────────────────────────

private fun parseBannerClass(classAttr: String?): BannerVariant? {
    if (classAttr == null) return null
    val classes = classAttr.split(' ').map { it.trim() }.toSet()
    if ("cb-banner" !in classes) return null
    return when {
        "cb-banner--error" in classes -> BannerVariant.ERROR
        "cb-banner--warning" in classes -> BannerVariant.WARNING
        "cb-banner--info" in classes -> BannerVariant.INFO
        else -> BannerVariant.DEFAULT
    }
}

// ── Inline Rendering ──────────────────────────────────────────────

private class InlineBuilderState(val builder: AnnotatedString.Builder) {
    var lastWasSpace: Boolean = true // 初始为 true，自动去除块开头空白
}

private fun renderInlineChildren(
    element: HtmlNode.Element,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
): AnnotatedString = renderInlineNodes(element.children, inlineCodeStyle, linkStyles, linkInteractionListener)

private fun renderInlineNodes(
    nodes: List<HtmlNode>,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
): AnnotatedString {
    val state = InlineBuilderState(AnnotatedString.Builder())
    for (node in nodes) {
        renderInlineNode(node, state, inlineCodeStyle, linkStyles, linkInteractionListener)
    }
    val raw = state.builder.toAnnotatedString()
    val trimEndCount = raw.text.length - raw.text.trimEnd(' ').length
    return if (trimEndCount > 0) raw.subSequence(0, raw.text.length - trimEndCount) else raw
}

private fun renderInlineNode(
    node: HtmlNode,
    state: InlineBuilderState,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
) {
    when (node) {
        is HtmlNode.Text -> {
            var text = collapseWhitespace(node.content)
            if (state.lastWasSpace && text.startsWith(' ')) {
                text = text.substring(1)
            }
            if (text.isNotEmpty()) {
                state.builder.append(text)
                state.lastWasSpace = text.endsWith(' ')
            }
        }
        is HtmlNode.Element -> renderInlineElement(node, state, inlineCodeStyle, linkStyles, linkInteractionListener)
    }
}

private fun renderInlineElement(
    element: HtmlNode.Element,
    state: InlineBuilderState,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
) {
    val builder = state.builder
    when (element.tag) {
        "strong", "b" -> {
            builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
            renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
            builder.pop()
        }
        "em", "i" -> {
            builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
            renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
            builder.pop()
        }
        "u" -> {
            builder.pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
            renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
            builder.pop()
        }
        "s", "del", "strike" -> {
            builder.pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
            renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
            builder.pop()
        }
        "code" -> {
            builder.pushStyle(inlineCodeStyle)
            renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
            builder.pop()
        }
        "a" -> {
            val href = element.attributes["href"]?.trim()
            val safeUrl = href?.let { sanitizeLinkUrl(it) }
            if (safeUrl != null) {
                builder.pushLink(LinkAnnotation.Url(safeUrl, linkStyles, linkInteractionListener))
                renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
                builder.pop()
            } else {
                renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
            }
        }
        "img" -> {
            // 图文混排在行内时的降级展示，避免完全丢失
            val fallback = element.attributes["alt"]?.trim()?.takeIf { it.isNotEmpty() } ?: "[image]"
            builder.append(fallback)
            state.lastWasSpace = false
        }
        "br" -> {
            builder.append('\n')
            state.lastWasSpace = true
        }
        else -> renderInlineChildNodes(element, state, inlineCodeStyle, linkStyles, linkInteractionListener)
    }
}

private fun renderInlineChildNodes(
    element: HtmlNode.Element,
    state: InlineBuilderState,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
) {
    for (child in element.children) {
        renderInlineNode(child, state, inlineCodeStyle, linkStyles, linkInteractionListener)
    }
}

private fun renderInlineNode(
    node: HtmlNode,
    builder: AnnotatedString.Builder,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
    preserveWs: Boolean,
) {
    when (node) {
        is HtmlNode.Text -> {
            val text = if (preserveWs) node.content else collapseWhitespace(node.content)
            builder.append(text)
        }
        is HtmlNode.Element -> renderInlineElement(node, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
    }
}

private fun renderInlineElement(
    element: HtmlNode.Element,
    builder: AnnotatedString.Builder,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
    preserveWs: Boolean,
) {
    when (element.tag) {
        "strong", "b" -> {
            builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
            renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
            builder.pop()
        }
        "em", "i" -> {
            builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
            renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
            builder.pop()
        }
        "u" -> {
            builder.pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
            renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
            builder.pop()
        }
        "s", "del", "strike" -> {
            builder.pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
            renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
            builder.pop()
        }
        "code" -> {
            builder.pushStyle(inlineCodeStyle)
            renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
            builder.pop()
        }
        "a" -> {
            val href = element.attributes["href"]?.trim()
            val safeUrl = href?.let { sanitizeLinkUrl(it) }
            if (safeUrl != null) {
                builder.pushLink(LinkAnnotation.Url(safeUrl, linkStyles, linkInteractionListener))
                renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
                builder.pop()
            } else {
                renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
            }
        }
        "br" -> builder.append('\n')
        else -> {
            renderInlineChildNodes(element, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
        }
    }
}

private fun renderInlineChildNodes(
    element: HtmlNode.Element,
    builder: AnnotatedString.Builder,
    inlineCodeStyle: SpanStyle,
    linkStyles: TextLinkStyles,
    linkInteractionListener: LinkInteractionListener?,
    preserveWs: Boolean,
) {
    for (child in element.children) {
        renderInlineNode(child, builder, inlineCodeStyle, linkStyles, linkInteractionListener, preserveWs)
    }
}

// ── Text Utilities ────────────────────────────────────────────────

private fun collectRawText(element: HtmlNode.Element): String {
    val sb = StringBuilder()
    collectRawTextRecursive(element, sb)
    return sb.toString()
}

private fun collectRawTextRecursive(node: HtmlNode, sb: StringBuilder) {
    when (node) {
        is HtmlNode.Text -> sb.append(node.content)
        is HtmlNode.Element -> {
            if (node.tag == "br") sb.append('\n')
            else node.children.forEach { collectRawTextRecursive(it, sb) }
        }
    }
}

private fun collectTableText(table: HtmlNode.Element): String {
    val rows = mutableListOf<List<String>>()
    fun findRows(el: HtmlNode.Element) {
        for (child in el.children) {
            if (child !is HtmlNode.Element) continue
            if (child.tag == "tr") {
                val cells = child.children.filterIsInstance<HtmlNode.Element>()
                    .filter { it.tag == "td" || it.tag == "th" }
                    .map { collectRawText(it).trim() }
                if (cells.isNotEmpty()) rows.add(cells)
            } else {
                findRows(child)
            }
        }
    }
    findRows(table)
    if (rows.isEmpty()) return ""
    val colWidths = IntArray(rows.maxOf { it.size }) { col ->
        rows.maxOf { if (col < it.size) it[col].length else 0 }
    }
    return rows.joinToString("\n") { row ->
        row.mapIndexed { col, cell -> cell.padEnd(colWidths.getOrElse(col) { 0 }) }
            .joinToString("  ")
    }
}

private fun findDescendant(element: HtmlNode.Element, tag: String): HtmlNode.Element? {
    for (child in element.children) {
        if (child is HtmlNode.Element) {
            if (child.tag == tag) return child
            findDescendant(child, tag)?.let { return it }
        }
    }
    return null
}

private val WS_COLLAPSE_RE = Regex("""\s+""")

private fun collapseWhitespace(text: String): String = text.replace(WS_COLLAPSE_RE, " ")
