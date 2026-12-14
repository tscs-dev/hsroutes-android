package me.zincbox.tscs.core.database

import androidx.room.TypeConverter

class Converters {

    @TypeConverter
    fun fromDownloadStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toDownloadStatus(value: String): DownloadStatus = DownloadStatus.valueOf(value)

    @TypeConverter
    fun fromInstallMode(mode: InstallMode): String = mode.name

    @TypeConverter
    fun toInstallMode(value: String): InstallMode =
        try { InstallMode.valueOf(value) } catch (_: Exception) { InstallMode.INSTALL }
}
