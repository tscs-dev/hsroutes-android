package me.zincbox.tscs.domain.usecase

import android.app.Activity
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import me.zincbox.tscs.R
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.DetectedGame
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import javax.inject.Inject

/**
 * Launches the detected Hmmsim game and optionally closes the client app afterward.
 */
class LaunchGameUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gameDetector: GameEnvironmentDetector,
    private val prefs: AppPreferencesDataSource,
) {
    private val log = AppLog.logger<LaunchGameUseCase>()

    sealed class Result {
        data object Launched : Result()
        data object NoGameInstalled : Result()
        data class LaunchFailed(val message: String) : Result()
    }

    suspend fun launch(activity: Activity): Result {
        val detected = gameDetector.detectedGame.value
        if (detected == DetectedGame.NONE) {
            log.debug("Launch skipped: no game installed")
            return Result.NoGameInstalled
        }

        val packageName = when (detected) {
            DetectedGame.HMMSIM2, DetectedGame.HMMSIM_LEGACY -> "com.Jeminie.Hmmsim2"
            DetectedGame.HMMSIM1 -> "com.Jeminie.Hmmsim"
            else -> return Result.NoGameInstalled
        }

        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            log.warn("Launch failed: package={} (no launch intent)", packageName)
            return Result.LaunchFailed(context.getString(R.string.game_error_launch_intent, packageName))
        }
        log.info("Launching {} package={}", detected, packageName)

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            log.warn("Launch failed: package={}", packageName, e)
            return Result.LaunchFailed(context.getString(R.string.game_error_launch_failed, e.message))
        }

        if (prefs.closeAfterLaunch.first()) {
            activity.finishAndRemoveTask()
        }

        return Result.Launched
    }
}
