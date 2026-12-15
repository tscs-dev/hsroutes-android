package me.zincbox.tscs.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext

/**
 * [AsyncImage] wrapper that adds:
 * - A sweeping shimmer placeholder while the image is loading.
 * - A subtle [noImageIcon] when [model] is `null` or empty, and [errorIcon] on failure.
 *
 * Note: The caller should provide bounded size constraints (e.g. `size`, `height`, or
 * `aspectRatio`) via [modifier], otherwise the placeholder has 0 height while loading.
 */
@Composable
fun ShimmerAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    imageLoader: ImageLoader? = null,
    contentScale: ContentScale = ContentScale.Crop,
    noImageIcon: ImageVector = Icons.Outlined.Landscape,
    errorIcon: ImageVector = Icons.Outlined.BrokenImage,
    noImageIconSize: Dp = 36.dp,
) {
    val hasImage = model != null && (model as? String)?.isNotBlank() ?: true
    var loadState by remember(model) {
        mutableStateOf(if (hasImage) ShimmerLoadState.LOADING else ShimmerLoadState.EMPTY)
    }

    val isLoading = hasImage && loadState == ShimmerLoadState.LOADING
    val shimmerProgressState: State<Float>? = if (isLoading) {
        val transition = rememberInfiniteTransition(label = "img_shimmer")
        transition.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmer_progress",
        )
    } else {
        null
    }

    val baseColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerLow

    Box(
        modifier = modifier.drawBehind {
            when {
                !hasImage || loadState == ShimmerLoadState.ERROR || loadState == ShimmerLoadState.EMPTY -> {
                    drawRect(baseColor)
                }
                loadState == ShimmerLoadState.LOADING -> {
                    val progress = shimmerProgressState?.value ?: 0f
                    val startX = size.width * progress
                    val brush = Brush.linearGradient(
                        colors = listOf(baseColor, highlightColor, baseColor),
                        start = Offset(startX, 0f),
                        end = Offset(startX + size.width * 0.8f, size.height),
                    )
                    drawRect(brush)
                }
                loadState == ShimmerLoadState.SUCCESS -> {
                    // 图片已加载，不绘制背景（如启用了 crossfade 可按需保留底色）
                    drawRect(Color.Transparent)
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (hasImage) {
            val platformContext = LocalPlatformContext.current
            val resolved = remember(imageLoader, platformContext) {
                imageLoader ?: SingletonImageLoader.get(platformContext)
            }
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                imageLoader = resolved,
                contentScale = contentScale,
                onState = { state ->
                    loadState = when (state) {
                        is AsyncImagePainter.State.Success -> ShimmerLoadState.SUCCESS
                        is AsyncImagePainter.State.Error -> ShimmerLoadState.ERROR
                        is AsyncImagePainter.State.Loading -> ShimmerLoadState.LOADING
                        is AsyncImagePainter.State.Empty -> ShimmerLoadState.EMPTY
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!hasImage || loadState == ShimmerLoadState.EMPTY) {
            Icon(
                imageVector = noImageIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(noImageIconSize),
            )
        } else if (loadState == ShimmerLoadState.ERROR) {
            Icon(
                imageVector = errorIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(noImageIconSize),
            )
        }
    }
}

private enum class ShimmerLoadState { EMPTY, LOADING, SUCCESS, ERROR }