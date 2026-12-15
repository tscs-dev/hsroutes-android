package me.zincbox.tscs.data.dto

/**
 * Parsed update information from an `UpdateV2Android` server entry in the index.
 *
 * The [matchedFloor] is selected during discovery by finding the Floor whose
 * version key is `>=` the current app version (smallest such key wins).
 */
data class UpdateV2Info(
    /** The latest version available for download, e.g. `"2.1.0"`. */
    val version: String,
    /** URL to open in the system browser for downloading the update. */
    val homepage: String,
    /** URL pointing to a Markdown file describing the update. `null` if Floors is absent. */
    val descriptionUrl: String?,
    /** Fetched Markdown content from [descriptionUrl]. Filled in during discovery. */
    val descriptionMarkdown: String? = null,
    /** The Floor entry matching the current app version, or `null` if none matched. */
    val matchedFloor: FloorInfo? = null,
)

/**
 * A single entry from the `Floors` map in an `UpdateV2Android` server entry.
 */
data class FloorInfo(
    /** If true, the user cannot dismiss the update prompt. */
    val nonDismissable: Boolean,
    /** Message to display in the update banner. Supports `\n` line breaks. */
    val message: String,
)
