package me.zincbox.tscs.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.storage.HmmsimInstaller
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.LegacyInstaller
import me.zincbox.tscs.core.storage.PlatformInstaller
import me.zincbox.tscs.core.storage.ZipInspectResult
import me.zincbox.tscs.core.storage.ZipInspectionCache
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.PackDetailResponse
import me.zincbox.tscs.data.dto.PackFileDto
import me.zincbox.tscs.data.dto.UgcPopEntry
import me.zincbox.tscs.data.dto.UploaderDto
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.ContentRepository
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.data.repository.TelemetryRepository
import me.zincbox.tscs.data.repository.UgcRepository
import me.zincbox.tscs.data.transfer.DownloadScheduler
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.PreDownloadAction
import me.zincbox.tscs.domain.model.toDomainState
import me.zincbox.tscs.domain.usecase.ResolveDownloadActionUseCase
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

data class DetailPlatformState(
    val installedVersion: Version?,
    val latestFile: PackFileDto?,
    val allFiles: List<PackFileDto>,
    val hasUpdate: Boolean,
    val downloadTask: DownloadTaskState?,
    val canSwitchTrain: Boolean,
)

data class PackDetailUiState(
    val identifier: String = "",
    val catalogPack: CatalogPackageDto? = null,
    val uploader: UploaderDto? = null,
    val detailResponse: PackDetailResponse? = null,
    val isDetailLoading: Boolean = true,
    val detailError: String? = null,
    val descriptionHtml: String? = null,
    val ugcPop: UgcPopEntry? = null,
    val ugcWebUrl: String? = null,
    val platformStates: Map<GamePlatform, DetailPlatformState> = emptyMap(),
    val effectivePlatform: GamePlatform? = null,
    val preferEnglish: Boolean = false,
    val homepage: String = "",
    val autoOpen: Boolean = false,
    val disallowSwitchTrain: Boolean = false,
    val isOffline: Boolean = false,
)

@HiltViewModel
class PackDetailViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val contentRepo: ContentRepository,
    private val ugcRepo: UgcRepository,
    private val downloadRepo: DownloadRepository,
    private val inventoryManager: HmmsimInventoryManager,
    private val downloadScheduler: DownloadScheduler,
    gameDetector: GameEnvironmentDetector,
    private val prefs: AppPreferencesDataSource,
    private val resolveAction: ResolveDownloadActionUseCase,
    private val workspace: ExternalWorkspace,
    private val telemetryRepo: TelemetryRepository,
    private val logger: AppLogger,
    private val zipInspectionCache: ZipInspectionCache,
    @HmmsimInstaller private val hmmsimInstaller: PlatformInstaller,
    @LegacyInstaller private val legacyInstaller: PlatformInstaller,
) : ViewModel() {

    private val _identifier = MutableStateFlow("")
    private val _detailResponse = MutableStateFlow<PackDetailResponse?>(null)
    private val _descriptionHtml = MutableStateFlow<String?>(null)
    private val _isDetailLoading = MutableStateFlow(true)
    private val _detailError = MutableStateFlow<String?>(null)

    /**
     * Precise canSwitchTrain per platform, populated asynchronously
     * via [ZipInspectionCache] after inventory changes.
     */
    private val _preciseCanSwitchTrain = MutableStateFlow<Map<GamePlatform, Boolean>>(emptyMap())

    // Download action UI state
    private val _webSheetAction = MutableStateFlow<PreDownloadAction.ShowWebSheet?>(null)
    val webSheetAction: StateFlow<PreDownloadAction.ShowWebSheet?> = _webSheetAction
    private val _browseOnlyUrl = MutableStateFlow<String?>(null)
    val browseOnlyUrl: StateFlow<String?> = _browseOnlyUrl
    private val _uninstallConfirm = MutableStateFlow<Pair<String, GamePlatform>?>(null)
    val uninstallConfirm: StateFlow<Pair<String, GamePlatform>?> = _uninstallConfirm
    private val _versionChangeConfirm = MutableStateFlow<PreDownloadAction.ConfirmVersionChange?>(null)
    val versionChangeConfirm: StateFlow<PreDownloadAction.ConfirmVersionChange?> = _versionChangeConfirm

    val state: StateFlow<PackDetailUiState> = combine(
        _identifier,
        catalogRepo.state,
        _detailResponse,
        _descriptionHtml,
        _isDetailLoading,
        _detailError,
        downloadRepo.observeAll(),
        inventoryManager.inventory,
        gameDetector.effectivePlatform,
        prefs.preferEnglish,
        prefs.useUgcSource,
        _preciseCanSwitchTrain,
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val id = args[0] as String
        val catalog = args[1] as me.zincbox.tscs.data.repository.CatalogState
        val detail = args[2] as PackDetailResponse?
        val html = args[3] as String?
        val loading = args[4] as Boolean
        val error = args[5] as String?
        val tasks = args[6] as List<DownloadTaskEntity>
        val inventory = args[7] as me.zincbox.tscs.domain.model.LocalInventory
        val effective = args[8] as GamePlatform?
        val english = args[9] as Boolean
        val ugcEnabled = args[10] as Boolean
        val preciseSwitch = args[11] as Map<GamePlatform, Boolean>

        val pack = catalog.packages[id]
        val uploader = pack?.let { catalog.uploaders[it.uploader] }

        val platformStates = buildPlatformStates(id, detail, inventory, tasks, preciseSwitch)

        val ugcPop = if (ugcEnabled) catalog.ugcPopMap[id] else null

        val ugcWebUrl = if (ugcEnabled && pack != null && catalog.endpoints.ugcServer != null) {
            ugcRepo.buildUgcWebUrl(id, pack.latestFiles.values.firstOrNull()?.version ?: "", pack.uploader)
        } else null

        PackDetailUiState(
            identifier = id,
            catalogPack = pack,
            uploader = uploader,
            detailResponse = detail,
            isDetailLoading = loading,
            detailError = error,
            descriptionHtml = html,
            ugcPop = ugcPop,
            ugcWebUrl = ugcWebUrl,
            platformStates = platformStates,
            effectivePlatform = effective,
            preferEnglish = english,
            homepage = detail?.homepage ?: "",
            autoOpen = detail?.autoOpen ?: false,
            disallowSwitchTrain = detail?.disallowSwitchTrain ?: false,
            isOffline = catalog.isOfflineSnapshot,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PackDetailUiState())

    fun loadPack(identifier: String) {
        if (_identifier.value == identifier && _detailResponse.value != null) return
        _identifier.value = identifier
        _isDetailLoading.value = true
        _detailError.value = null
        refreshCanSwitchTrain(identifier)

        viewModelScope.launch {
            val ugcEnabled = try {
                prefs.useUgcSource.first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                true
            }
            if (ugcEnabled) {
                try {
                    reportView(identifier)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 上报失败不影响主流程
                }
            }
        }

        viewModelScope.launch {
            try {
                supervisorScope {
                    val detailJob = async { fetchPackDetail(identifier) }
                    val descJob = async { fetchDescription(identifier) }
                    detailJob.await()
                    descJob.await()
                }
            } finally {
                _isDetailLoading.value = false
            }
        }
    }

    private suspend fun fetchPackDetail(identifier: String) {
        catalogRepo.fetchPackDetail(identifier)
            .onSuccess { _detailResponse.value = it }
            .onFailure { _detailError.value = it.toUserFriendlyString() }
    }

    private suspend fun fetchDescription(identifier: String) {
        val result = contentRepo.fetchPackDescription(identifier)
        result.onSuccess { _descriptionHtml.value = it }
    }

    private suspend fun reportView(identifier: String) {
        val pack = catalogRepo.state.value.packages[identifier] ?: return
        val version = pack.latestFiles.values.firstOrNull()?.version ?: return
        ugcRepo.reportView(identifier, version, pack.uploader)
    }

    // ── Download / Update / Cancel / Uninstall actions ────────────

    fun startDownload(platform: GamePlatform, file: PackFileDto?, installMode: InstallMode) {
        val pack = state.value.catalogPack ?: return
        val f = file ?: return
        val detail = state.value.detailResponse

        viewModelScope.launch {
            try {
                val action = resolveAction.resolveWithDetailFlags(
                    pack = pack,
                    file = f,
                    platform = platform,
                    installMode = installMode,
                    autoOpen = detail?.autoOpen ?: false,
                    homepage = detail?.homepage ?: "",
                )
                when (action) {
                    is PreDownloadAction.DirectEnqueue -> enqueueDownload(action.params)
                    is PreDownloadAction.ShowWebSheet -> _webSheetAction.value = action
                    is PreDownloadAction.BrowseOnly -> _browseOnlyUrl.value = action.homepageUrl
                    is PreDownloadAction.ConfirmVersionChange -> {
                        _versionChangeConfirm.value = action
                    }
                }
            } catch (e: me.zincbox.tscs.domain.usecase.StorageNotGrantedException) {
                logger.error(TAG, "Storage permission not granted for download")
            }
        }
    }

    fun confirmVersionChange() {
        val action = _versionChangeConfirm.value ?: return
        _versionChangeConfirm.value = null
        enqueueDownload(action.params)
    }

    fun dismissVersionChangeConfirm() {
        _versionChangeConfirm.value = null
    }

    fun enqueueDownload(params: EnqueueParams) {
        viewModelScope.launch(Dispatchers.IO) {
            val tempPath = "${workspace.getDownloadsDir().absolutePath}/" +
                "${params.packId}_${params.platform.apiName}_${params.targetVersion}.part"

            val entity = DownloadTaskEntity(
                packId = params.packId,
                platform = params.platform.apiName,
                authorEmail = params.authorEmail,
                targetVersion = params.targetVersion,
                installMode = params.installMode,
                titleLo = params.titleLo,
                titleEn = params.titleEn,
                thumbnailUrl = params.thumbnailUrl,
                entryDownloadUrl = params.entryDownloadUrl,
                referer = params.referer,
                throttleValue = params.throttleValue,
                tempFilePath = tempPath,
            )
            downloadRepo.upsert(entity)
            downloadScheduler.schedule(params.packId, params.platform.apiName)
            logger.info(TAG, "Enqueued download: ${params.packId} (${params.platform.apiName}) v${params.targetVersion}")
        }
        _webSheetAction.value = null
    }

    fun enqueueFromWebIntercept(
        params: EnqueueParams,
        interceptedUrl: String,
        cookie: String?,
        referer: String?,
        userAgent: String?,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val tempPath = "${workspace.getDownloadsDir().absolutePath}/" +
                "${params.packId}_${params.platform.apiName}_${params.targetVersion}.part"

            val entity = DownloadTaskEntity(
                packId = params.packId,
                platform = params.platform.apiName,
                authorEmail = params.authorEmail,
                targetVersion = params.targetVersion,
                installMode = params.installMode,
                titleLo = params.titleLo,
                titleEn = params.titleEn,
                thumbnailUrl = params.thumbnailUrl,
                entryDownloadUrl = interceptedUrl,
                referer = referer ?: params.referer,
                cookie = cookie,
                userAgentOverride = userAgent,
                throttleValue = params.throttleValue,
                tempFilePath = tempPath,
            )
            downloadRepo.upsert(entity)
            downloadScheduler.schedule(params.packId, params.platform.apiName)
            logger.info(TAG, "Enqueued from web intercept: ${params.packId} (${params.platform.apiName})")
        }
        _webSheetAction.value = null
    }

    fun cancelDownload(packId: String, platform: GamePlatform) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepo.cancelAndCleanup(packId, platform.apiName)
            logger.info(TAG, "Cancelled download: $packId (${platform.apiName})")
        }
    }

    fun pauseTask(packId: String, platform: GamePlatform) {
        viewModelScope.launch(Dispatchers.IO) { downloadRepo.pauseTask(packId, platform.apiName) }
    }

    fun resumeTask(packId: String, platform: GamePlatform) {
        viewModelScope.launch(Dispatchers.IO) { downloadRepo.resumeTask(packId, platform.apiName) }
    }

    fun retryTask(packId: String, platform: GamePlatform) {
        viewModelScope.launch(Dispatchers.IO) { downloadRepo.resumeTask(packId, platform.apiName) }
    }

    fun requestUninstall(packId: String, platform: GamePlatform) {
        _uninstallConfirm.value = packId to platform
    }

    fun dismissUninstallConfirm() {
        _uninstallConfirm.value = null
    }

    fun confirmUninstall(packId: String, platform: GamePlatform) {
        _uninstallConfirm.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val inventory = inventoryManager.inventory.value
            val key = PackPlatformKey(packId, platform)
            val files = inventory.bcsGrouped[key] ?: emptyList()
            val installer = installerFor(platform)
            var deleted = 0
            for ((file) in files) {
                try {
                    if (installer.uninstall(file)) deleted++
                } catch (_: Exception) {}
            }
            if (deleted > 0) {
                inventoryManager.refresh()
                if (platform != GamePlatform.HMMSIM_LEGACY) {
                    // HACK: As Hmmsim Legacy requires manual importing, it is natural for a player
                    // to remove the file after importing it. Don't report this as an uninstallation.
                    telemetryRepo.reportPackageRemove("${packId}_${platform.apiName}")
                }
                logger.info(TAG, "Uninstalled $packId (${platform.apiName}): $deleted files removed")
            }
        }
    }

    private fun installerFor(platform: GamePlatform): PlatformInstaller = when (platform) {
        GamePlatform.HMMSIM -> hmmsimInstaller
        GamePlatform.HMMSIM_LEGACY -> legacyInstaller
    }

    fun dismissWebSheet() {
        _webSheetAction.value = null
    }

    fun dismissBrowseOnly() {
        _browseOnlyUrl.value = null
    }

    /** Triggers precise canSwitchTrain check via [ZipInspectionCache]. */
    private fun refreshCanSwitchTrain(packId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val inventory = inventoryManager.inventory.value
            val key = PackPlatformKey(packId, GamePlatform.HMMSIM)
            val bcsFile = inventory.activeVersions[key]?.file
            if (bcsFile != null && bcsFile.exists()) {
                val result = zipInspectionCache.getOrInspect(bcsFile)
                val canSwitch = result is ZipInspectResult.Inspected && result.canSwitchTrain
                _preciseCanSwitchTrain.value = mapOf(GamePlatform.HMMSIM to canSwitch)
            } else {
                _preciseCanSwitchTrain.value = mapOf(GamePlatform.HMMSIM to false)
            }
        }
    }

    private fun buildPlatformStates(
        packId: String,
        detail: PackDetailResponse?,
        inventory: me.zincbox.tscs.domain.model.LocalInventory,
        tasks: List<DownloadTaskEntity>,
        preciseCanSwitchTrain: Map<GamePlatform, Boolean>,
    ): Map<GamePlatform, DetailPlatformState> {
        val files = detail?.files ?: return emptyMap()
        val grouped = files.groupBy { GamePlatform.fromApiName(it.platform) }

        return grouped.mapNotNull { (platform, fileList) ->
            platform ?: return@mapNotNull null
            val sorted = fileList.sortedByDescending { try { Version(it.version) } catch (_: Exception) { Version("0") } }
            val latest = sorted.firstOrNull()
            val key = PackPlatformKey(packId, platform)
            val installed = inventory.activeVersions[key]?.version
            val hasUpdate =
                installed != null && latest != null && try { Version(latest.version) > installed } catch (_: Exception) { false }
            val task = tasks.find { it.packId == packId && it.platform == platform.apiName }
            val canSwitch = preciseCanSwitchTrain[platform]
                ?: (platform == GamePlatform.HMMSIM && installed != null)
            platform to DetailPlatformState(
                installedVersion = installed,
                latestFile = latest,
                allFiles = sorted,
                hasUpdate = hasUpdate,
                downloadTask = task?.toDomainState(),
                canSwitchTrain = canSwitch,
            )
        }.toMap()
    }

    companion object {

        private const val TAG = "PackDetail"
    }
}
