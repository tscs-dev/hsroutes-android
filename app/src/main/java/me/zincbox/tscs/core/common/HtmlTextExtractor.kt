package me.zincbox.tscs.core.common

import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlHandler
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlParser

/**
 * Extracts human-readable text from an HTML string using ksoup,
 * discarding `<head>`, `<script>`, `<style>`, and `<noscript>` blocks.
 *
 * Useful for sanitising CDN / gateway error pages before displaying to users.
 */
fun extractTextFromHtml(html: String, maxLength: Int = 256): String {
    val sb = StringBuilder()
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
            if (tag == "br" || tag == "p" || tag == "div" || tag == "li" || tag == "tr") {
                if (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n') {
                    sb.append(' ')
                }
            }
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
        }

        override fun onText(text: String) {
            if (discardStack.isNotEmpty()) return
            val collapsed = text.replace(WS_COLLAPSE_RE, " ")
            if (collapsed.isBlank() && (sb.isEmpty() || sb.last() == ' ')) return
            sb.append(collapsed)
        }
    }

    KsoupHtmlParser(handler = handler).parseComplete(html)

    return sb.toString().trim().take(maxLength)
}

private val DISCARD_TAGS = setOf("head", "style", "script", "noscript")
private val VOID_ELEMENTS = setOf(
    "br", "hr", "img", "input", "meta", "link", "area",
    "base", "col", "embed", "source", "track", "wbr",
)
private val WS_COLLAPSE_RE = Regex("""\s+""")
