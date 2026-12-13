package me.zincbox.tscs.ui.component

fun formatSpeed(bps: Long): String = when {
    bps >= 1_048_576 -> "%.1f MB/s".format(bps / 1_048_576.0)
    bps >= 1024 -> "%.0f KB/s".format(bps / 1024.0)
    else -> "$bps B/s"
}

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}

/**
 * Aligns both downloaded and total byte counts to the same unit to prevent
 * horizontal jitter (e.g. "0.8 / 45.2 MB" instead of "820.0 KB / 45.2 MB").
 */
fun formatProgressBytes(downloaded: Long, total: Long): String {
    if (total <= 0L) return formatBytes(downloaded)
    return when {
        total >= 1024L * 1024 * 1024 -> {
            val unit = 1024.0 * 1024 * 1024
            "%.2f / %.2f GB".format(downloaded / unit, total / unit)
        }
        total >= 1024L * 1024 -> {
            val unit = 1024.0 * 1024
            "%.1f / %.1f MB".format(downloaded / unit, total / unit)
        }
        total >= 1024L -> {
            val unit = 1024.0
            "%.1f / %.1f KB".format(downloaded / unit, total / unit)
        }
        else -> "$downloaded / $total B"
    }
}
