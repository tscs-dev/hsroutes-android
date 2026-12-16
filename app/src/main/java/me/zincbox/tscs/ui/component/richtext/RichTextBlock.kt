package me.zincbox.tscs.ui.component.richtext

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import android.util.Log
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlin.math.roundToInt

private const val TAG = "RichImage"

// ── Immutable Block Model ─────────────────────────────────────────

@Immutable
sealed interface RichBlock {
    data class Heading(val level: Int, val text: AnnotatedString) : RichBlock
    data class Paragraph(val text: AnnotatedString) : RichBlock
    data class CodeBlock(val code: String, val language: String?) : RichBlock
    data class ListBlock(
        val ordered: Boolean,
        val items: List<RichListItem>,
    ) : RichBlock

    data object HorizontalRule : RichBlock
    data class Image(
        val src: String,
        val alt: String?,
        val width: Int? = null,
        val height: Int? = null,
    ) : RichBlock

    data class Blockquote(val children: List<RichBlock>) : RichBlock
    data class Banner(val variant: BannerVariant, val children: List<RichBlock>) : RichBlock
}

@Immutable
data class RichListItem(
    val marker: String,
    val blocks: List<RichBlock>,
)

enum class BannerVariant {
    DEFAULT, INFO, WARNING, ERROR,
}

// ── UI Rendering ──────────────────────────────────────────────────

@Composable
internal fun RichBlockColumn(
    blocks: List<RichBlock>,
    onImageClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                Spacer(Modifier.height(spacingBetween(blocks[index - 1], block)))
            }
            RenderBlock(block = block, onImageClick = onImageClick)
        }
    }
}

@Composable
private fun RenderBlock(
    block: RichBlock,
    onImageClick: ((String) -> Unit)?,
) {
    when (block) {
        is RichBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.titleLarge
                2 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }
            Text(
                text = block.text,
                style = style,
                // In Mi Sans Bold is actually quite thin, bump it up
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        is RichBlock.Paragraph -> {
            Text(
                text = block.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        is RichBlock.CodeBlock -> RenderCodeBlock(block)
        is RichBlock.ListBlock -> RenderListBlock(block, onImageClick)
        is RichBlock.HorizontalRule -> HorizontalDivider()
        is RichBlock.Image -> RenderImage(block, onImageClick)
        is RichBlock.Blockquote -> RenderBlockquote(block, onImageClick)
        is RichBlock.Banner -> RenderBanner(block, onImageClick)
    }
}

@Composable
private fun RenderCodeBlock(block: RichBlock.CodeBlock) {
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
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            )
        }
    }
}

private enum class ImageLoadState { LOADING, SUCCESS, ERROR }

@Composable
private fun RenderImage(block: RichBlock.Image, onImageClick: ((String) -> Unit)?) {
    var loadState by remember(block.src) { mutableStateOf(ImageLoadState.LOADING) }
    var bitmapWidth by remember(block.src) { mutableStateOf(0) }
    var bitmapHeight by remember(block.src) { mutableStateOf(0) }

    val hasDimensions = block.width != null && block.height != null && block.width > 0 && block.height > 0
    val hasBitmapSize = bitmapWidth > 0 && bitmapHeight > 0

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightDp = configuration.screenHeightDp.dp
    val maxHeightPx = with(density) { (screenHeightDp / 2).roundToPx().coerceAtLeast(1) }
    val maxHeightDp = with(density) { maxHeightPx.toDp() }
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }

    Log.d(TAG, "[${block.src.takeLast(30)}] screenHeightDp=${configuration.screenHeightDp}, " +
            "maxHeightPx=$maxHeightPx, maxHeightDp=$maxHeightDp, " +
            "screenWidthPx=$screenWidthPx, density=${density.density}")

    // Precise layout modifier for images with known dimensions (HTML attrs or bitmap intrinsic)
    fun aspectFitModifier(imgW: Int, imgH: Int, label: String): Modifier = Modifier.layout { measurable, constraints ->
        val maxH = minOf(constraints.maxHeight, maxHeightPx)
        val maxW = if (constraints.hasBoundedWidth) minOf(constraints.maxWidth, imgW) else imgW
        val ratio = imgW.toFloat() / imgH.toFloat()
        val heightAtMaxW = (maxW / ratio).roundToInt()
        val (targetW, targetH) = if (heightAtMaxW <= maxH) {
            maxW to heightAtMaxW
        } else {
            val widthAtMaxH = (maxH * ratio).roundToInt().coerceAtMost(maxW)
            widthAtMaxH to maxH
        }
        val finalW = constraints.constrainWidth(targetW.coerceAtLeast(1))
        val finalH = constraints.constrainHeight(targetH.coerceAtLeast(1))
        Log.d(TAG, "[${block.src.takeLast(30)}] aspectFit($label): " +
                "img=${imgW}x${imgH}, constraints=${constraints.maxWidth}x${constraints.maxHeight}, " +
                "maxHeightPx=$maxHeightPx, maxW=$maxW, maxH=$maxH, " +
                "ratio=$ratio, heightAtMaxW=$heightAtMaxW, " +
                "target=${targetW}x${targetH}, final=${finalW}x${finalH}")
        val placeable = measurable.measure(Constraints.fixed(finalW, finalH))
        layout(finalW, finalH) {
            placeable.placeRelative(0, 0)
        }
    }

    val sizeModifier = if (hasDimensions) {
        aspectFitModifier(block.width!!, block.height!!, "html")
    } else {
        when (loadState) {
            ImageLoadState.LOADING -> Modifier.fillMaxWidth().height(160.dp.coerceAtMost(maxHeightDp))
            ImageLoadState.ERROR -> Modifier.widthIn(min = 120.dp).fillMaxWidth().height(100.dp.coerceAtMost(maxHeightDp))
            ImageLoadState.SUCCESS -> if (hasBitmapSize) {
                aspectFitModifier(bitmapWidth, bitmapHeight, "bitmap")
            } else {
                Log.w(TAG, "[${block.src.takeLast(30)}] SUCCESS but no bitmap size, fallback heightIn(max=$maxHeightDp)")
                Modifier.heightIn(max = maxHeightDp)
            }
        }
    }

    // When we have precise sizing (either from HTML or from bitmap), use Fit + fillMaxSize
    val hasPreciseSizing = hasDimensions || (loadState == ImageLoadState.SUCCESS && hasBitmapSize)

    val clickModifier = if (onImageClick != null) {
        Modifier.clickable { onImageClick(block.src) }
    } else {
        Modifier
    }

    val placeholderAlpha = if (loadState == ImageLoadState.LOADING) {
        val transition = rememberInfiniteTransition(label = "image_loading_pulse")
        val alpha by transition.animateFloat(
            initialValue = 0.22f,
            targetValue = 0.45f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "image_loading_alpha",
        )
        alpha
    } else {
        0f
    }

    val containerBg = when (loadState) {
        ImageLoadState.LOADING -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = placeholderAlpha)
        ImageLoadState.ERROR -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)
        ImageLoadState.SUCCESS -> Color.Transparent
    }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = sizeModifier
//            .clip(RoundedCornerShape(8.dp)) // I like my images square :thinking:
            .background(containerBg)
            .then(clickModifier),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(block.src)
                .crossfade(true)
                .size(screenWidthPx, maxHeightPx)
                .build(),
            contentDescription = block.alt,
            alignment = Alignment.CenterStart,
            contentScale = if (hasPreciseSizing) ContentScale.Fit else ContentScale.Inside,
            onLoading = { loadState = ImageLoadState.LOADING },
            onSuccess = { state ->
                val w = state.result.image.width
                val h = state.result.image.height
                Log.d(TAG, "[${block.src.takeLast(30)}] onSuccess: bitmap=${w}x${h}")
                bitmapWidth = w
                bitmapHeight = h
                loadState = ImageLoadState.SUCCESS
            },
            onError = { loadState = ImageLoadState.ERROR },
            modifier = if (hasPreciseSizing) Modifier.fillMaxSize() else Modifier,
        )

        if (loadState == ImageLoadState.ERROR) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = block.alt,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(20.dp),
            )
        }
    }
}

@Composable
private fun RenderBlockquote(block: RichBlock.Blockquote, onImageClick: ((String) -> Unit)?) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val borderWidth = 3.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val strokeW = borderWidth.toPx()
                drawLine(
                    color = borderColor,
                    start = Offset(strokeW / 2, 0f),
                    end = Offset(strokeW / 2, size.height),
                    strokeWidth = strokeW,
                )
            }
            .padding(start = 12.dp),
    ) {
        RichBlockColumn(
            blocks = block.children,
            onImageClick = onImageClick,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RenderBanner(block: RichBlock.Banner, onImageClick: ((String) -> Unit)?) {
    val (containerColor, contentColor) = bannerColors(block.variant)
    val icon = when (block.variant) {
        BannerVariant.WARNING, BannerVariant.ERROR -> Icons.Default.Warning
        else -> Icons.Default.Info
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            RichBlockColumn(
                blocks = block.children,
                onImageClick = onImageClick,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun bannerColors(variant: BannerVariant): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (variant) {
        BannerVariant.DEFAULT -> colors.surfaceVariant to colors.onSurfaceVariant
        BannerVariant.INFO -> colors.secondaryContainer to colors.onSecondaryContainer
        BannerVariant.WARNING -> colors.tertiaryContainer to colors.onTertiaryContainer
        BannerVariant.ERROR -> colors.errorContainer to colors.onErrorContainer
    }
}

// ── List Layout ───────────────────────────────────────────────────

internal val UNORDERED_BULLETS = arrayOf("•", "◦", "▪")

@Composable
private fun RenderListBlock(
    block: RichBlock.ListBlock,
    onImageClick: ((String) -> Unit)?,
) {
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
                val gap = if (child is RichBlock.ListBlock) 4.dp else 6.dp
                Spacer(Modifier.height(gap))
            }
            RenderBlock(block = child, onImageClick = onImageClick)
        }
    }
}

/**
 * Single-pass two-column table layout for list blocks:
 * - Column 1 (Marker): sized to the widest marker; ordered markers are right-aligned.
 * - Column 2 (Content): remaining width; nested lists inherit alignment naturally.
 * - Rows align marker & content via [FirstBaseline].
 */
@Composable
private fun AlignedListLayout(
    items: List<RichListItem>,
    ordered: Boolean,
    markerColor: Color,
    markerStyle: TextStyle,
    itemSpacing: Dp,
    markerGap: Dp,
    modifier: Modifier = Modifier,
    renderItemBlocks: @Composable (List<RichBlock>) -> Unit,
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
                        Text(text = ".", style = markerStyle, color = markerColor, softWrap = false)
                    }
                } else {
                    Text(text = item.marker, style = markerStyle, color = markerColor, softWrap = false)
                }
                Column { renderItemBlocks(item.blocks) }
            }
        },
    ) { measurables, constraints ->
        val count = items.size
        if (count == 0) return@Layout layout(0, 0) {}

        val gapPx = markerGap.roundToPx()
        val spacingPx = itemSpacing.roundToPx()

        val markerConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val markerPlaceables = List(count) { idx -> measurables[idx * 2].measure(markerConstraints) }
        val markerColWidth = markerPlaceables.maxOf { it.width }

        val contentMaxWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - markerColWidth - gapPx).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val contentConstraints = constraints.copy(minWidth = 0, maxWidth = contentMaxWidth, minHeight = 0)
        val contentPlaceables = List(count) { idx -> measurables[idx * 2 + 1].measure(contentConstraints) }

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

        val finalWidth = constraints.constrainWidth(totalWidth)
        val finalHeight = constraints.constrainHeight(totalHeight)

        layout(finalWidth, finalHeight) {
            var y = 0
            for (idx in 0 until count) {
                val marker = markerPlaceables[idx]
                val content = contentPlaceables[idx]
                val markerX = if (ordered) markerColWidth - marker.width else (markerColWidth - marker.width) / 2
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

// ── Spacing ───────────────────────────────────────────────────────

private fun spacingBetween(prev: RichBlock, next: RichBlock): Dp = when {
    prev is RichBlock.Heading && next is RichBlock.Heading -> 6.dp
    prev is RichBlock.HorizontalRule || next is RichBlock.HorizontalRule -> 14.dp
    next is RichBlock.Heading -> when (next.level) { 1 -> 20.dp; 2 -> 16.dp; else -> 12.dp }
    prev is RichBlock.Heading -> 4.dp
    prev is RichBlock.CodeBlock || next is RichBlock.CodeBlock -> 10.dp
    prev is RichBlock.ListBlock || next is RichBlock.ListBlock -> 10.dp
    prev is RichBlock.Image || next is RichBlock.Image -> 10.dp
    prev is RichBlock.Blockquote || next is RichBlock.Blockquote -> 10.dp
    prev is RichBlock.Banner || next is RichBlock.Banner -> 12.dp
    else -> 10.dp
}
