package me.zincbox.tscs.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader

/**
 * CompositionLocal providing the low-quality ImageLoader (LQ DiskCache).
 * Used only for list thumbnails via `thumbnailLq`.
 *
 * The default (singleton) ImageLoader uses the HQ DiskCache and is suitable
 * for detail-page images, zoom dialogs, description content images, etc.
 */
val LocalLqImageLoader = staticCompositionLocalOf<ImageLoader> {
    error("No LQ ImageLoader provided. Wrap your content in CompositionLocalProvider.")
}
