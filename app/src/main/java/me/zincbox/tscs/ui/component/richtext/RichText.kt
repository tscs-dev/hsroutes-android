package me.zincbox.tscs.ui.component.richtext

import android.content.Context
import androidx.annotation.RawRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders a Markdown string as native Compose text with full inline styling,
 * links, and block-level images.
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
    onImageClick: ((String) -> Unit)? = null,
) {
    val styles = rememberRichTextStyles(onLinkClick)

    val blocks = remember(markdown, styles) {
        parseMarkdownBlocks(markdown, styles.inlineCodeStyle, styles.linkStyles, styles.linkListener)
    }

    RichBlockColumn(blocks = blocks, onImageClick = onImageClick, modifier = modifier)
}

/**
 * Renders an HTML string as native Compose text, replacing WebView-based rendering.
 * Supports the subset produced by the TipTap rich text editor plus `cb-banner` markers.
 */
@Composable
fun HtmlRichText(
    html: String,
    modifier: Modifier = Modifier,
    onLinkClick: ((String) -> Unit)? = null,
    onImageClick: ((String) -> Unit)? = null,
) {
    val styles = rememberRichTextStyles(onLinkClick)

    val blocks = remember(html, styles) {
        parseHtmlBlocks(html, styles.inlineCodeStyle, styles.linkStyles, styles.linkListener)
    }

    RichBlockColumn(blocks = blocks, onImageClick = onImageClick, modifier = modifier)
}

// ── Shared Styles ─────────────────────────────────────────────────

@Immutable
internal data class RichTextStyles(
    val inlineCodeStyle: SpanStyle,
    val linkStyles: TextLinkStyles,
    val linkListener: LinkInteractionListener?,
)

@Composable
private fun rememberRichTextStyles(onLinkClick: ((String) -> Unit)?): RichTextStyles {
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val linkColor = MaterialTheme.colorScheme.primary
    val currentOnLinkClick by rememberUpdatedState(onLinkClick)
    val hasCustomHandler = onLinkClick != null

    return remember(inlineCodeBg, linkColor, hasCustomHandler) {
        RichTextStyles(
            inlineCodeStyle = SpanStyle(
                fontFamily = FontFamily.Monospace,
                background = inlineCodeBg,
            ),
            linkStyles = TextLinkStyles(
                style = SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline,
                ),
            ),
            // onLinkClick == null 时传 null，自动回退到 Compose 默认的 UriHandler
            linkListener = if (hasCustomHandler) {
                LinkInteractionListener { annotation ->
                    val url = (annotation as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
                    currentOnLinkClick?.invoke(url)
                }
            } else {
                null
            },
        )
    }
}

@Composable
fun rememberRawResourceString(@RawRes resId: Int): State<String?> {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    suspend fun Context.readRawResourceString(@RawRes resId: Int): String = withContext(Dispatchers.IO) {
        resources.openRawResource(resId).bufferedReader().use { it.readText() }
    }

    return produceState(
        initialValue = null,
        key1 = resId,
        key2 = configuration
    ) {
        value = try {
            context.readRawResourceString(resId)
        } catch (_: Exception) {
            null
        }
    }
}

// ── Shared URL Validation ─────────────────────────────────────────

private val LINK_SCHEMES = setOf("http", "https", "mailto")
private val IMAGE_SCHEMES = setOf("http", "https")
private val BARE_DOMAIN_RE = Regex("""^[a-zA-Z0-9-]+(\.[a-zA-Z0-9-]+)+([/?#].*)?$""")
private val CONTROL_WS_RE = Regex("""[\u0000-\u001F\u007F]""")

internal fun sanitizeLinkUrl(raw: String): String? {
    val cleaned = raw.replace(CONTROL_WS_RE, "").trim()
    if (cleaned.isEmpty()) return null
    val uri = runCatching { cleaned.toUri() }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()

    if (scheme != null) {
        if (scheme !in LINK_SCHEMES) return null
        if (scheme != "mailto" && uri.host.isNullOrBlank()) return null
        return cleaned
    }
    return if (BARE_DOMAIN_RE.matches(cleaned)) "https://$cleaned" else null
}

internal fun sanitizeImageUrl(raw: String): String? {
    val cleaned = raw.replace(CONTROL_WS_RE, "").trim()
    if (cleaned.isEmpty()) return null
    val uri = runCatching { cleaned.toUri() }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme !in IMAGE_SCHEMES || uri.host.isNullOrBlank()) return null
    return cleaned
}
