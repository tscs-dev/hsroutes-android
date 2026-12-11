package me.zincbox.tscs.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.R
import me.zincbox.tscs.data.dto.UpdateClientInfo
import me.zincbox.tscs.data.repository.UpdateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

data class SettingsUiState(
    val preferEnglish: Boolean = false,
    val popSort: Boolean = false,
    val useUgcSource: Boolean = true,
    val useIndexServer: Boolean = true,
    val indexServers: String = "",
    val sourceServer: String = "",
    val targetGameMode: String = "AUTO",
    val closeAfterLaunch: Boolean = false,
    val detectedGameLabel: String = "",
    val uuid: String = "",
    val appVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
    val isCheckingUpdate: Boolean = false,
    val updateInfo: UpdateClientInfo? = null,
    val updateError: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferencesDataSource,
    private val identityManager: DeviceIdentityManager,
    private val gameDetector: GameEnvironmentDetector,
    private val updateRepo: UpdateRepository,
    private val logger: AppLogger,
) : ViewModel() {

    private val _isCheckingUpdate = MutableStateFlow(false)
    private val _updateInfo = MutableStateFlow<UpdateClientInfo?>(null)
    private val _updateError = MutableStateFlow<String?>(null)

    val state: StateFlow<SettingsUiState> = combine(
        prefs.preferEnglish,
        prefs.popSort,
        prefs.useUgcSource,
        prefs.useIndexServer,
        prefs.indexServers,
        prefs.sourceServer,
        prefs.targetGameMode,
        prefs.closeAfterLaunch,
        identityManager.currentUuid,
        gameDetector.detectedGame,
        _isCheckingUpdate,
        _updateInfo,
        _updateError,
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val english = args[0] as Boolean
        val popSort = args[1] as Boolean
        val useUgc = args[2] as Boolean
        val useIndex = args[3] as Boolean
        val indexServers = args[4] as String?
        val sourceServer = args[5] as String?
        val gameMode = args[6] as String
        val closeAfter = args[7] as Boolean
        val uuid = args[8] as String
        val detected = args[9] as me.zincbox.tscs.core.storage.DetectedGame
        val checking = args[10] as Boolean
        val update = args[11] as UpdateClientInfo?
        val error = args[12] as String?

        val detectedLabel = when (detected) {
            me.zincbox.tscs.core.storage.DetectedGame.HMMSIM2 -> context.getString(R.string.detected_game_hmmsim2)
            me.zincbox.tscs.core.storage.DetectedGame.HMMSIM_LEGACY -> context.getString(R.string.detected_game_hmmsim_legacy)
            me.zincbox.tscs.core.storage.DetectedGame.HMMSIM1 -> context.getString(R.string.detected_game_hmmsim1)
            me.zincbox.tscs.core.storage.DetectedGame.NONE -> context.getString(R.string.detected_game_none)
        }

        SettingsUiState(
            preferEnglish = english,
            popSort = popSort,
            useUgcSource = useUgc,
            useIndexServer = useIndex,
            indexServers = indexServers ?: "",
            sourceServer = sourceServer ?: "",
            targetGameMode = gameMode,
            closeAfterLaunch = closeAfter,
            detectedGameLabel = detectedLabel,
            uuid = uuid,
            isCheckingUpdate = checking,
            updateInfo = update,
            updateError = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    // ── Preference setters ──────────────────────────────────────

    fun setPreferEnglish(v: Boolean) = viewModelScope.launch { prefs.setPreferEnglish(v) }
    fun setPopSort(v: Boolean) = viewModelScope.launch { prefs.setPopSort(v) }
    fun setUseUgcSource(v: Boolean) = viewModelScope.launch { prefs.setUseUgcSource(v) }
    fun setUseIndexServer(v: Boolean) = viewModelScope.launch { prefs.setUseIndexServer(v) }
    fun setIndexServers(v: String) = viewModelScope.launch { prefs.setIndexServers(v) }
    fun setSourceServer(v: String) = viewModelScope.launch { prefs.setSourceServer(v) }
    fun setTargetGameMode(v: String) = viewModelScope.launch { prefs.setTargetGameMode(v) }
    fun setCloseAfterLaunch(v: Boolean) = viewModelScope.launch { prefs.setCloseAfterLaunch(v) }

    // ── Update check ────────────────────────────────────────────

    fun checkForUpdate() {
        if (_isCheckingUpdate.value) return
        _isCheckingUpdate.value = true
        _updateError.value = null
        viewModelScope.launch {
            val result = updateRepo.checkForUpdate()
            result.onSuccess { info ->
                if (info != null) {
                    val remoteVer = try { Version(info.version) } catch (_: Exception) { null }
                    val localVer = try { Version(BuildConfig.VERSION_NAME) } catch (_: Exception) { null }
                    if (remoteVer != null && localVer != null && remoteVer > localVer) {
                        _updateInfo.value = info
                    } else {
                        _updateError.value = context.getString(R.string.update_already_latest, BuildConfig.VERSION_NAME)
                    }
                } else {
                    _updateError.value = context.getString(R.string.update_no_info)
                }
            }.onFailure {
                _updateError.value = context.getString(R.string.update_check_failed, it.message ?: "")
            }
            _isCheckingUpdate.value = false
        }
    }

    fun dismissUpdate() {
        _updateInfo.value = null
        _updateError.value = null
    }

    fun getDiagnosticLog(): List<AppLogger.LogEntry> = logger.snapshot()

    fun clearLog() = logger.clear()
}
