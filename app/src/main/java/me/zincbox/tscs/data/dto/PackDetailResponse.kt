package me.zincbox.tscs.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body of `GET /v2/mobile/packages/:identifier`.
 *
 * Contains package-level flags (deferred from catalog) and a
 * **flat** list of all validated file versions across platforms.
 * Client groups by [PackFileDto.platform] for display.
 */
@Serializable
data class PackDetailResponse(
    val identifier: String,
    val homepage: String = "",
    val autoOpen: Boolean = false,
    val disallowSwitchTrain: Boolean = false,
    val originEmail: String = "",
    val originHomepage: String = "",
    val description: String = "",
    val files: List<PackFileDto> = emptyList(),
)

/**
 * A single validated file version for one platform.
 * Includes download URL and all download-routing flags.
 */
@Serializable
data class PackFileDto(
    val platform: String,
    val version: String,
    val size: String = "",
    val fileUrl: String = "",
    val sourceChoose: Boolean = true,
    val noFile: Boolean = false,
    val guidedDownload: Boolean = false,
    val forceView: Boolean = false,
    val referer: String = "",
)
