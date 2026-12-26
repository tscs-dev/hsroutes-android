package me.zincbox.tscs.ui.trainswitch

import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.common.chooseBilingual
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.FilenameCodec
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.core.storage.ZipInspectResult
import me.zincbox.tscs.core.storage.ZipInspectionCache
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.model.LocalPackInfo
import me.zincbox.tscs.domain.model.SwitchResult
import me.zincbox.tscs.domain.model.TrainSwitchUiState
import me.zincbox.tscs.domain.usecase.TrainSwitchEngine
import javax.inject.Inject

@HiltViewModel
class TrainSwitchViewModel @Inject constructor(
    private val inventoryManager: HmmsimInventoryManager,
    private val inspectionCache: ZipInspectionCache,
    private val catalogRepo: CatalogRepository,
    private val engine: TrainSwitchEngine,
    private val workspace: ExternalWorkspace,
    private val prefs: AppPreferencesDataSource,
) : ViewModel() {
    private val log = AppLog.logger<TrainSwitchViewModel>()

    private val _state = MutableStateFlow(TrainSwitchUiState())
    val state: StateFlow<TrainSwitchUiState> = _state.asStateFlow()

    private var switchJob: Job? = null
    private var initialized = false

    /**
     * Loads H2 packs with ZIP inspection data. Called once when the screen appears.
     * If [preSelectedRoutePackId] is non-null, auto-selects and jumps to step 2.
     */
    fun initialize(preSelectedRoutePackId: String?) {
        if (initialized) return
        initialized = true
        viewModelScope.launch {
            _state.update { it.copy(isLoadingPacks = true) }

            val inventory = inventoryManager.inventory.value
            val english = try { prefs.preferEnglish.first() } catch (_: Exception) { false }
            val catalogPacks = catalogRepo.state.value.packages

            val h2Bcs = inventory.bcsGrouped
                .filter { (key, _) -> key.platform == GamePlatform.HMMSIM }
                .flatMap { (_, files) -> files }
                .distinctBy { it.file.absolutePath }

            val h2Unmanaged = inventory.unmanagedFiles
                .filter { it.platform == GamePlatform.HMMSIM }
                .sortedWith(compareBy({ it.displayName.lowercase() }, { it.file.absolutePath }))

            val packs = h2Bcs.map { bcs -> buildLocalPackInfo(bcs, english, catalogPacks) } +
                h2Unmanaged.map { unmanaged -> buildLocalPackInfo(unmanaged, english, catalogPacks) }
            _state.update { it.copy(h2Packs = packs, isLoadingPacks = false) }

            if (preSelectedRoutePackId != null) {
                val preSelected = packs.find { it.packId == preSelectedRoutePackId && it.canSwitchTrain }
                if (preSelected != null) {
                    _state.update { it.copy(selectedRoutePack = preSelected, step = 2) }
                }
            }
        }
    }

    private suspend fun buildLocalPackInfo(
        bcs: ParsedLocalFile.ManagedBcs,
        english: Boolean,
        catalogPacks: Map<String, me.zincbox.tscs.data.dto.CatalogPackageDto>,
    ): LocalPackInfo {
        val result = inspectionCache.getOrInspect(bcs.file)
        val inspected = result as? ZipInspectResult.Inspected

        val catalogPack = catalogPacks[bcs.packId]
        val displayName = if (catalogPack != null) {
            chooseBilingual(catalogPack.nameLo, catalogPack.nameEn, english).ifBlank { bcs.packId }
        } else {
            bcs.packId
        }

        return LocalPackInfo(
            file = bcs.file,
            packId = bcs.packId,
            version = bcs.version,
            sizeBytes = bcs.sizeBytes,
            displayName = displayName,
            canSwitchTrain = inspected?.canSwitchTrain ?: false,
            isValidPackForTrainSwitching = inspected?.isValidHmmsimBvePack ?: false,
            trainFolders = inspected?.trainFolders ?: emptyList(),
        )
    }

    private suspend fun buildLocalPackInfo(
        unmanaged: ParsedLocalFile.UnmanagedExternal,
        english: Boolean,
        catalogPacks: Map<String, me.zincbox.tscs.data.dto.CatalogPackageDto>,
    ): LocalPackInfo {
        val packId = FilenameCodec.unmanagedPackId(unmanaged.file.name)
        val inspected = inspectionCache.getOrInspect(unmanaged.file) as? ZipInspectResult.Inspected
        val catalogPack = catalogPacks[packId]
        val displayName = if (catalogPack != null) {
            chooseBilingual(catalogPack.nameLo, catalogPack.nameEn, english).ifBlank { packId }
        } else {
            FilenameCodec.trimEncryptedName(packId).ifBlank { packId }
        }

        return LocalPackInfo(
            file = unmanaged.file,
            packId = packId,
            version = Version("1.0"),
            sizeBytes = unmanaged.sizeBytes,
            displayName = displayName,
            canSwitchTrain = inspected?.canSwitchTrain ?: false,
            isValidPackForTrainSwitching = inspected?.isValidHmmsimBvePack ?: false,
            trainFolders = inspected?.trainFolders ?: emptyList(),
        )
    }

    fun selectRoutePack(pack: LocalPackInfo) {
        _state.update { it.copy(selectedRoutePack = pack) }
    }

    fun selectTrainPack(pack: LocalPackInfo) {
        _state.update {
            it.copy(
                selectedTrainPack = pack,
                availableTrainFolders = pack.trainFolders,
                selectedTrains = emptySet(),
            )
        }
    }

    fun toggleTrain(trainName: String) {
        _state.update {
            val current = it.selectedTrains
            val updated = if (trainName in current) current - trainName else current + trainName
            it.copy(selectedTrains = updated)
        }
    }

    fun goToStep(step: Int) {
        if (_state.value.isRunning) return
        _state.update { it.copy(step = step) }
    }

    fun startSwitch() {
        if (switchJob?.isActive == true || _state.value.isRunning) return
        val current = _state.value
        val routePack = current.selectedRoutePack ?: return
        val trainPack = current.selectedTrainPack ?: return
        val trains = current.selectedTrains.toList().sorted()
        if (trains.isEmpty()) return

        // Check available storage
        val hmmsimDir = workspace.getHmmsimDir()
        val requiredBytes = routePack.sizeBytes + trainPack.sizeBytes
        try {
            val stat = StatFs(hmmsimDir.path)
            if (stat.availableBytes < requiredBytes) {
                log.warn("Train switch blocked: need {} bytes, available {} bytes", requiredBytes, stat.availableBytes)
                val reqMb = requiredBytes / (1024 * 1024)
                val availMb = stat.availableBytes / (1024 * 1024)
                _state.update {
                    it.copy(
                        step = 4,
                        isRunning = false,
                        result = SwitchResult.Error("存储空间不足（需要 ${reqMb}MB，可用 ${availMb}MB）"),
                    )
                }
                return
            }
        } catch (_: Exception) { /* proceed if StatFs fails */ }

        _state.update { it.copy(step = 4, isRunning = true, progress = null, result = null) }

        switchJob = viewModelScope.launch {
            try {
                val result = engine.execute(
                    routePackFile = routePack.file,
                    trainPackFile = trainPack.file,
                    selectedTrains = trains,
                    routePackId = routePack.packId,
                    onProgress = { progress ->
                        _state.update { it.copy(progress = progress) }
                    },
                )

                result.fold(
                    onSuccess = { file ->
                        _state.update { it.copy(result = SwitchResult.Success(file)) }
                    },
                    onFailure = { e ->
                        _state.update {
                            it.copy(result = SwitchResult.Error(e.toUserFriendlyString()))
                        }
                    },
                )
            } finally {
                _state.update { it.copy(isRunning = false) }
            }
        }
    }

    fun retrySwitch() {
        _state.update { it.copy(result = null) }
        startSwitch()
    }

    /**
     * Cancels the running switch operation and cleans up.
     * Called when the user confirms leaving during an active operation.
     */
    fun cancelOperation() {
        if (switchJob != null) {
            log.info("Train switch cancelled")
        }
        switchJob?.cancel()
        switchJob = null
        _state.update { it.copy(isRunning = false, result = null) }
    }

    override fun onCleared() {
        switchJob?.cancel()
    }
}
