package me.zincbox.tscs.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.database.DownloadTaskEntity
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.storage.HmmsimInstaller
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.LegacyInstaller
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.core.storage.PlatformInstaller
import me.zincbox.tscs.core.storage.StoragePermissionHelper
import me.zincbox.tscs.core.storage.ZipInspectResult
import me.zincbox.tscs.core.storage.ZipInspectionCache
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.PackDetailResponse
import me.zincbox.tscs.data.dto.PackFileDto
import me.zincbox.tscs.data.dto.UgcPopEntry
import me.zincbox.tscs.data.dto.UploaderDto
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.DetailRepository
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.data.repository.UgcRepository
import me.zincbox.tscs.data.telemetry.RemovalReason
import me.zincbox.tscs.data.telemetry.Telemetry
import me.zincbox.tscs.data.transfer.DownloadScheduler
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.domain.model.EnqueueParams
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.toDomainState
import me.zincbox.tscs.domain.usecase.ResolveDownloadActionUseCase
import java.io.File
import java.util.UUID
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

private data class ActiveSwitchTarget(
    val packId: String,
    val file: File?,
    val comparisonKey: Triple<String?, Long?, Long?>?,
)

@HiltViewModel
class PackDetailViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val detailRepo: DetailRepository,
    private val ugcRepo: UgcRepository,
    private val downloadRepo: DownloadRepository,
    private val inventoryManager: HmmsimInventoryManager,
    private val downloadScheduler: DownloadScheduler,
    gameDetector: GameEnvironmentDetector,
    private val prefs: AppPreferencesDataSource,
    private val resolveAction: ResolveDownloadActionUseCase,
    private val workspace: ExternalWorkspace,
    private val permissionHelper: StoragePermissionHelper,
    private val telemetry: Telemetry,
    private val zipInspectionCache: ZipInspectionCache,
    @HmmsimInstaller private val hmmsimInstaller: PlatformInstaller,
    @LegacyInstaller private val legacyInstaller: PlatformInstaller,
) : ViewModel() {
    private val log = AppLog.logger<PackDetailViewModel>()

    private val _identifier = MutableStateFlow("")
    private val _detailResponse = MutableStateFlow<PackDetailResponse?>(null)
    private val _isDetailLoading = MutableStateFlow(true)
    private val _detailError = MutableStateFlow<String?>(null)

    /**
     * Precise canSwitchTrain per platform, populated asynchronously
     * via [ZipInspectionCache] after inventory changes.
     */
    private val _preciseCanSwitchTrain = MutableStateFlow<Map<GamePlatform, Boolean>>(emptyMap())

    // Download flow UI state
    private val downloadFlow = DownloadFlowController()
    val downloadOverlay: StateFlow<DownloadOverlayState?> = downloadFlow.overlay
    private val _uninstallConfirm = MutableStateFlow<Pair<String, GamePlatform>?>(null)
    val uninstallConfirm: StateFlow<Pair<String, GamePlatform>?> = _uninstallConfirm
    private val _storagePermissionPrompt = MutableStateFlow(false)
    val storagePermissionPrompt: StateFlow<Boolean> = _storagePermissionPrompt.asStateFlow()

    init {
        viewModelScope.launch {
            combine(_identifier, inventoryManager.inventory) { identifier, inventory ->
                if (identifier.isBlank()) {
                    null
                } else {
                    val file = inventory.activeVersions[PackPlatformKey(identifier, GamePlatform.HMMSIM)]?.file
                    ActiveSwitchTarget(
                        packId = identifier,
                        file = file,
                        comparisonKey = file?.let {
                            Triple(it.absolutePath, it.lastModified(), it.length())
                        },
                    )
                }
            }
                .filterNotNull()
                .distinctUntilChanged { old, new ->
                    old.packId == new.packId && old.comparisonKey == new.comparisonKey
                }
                .collectLatest { target ->
                    val canSwitch = if (target.file != null && target.file.exists()) {
                        val result = zipInspectionCache.getOrInspect(target.file)
                        result is ZipInspectResult.Inspected && result.canSwitchTrain
                    } else {
                        false
                    }
                    if (_identifier.value == target.packId) {
                        _preciseCanSwitchTrain.value = mapOf(GamePlatform.HMMSIM to canSwitch)
                    }
                }
        }
    }

    @Suppress("UNCHECKED_CAST")
    val state: StateFlow<PackDetailUiState> = combine(
        _identifier,
        catalogRepo.state,
        _detailResponse,
        _isDetailLoading,
        _detailError,
        downloadRepo.observeAll(),
        inventoryManager.inventory,
        gameDetector.effectivePlatform,
        prefs.preferEnglish,
        prefs.useUgcSource,
        _preciseCanSwitchTrain,
    ) { args ->
        val id = args[0] as String
        val catalog = args[1] as me.zincbox.tscs.data.repository.CatalogState
        val detail = args[2] as PackDetailResponse?
        val loading = args[3] as Boolean
        val error = args[4] as String?
        val tasks = args[5] as List<DownloadTaskEntity>
        val inventory = args[6] as me.zincbox.tscs.domain.model.LocalInventory
        val effective = args[7] as GamePlatform?
        val english = args[8] as Boolean
        val ugcEnabled = args[9] as Boolean
        val preciseSwitch = args[10] as Map<GamePlatform, Boolean>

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
            descriptionHtml = detail?.description,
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
        if (_identifier.value != identifier) {
            _preciseCanSwitchTrain.value = emptyMap()
        }
        _identifier.value = identifier
        _isDetailLoading.value = true
        _detailError.value = null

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
                fetchPackDetail(identifier)
            } finally {
                _isDetailLoading.value = false
            }
        }
    }

    private suspend fun fetchPackDetail(identifier: String) {
        detailRepo.fetchPackDetail(identifier)
            .onSuccess { _detailResponse.value = it }
            .onFailure { _detailError.value = it.toUserFriendlyString() }
    }

    fun retryDetail() {
        val identifier = _identifier.value
        if (identifier.isBlank() || _isDetailLoading.value) return
        _detailError.value = null
        _isDetailLoading.value = true
        viewModelScope.launch {
            try {
                fetchPackDetail(identifier)
            } finally {
                _isDetailLoading.value = false
            }
        }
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
                downloadFlow.onResolved(action)?.let(::handleFlowCommit)
            } catch (_: me.zincbox.tscs.domain.usecase.StorageNotGrantedException) {
                log.warn("Storage permission not granted for download: {} ({})", pack.identifier, platform.apiName)
                promptStoragePermission()
            }
        }
    }

    fun confirmVersionChange(overlay: DownloadOverlayState.VersionConfirm) {
        downloadFlow.confirmVersionChange(overlay)?.let(::handleFlowCommit)
    }

    fun dismissVersionChangeConfirm(overlay: DownloadOverlayState.VersionConfirm) {
        downloadFlow.dismissVersionChangeConfirm(overlay)
    }

    /**
     * Continue the current notice, whether from its "Continue Download" button or the
     * `hsroutes:///ui/download/continue` link. Final guided/source pages cannot advance here.
     */
    fun continueDownloadFlow(overlay: DownloadOverlayState.WebStep) {
        downloadFlow.continueNotice(overlay)?.let(::handleFlowCommit)
    }

    private fun handleFlowCommit(commit: DownloadFlowCommit) {
        when (commit) {
            is DownloadFlowCommit.Enqueue -> enqueueDownload(commit.params)
            is DownloadFlowCommit.EnqueueIntercepted -> enqueueFromWebIntercept(
                commit.params,
                commit.interceptedUrl,
                commit.cookie,
                commit.referer,
                commit.userAgent,
            )
        }
    }

    private fun enqueueDownload(params: EnqueueParams) {
        if (!permissionHelper.hasPermission()) {
            log.warn("Storage permission missing; cannot enqueue download: {}", params.packId)
            promptStoragePermission()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val tempPath = File(
                workspace.getDownloadsDir(),
                "download_${UUID.randomUUID()}.part",
            ).absolutePath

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
            log.info(
                "Enqueued download: {} ({}) v{}",
                params.packId, params.platform.apiName, params.targetVersion,
            )
        }
    }

    /**
     * Called only by the final guided/source-choice page. Notice and browse pages never
     * receive this callback, so their download triggers cannot enqueue a task.
     */
    fun onWebDownloadIntercepted(
        overlay: DownloadOverlayState.WebStep,
        interceptedUrl: String,
        cookie: String?,
        referer: String?,
        userAgent: String?,
    ) {
        downloadFlow.onWebDownloadIntercepted(
            overlay, interceptedUrl, cookie, referer, userAgent,
        )?.let(::handleFlowCommit)
    }

    private fun enqueueFromWebIntercept(
        params: EnqueueParams,
        interceptedUrl: String,
        cookie: String?,
        referer: String?,
        userAgent: String?,
    ) {
        if (!permissionHelper.hasPermission()) {
            log.warn("Storage permission missing; cannot enqueue intercepted download: {}", params.packId)
            promptStoragePermission()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val tempPath = File(
                workspace.getDownloadsDir(),
                "download_${UUID.randomUUID()}.part",
            ).absolutePath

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
            log.info("Enqueued from web intercept: {} ({})", params.packId, params.platform.apiName)
        }
    }

    fun cancelDownload(packId: String, platform: GamePlatform) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepo.cancelAndCleanup(packId, platform.apiName)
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
            val removed = mutableListOf<ParsedLocalFile>()
            for (bcs in files) {
                try {
                    if (installer.uninstall(bcs.file)) removed += bcs
                } catch (_: Exception) {}
            }
            if (removed.isNotEmpty()) {
                inventoryManager.refresh()
                telemetry.recordFilesRemoved(removed, RemovalReason.forUserDeleted(removed.first()))
                log.info("Uninstalled {} ({}): {} files removed", packId, platform.apiName, removed.size)
            }
        }
    }

    private fun installerFor(platform: GamePlatform): PlatformInstaller = when (platform) {
        GamePlatform.HMMSIM -> hmmsimInstaller
        GamePlatform.HMMSIM_LEGACY -> legacyInstaller
    }

    fun dismissDownloadOverlay(overlay: DownloadOverlayState) {
        downloadFlow.dismiss(overlay)
    }

    fun consumeStoragePermissionPrompt() {
        _storagePermissionPrompt.value = false
    }

    private fun promptStoragePermission() {
        _storagePermissionPrompt.value = true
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
}
