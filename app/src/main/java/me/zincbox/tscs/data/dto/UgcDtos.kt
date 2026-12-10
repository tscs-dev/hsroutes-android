package me.zincbox.tscs.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Entry in the `act=popseq2` popularity ranking response. */
@Serializable
data class UgcPopEntry(
    @SerialName("PKG") val pkg: String,
    @SerialName("VIEW") val view: Int = 0,
    @SerialName("DOWNLOAD") val download: Int = 0,
)

/** Response from UGC `act=query` for a single package. */
@Serializable
data class UgcQueryResult(
    @SerialName("VIEW") val view: String = "0",
    @SerialName("DOWNLOAD") val download: String = "0",
)
