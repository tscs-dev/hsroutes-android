package me.zincbox.tscs.ui.splash

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.zincbox.tscs.R
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.StoragePermissionHelper
import me.zincbox.tscs.data.diagnostics.RequestContextLogger
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.NonCriticalWarning
import me.zincbox.tscs.data.repository.TelemetryRepository
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.StartupChecklistState
import me.zincbox.tscs.domain.model.TASK_UGC_POP
import me.zincbox.tscs.domain.model.TaskStatus
import me.zincbox.tscs.domain.usecase.RunStartupChecklistUseCase
import me.zincbox.tscs.domain.usecase.RunStartupChecklistUseCase.NotificationPhaseResult
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

sealed interface NavigationTarget {
    data object Main : NavigationTarget
}

@HiltViewModel
class SplashChecklistViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val runChecklist: RunStartupChecklistUseCase,
    private val permissionHelper: StoragePermissionHelper,
    private val catalogRepository: CatalogRepository,
    private val telemetryRepository: TelemetryRepository,
    private val inventoryManager: HmmsimInventoryManager,
    private val requestContextLogger: RequestContextLogger,
) : ViewModel() {
    private val log = AppLog.logger<SplashChecklistViewModel>()

    private val _state = MutableStateFlow(StartupChecklistState())
    val state: StateFlow<StartupChecklistState> = _state.asStateFlow()

    private val _navigationEvent = MutableSharedFlow<NavigationTarget>(extraBufferCapacity = 1)
    val navigationEvent: SharedFlow<NavigationTarget> = _navigationEvent.asSharedFlow()

    init {
        startChecklist()
    }

    fun onPermissionGranted() {
        startChecklist(skipPermission = true)
    }

    fun onNotificationPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        if (granted) {
            startChecklist(
                skipPermission = true,
                notificationResult = NotificationPhaseResult.GRANTED,
            )
        } else {
            if (!shouldShowRationale) {
                _state.value = _state.value.copy(notificationDeniedPermanently = true)
            }
        }
    }

    fun onSkipNotificationPermission() {
        startChecklist(
            skipPermission = true,
            notificationResult = NotificationPhaseResult.SKIPPED,
        )
    }

    fun onRetryFailed() {
        _state.value = StartupChecklistState()
        startChecklist(skipPermission = permissionHelper.hasPermission())
    }

    fun onEnterOffline() {
        viewModelScope.launch {
            catalogRepository.loadOfflineSnapshot()
            requestContextLogger.logSnapshot("offline")
            publishNonCriticalWarnings()
            _navigationEvent.emit(NavigationTarget.Main)
        }
    }

    /**
     * Called when the user dismisses the update sheet (only possible when dismissable).
     * Resumes the checklist from where it paused.
     */
    fun onUpdateDismissed() {
        viewModelScope.launch {
            runChecklist.resumeAfterUpdateDismissed(_state)
            logChecklistSnapshot()

            if (_state.value.phase == ChecklistPhase.DONE) {
                publishNonCriticalWarnings()
                kotlinx.coroutines.delay(800.milliseconds)
                _navigationEvent.emit(NavigationTarget.Main)
                launch {
                    telemetryRepository.reportStartup(inventoryManager.inventory.value)
                }
            }
        }
    }

    /** Collects WARNING-status tasks from the checklist and publishes them to the repository. */
    private fun publishNonCriticalWarnings() {
        val warnings = _state.value.tasks
            .filter { it.status == TaskStatus.WARNING }
            .mapNotNull { task ->
                val resId = when (task.id) {
                    TASK_UGC_POP -> R.string.explore_banner_ugc_failed
                    else -> null
                }
                resId?.let { NonCriticalWarning(messageResId = it, taskId = task.id) }
            }
        catalogRepository.setNonCriticalWarnings(warnings)
    }

    private suspend fun logChecklistSnapshot() {
        when (_state.value.phase) {
            ChecklistPhase.DONE,
            ChecklistPhase.FAILED,
            ChecklistPhase.UPDATE_AVAILABLE -> requestContextLogger.logSnapshot("startup-${_state.value.phase.name.lowercase()}")
            else -> Unit
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startChecklist(
        skipPermission: Boolean = permissionHelper.hasPermission(),
        notificationResult: NotificationPhaseResult =
            if (hasNotificationPermission()) NotificationPhaseResult.GRANTED
            else NotificationPhaseResult.NEEDS_CHECK,
    ) {
        if (!skipPermission) {
            log.warn("Storage permission not granted (sdk={})", Build.VERSION.SDK_INT)
        }
        viewModelScope.launch {
            runChecklist.run(_state, skipPermissionPhase = skipPermission, notificationResult = notificationResult)
            logChecklistSnapshot()

            if (_state.value.phase == ChecklistPhase.DONE) {
                // Brief delay so user can see all green checks
                kotlinx.coroutines.delay(800.milliseconds)
                _navigationEvent.emit(NavigationTarget.Main)

                // Post-checklist async tasks
                launch {
                    telemetryRepository.reportStartup(inventoryManager.inventory.value)
                }
            }
        }
    }
}
