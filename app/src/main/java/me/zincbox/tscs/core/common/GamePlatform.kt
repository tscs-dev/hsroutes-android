package me.zincbox.tscs.core.common

/** Target game platforms supported by the BCS ecosystem. */
enum class GamePlatform(val apiName: String, val badge: String) {
    /** Hmmsim / Hmmsim 2: zip files deployed to /storage/emulated/0/Hmmsim/ */
    HMMSIM("hmmsim", "H2"),
    /** Hmmsim Legacy: zip files deployed to /storage/emulated/0/HSRoutesDownload/ */
    HMMSIM_LEGACY("hmmsimlegacy", "HL");

    companion object {
        fun fromApiName(name: String): GamePlatform? =
            entries.find { it.apiName == name }
    }
}
