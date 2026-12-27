package me.zincbox.tscs.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body of `GET /v2/mobile/catalog`.
 *
 * **Slimmed design**: [CatalogPackageDto.latestFiles] only carries
 * [CatalogPlatformSummary] (version + size) per platform.
 * Download URLs, flags, and historical versions are deferred to
 * [PackDetailResponse] fetched on demand from the detail page.
 */
@Serializable
data class CatalogResponse(
    val protocolVersion: String,
    val clientRules: List<ClientRuleDto> = emptyList(),
    val uploaders: List<UploaderDto> = emptyList(),
    val packages: List<CatalogPackageDto> = emptyList(),
)

/**
 * A single client rule from the `clientRules` array in catalog response.
 * Rules are matched in order; last matching rule wins for both throttle and notice.
 */
@Serializable
data class ClientRuleDto(
    val uuids: List<String> = emptyList(),
    val throttle: Int = 0,
    val notice: String = "",
)

@Serializable
data class UploaderDto(
    val email: String,
    val nameLo: String = "",
    val nameEn: String = "",
    val nameSa: String = "",
    val homepage: String = "",
)

/**
 * A single package entry in the catalog.
 *
 * Detail-only fields (homepage, autoOpen) live in [PackDetailResponse].
 * The remote train-switch capability (`disallowSwitchTrain`) is carried here so the
 * workshop can evaluate local packs without fetching each package's detail.
 */
@Serializable
data class CatalogPackageDto(
    val identifier: String,
    val uploader: String,
    val nameLo: String = "",
    val nameEn: String = "",
    val nameSa: String = "",
    val originLo: String = "",
    val originEn: String = "",
    val originSa: String = "",
    val thumbnail: String = "",
    val thumbnailLq: String = "",
    val timestamp: Long = 0,
    /** Author-disallowed train switching; defaults to false until the backend exposes it. */
    val disallowSwitchTrain: Boolean = false,
    val latestFiles: Map<String, CatalogPlatformSummary> = emptyMap(),
)

/**
 * Per-platform summary in catalog. Only version and display size;
 * no fileUrl, no download flags.
 */
@Serializable
data class CatalogPlatformSummary(
    val version: String,
    val size: String = "",
)
