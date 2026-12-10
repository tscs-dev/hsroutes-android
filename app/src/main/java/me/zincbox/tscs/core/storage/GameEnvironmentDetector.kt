package me.zincbox.tscs.core.storage

import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import javax.inject.Inject
import javax.inject.Singleton

enum class DetectedGame {
    /** com.Jeminie.Hmmsim2 with versionName < 2.0.0 */
    HMMSIM2,
    /** com.Jeminie.Hmmsim2 with versionName >= 2.0.0 */
    HMMSIM_LEGACY,
    /** com.Jeminie.Hmmsim (original) */
    HMMSIM1,
    /** No Hmmsim game installed */
    NONE;

    /** Maps the detected game to its primary [GamePlatform], or null when nothing is installed. */
    val primaryPlatform: GamePlatform?
        get() = when (this) {
            HMMSIM2, HMMSIM1 -> GamePlatform.HMMSIM
            HMMSIM_LEGACY -> GamePlatform.HMMSIM_LEGACY
            NONE -> null
        }
}

/**
 * Detects which Hmmsim game is installed on the device and derives the
 * effective target platform by combining the auto-detection with the
 * user's manual override preference.
 */
@Singleton
class GameEnvironmentDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferencesDataSource,
) {
    private val _detectedGame = MutableStateFlow(DetectedGame.NONE)
    val detectedGame: StateFlow<DetectedGame> = _detectedGame.asStateFlow()

    /**
     * The effective target platform, combining auto-detection with the
     * user's `targetGameMode` preference (AUTO / FORCE_HMMSIM2 / FORCE_HMMSIM_LEGACY).
     */
    val effectivePlatform: Flow<GamePlatform?> = combine(
        _detectedGame,
        prefs.targetGameMode,
    ) { detected, mode ->
        when (mode) {
            "FORCE_HMMSIM2" -> GamePlatform.HMMSIM
            "FORCE_HMMSIM_LEGACY" -> GamePlatform.HMMSIM_LEGACY
            else -> detected.primaryPlatform
        }
    }

    /** Re-queries the PackageManager and updates [detectedGame]. */
    fun refresh() {
        _detectedGame.value = detectInstalledGame()
    }

    private fun detectInstalledGame(): DetectedGame {
        val pm = context.packageManager

        val hmmsim2Info = try {
            @Suppress("DEPRECATION")
            pm.getPackageInfo("com.Jeminie.Hmmsim2", 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        if (hmmsim2Info != null) {
            val versionName = hmmsim2Info.versionName
            val gameVersion = versionName?.let { parseVersionSafe(it) }
            return if (gameVersion != null && gameVersion >= LEGACY_THRESHOLD) {
                DetectedGame.HMMSIM_LEGACY
            } else {
                DetectedGame.HMMSIM2
            }
        }

        val hmmsim1Info = try {
            @Suppress("DEPRECATION")
            pm.getPackageInfo("com.Jeminie.Hmmsim", 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        return if (hmmsim1Info != null) DetectedGame.HMMSIM1 else DetectedGame.NONE
    }

    companion object {
        private val LEGACY_THRESHOLD = Version("2.0.0")

        internal fun parseVersionSafe(raw: String): Version? = try {
            Version(raw)
        } catch (_: Exception) {
            null
        }
    }
}
