package me.zincbox.tscs.ui.splash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.zincbox.tscs.core.storage.StoragePermissionHelper
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.TelemetryRepository
import me.zincbox.tscs.data.repository.UpdateRepository
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.StartupChecklistState
import me.zincbox.tscs.domain.usecase.RunStartupChecklistUseCase
import javax.inject.Inject

sealed interface NavigationTarget {
    data object Main : NavigationTarget
}

@HiltViewModel
class SplashChecklistViewModel @Inject constructor(
    private val runChecklist: RunStartupChecklistUseCase,
    private val permissionHelper: StoragePermissionHelper,
    private val catalogRepository: CatalogRepository,
    private val telemetryRepository: TelemetryRepository,
    private val updateRepository: UpdateRepository,
    private val inventoryManager: HmmsimInventoryManager,
) : ViewModel() {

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

    fun onRetryFailed() {
        _state.value = StartupChecklistState()
        startChecklist(skipPermission = permissionHelper.hasPermission())
    }

    fun onEnterOffline() {
        viewModelScope.launch {
            catalogRepository.loadOfflineSnapshot()
            _navigationEvent.emit(NavigationTarget.Main)
        }
    }

    private fun startChecklist(skipPermission: Boolean = permissionHelper.hasPermission()) {
        viewModelScope.launch {
            runChecklist.run(_state, skipPermissionPhase = skipPermission)

            if (_state.value.phase == ChecklistPhase.DONE) {
                // Brief delay so user can see all green checks
                kotlinx.coroutines.delay(800)
                _navigationEvent.emit(NavigationTarget.Main)

                // Post-checklist async tasks
                launch {
                    telemetryRepository.reportStartup(inventoryManager.inventory.value)
                }
                launch {
                    updateRepository.checkForUpdate()
                    // TODO: M5 will show AppUpdateDialog based on the result
                }
            }
        }
    }
}
