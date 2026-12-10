package me.zincbox.tscs.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The `"Official-Android"` entry in `clients.json`,
 * fetched from `{UPDATE_SERVER}/clients.json`.
 */
@Serializable
data class UpdateClientInfo(
    @SerialName("Version") val version: String,
    @SerialName("File") val file: String = "",
    @SerialName("Description_LO") val descriptionLo: String = "",
    @SerialName("Description_EN") val descriptionEn: String = "",
    @SerialName("SpecialMsg_LO") val specialMsgLo: String = "",
    @SerialName("SpecialMsg_EN") val specialMsgEn: String = "",
    @SerialName("SpecialVer") val specialVer: String = "0.0",
    @SerialName("Force") val force: Boolean = false,
    @SerialName("DownloadPage") val downloadPage: String = "",
    @SerialName("Homepage") val homepage: String = "",
    @SerialName("SpecialNoAuto") val specialNoAuto: Boolean = false,
)
