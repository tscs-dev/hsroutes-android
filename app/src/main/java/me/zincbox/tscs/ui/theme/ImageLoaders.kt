package me.zincbox.tscs.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader

/**
 * CompositionLocal providing the high-quality ImageLoader (HQ DiskCache).
 * Used for detail-page header images and list fallback when thumbnailLq is absent.
 *
 * The default (singleton) ImageLoader uses the LQ DiskCache for list thumbnails.
 */
val LocalHqImageLoader = staticCompositionLocalOf<ImageLoader> {
    error("No HQ ImageLoader provided. Wrap your content in CompositionLocalProvider.")
}
