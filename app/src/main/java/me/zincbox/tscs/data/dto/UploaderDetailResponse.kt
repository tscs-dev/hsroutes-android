package me.zincbox.tscs.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body of `GET /v2/mobile/uploaders/:email`.
 */
@Serializable
data class UploaderDetailResponse(
    val description: String = "",
)
