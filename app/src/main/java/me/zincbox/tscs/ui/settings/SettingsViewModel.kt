package me.zincbox.tscs.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.R
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.data.diagnostics.RequestContextLogger
import javax.inject.Inject

data class SettingsUiState(
    val preferEnglish: Boolean = false,
    val popSort: Boolean = false,
    val useUgcSource: Boolean = true,
    val indexServers: String = "",
    val closeAfterLaunch: Boolean = false,
    val detectedGameLabel: String = "",
    val uuid: String = "",
    val appVersion: String = BuildConfig.VERSION_NAME,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferencesDataSource,
    identityManager: DeviceIdentityManager,
    gameDetector: GameEnvironmentDetector,
    private val requestContextLogger: RequestContextLogger,
) : ViewModel() {

    @Suppress("UNCHECKED_CAST")
    val state: StateFlow<SettingsUiState> = combine(
        listOf(
            prefs.preferEnglish,
            prefs.popSort,
            prefs.useUgcSource,
            prefs.indexServers,
            prefs.closeAfterLaunch,
            identityManager.currentUuid,
            gameDetector.detectedGame,
        ) as List<Flow<Any?>>,
    ) { args ->
        val english = args[0] as Boolean
        val popSort = args[1] as Boolean
        val useUgc = args[2] as Boolean
        val indexServers = args[3] as String?
        val closeAfter = args[4] as Boolean
        val uuid = args[5] as String
        val detected = args[6] as me.zincbox.tscs.core.storage.DetectedGame

        val detectedLabel = when (detected) {
            me.zincbox.tscs.core.storage.DetectedGame.HMMSIM2 -> context.getString(R.string.game_detected_hmmsim2)
            me.zincbox.tscs.core.storage.DetectedGame.HMMSIM_LEGACY -> context.getString(R.string.game_detected_hmmsim_legacy)
            me.zincbox.tscs.core.storage.DetectedGame.HMMSIM1 -> context.getString(R.string.game_detected_hmmsim1)
            me.zincbox.tscs.core.storage.DetectedGame.NONE -> context.getString(R.string.game_detected_none)
        }

        SettingsUiState(
            preferEnglish = english,
            popSort = popSort,
            useUgcSource = useUgc,
            indexServers = indexServers ?: "",
            closeAfterLaunch = closeAfter,
            detectedGameLabel = detectedLabel,
            uuid = uuid,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    // ── Preference setters ──────────────────────────────────────

    fun setPreferEnglish(v: Boolean) = viewModelScope.launch {
        prefs.setPreferEnglish(v)
        requestContextLogger.logSnapshot("setting:preferEnglish=$v")
    }

    fun setPopSort(v: Boolean) = viewModelScope.launch { prefs.setPopSort(v) }

    fun setUseUgcSource(v: Boolean) = viewModelScope.launch {
        prefs.setUseUgcSource(v)
        requestContextLogger.logSnapshot("setting:useUgcSource=$v")
    }

    fun setIndexServers(v: String) = viewModelScope.launch {
        prefs.setIndexServers(v)
        requestContextLogger.logSnapshot("setting:indexServers")
    }

    fun setCloseAfterLaunch(v: Boolean) = viewModelScope.launch { prefs.setCloseAfterLaunch(v) }
}
