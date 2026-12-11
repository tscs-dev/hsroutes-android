package me.zincbox.tscs.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.json.Json
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.data.dto.CatalogPackageDto
import me.zincbox.tscs.data.dto.PackDetailResponse
import me.zincbox.tscs.data.dto.PackFileDto
import me.zincbox.tscs.data.dto.UgcQueryResult
import me.zincbox.tscs.data.dto.UploaderDto
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.ContentRepository
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.data.repository.UgcRepository
import me.zincbox.tscs.data.transfer.DownloadScheduler
import me.zincbox.tscs.di.CatalogHttpClient
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.toDomainState
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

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
    val ugcStats: UgcQueryResult? = null,
    val ugcWebUrl: String? = null,
    val platformStates: Map<GamePlatform, DetailPlatformState> = emptyMap(),
    val effectivePlatform: GamePlatform? = null,
    val preferEnglish: Boolean = false,
    val homepage: String = "",
    val autoOpen: Boolean = false,
    val disallowSwitchTrain: Boolean = false,
)

@HiltViewModel
class PackDetailViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val contentRepo: ContentRepository,
    private val ugcRepo: UgcRepository,
    private val downloadRepo: DownloadRepository,
    private val inventoryManager: HmmsimInventoryManager,
    private val downloadScheduler: DownloadScheduler,
    private val gameDetector: GameEnvironmentDetector,
    private val prefs: AppPreferencesDataSource,
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val json: Json,
) : ViewModel() {

    private val _identifier = MutableStateFlow("")
    private val _detailResponse = MutableStateFlow<PackDetailResponse?>(null)
    private val _descriptionHtml = MutableStateFlow<String?>(null)
    private val _ugcStats = MutableStateFlow<UgcQueryResult?>(null)
    private val _isDetailLoading = MutableStateFlow(true)
    private val _detailError = MutableStateFlow<String?>(null)

    val state: StateFlow<PackDetailUiState> = combine(
        _identifier,
        catalogRepo.state,
        _detailResponse,
        _descriptionHtml,
        _ugcStats,
        _isDetailLoading,
        _detailError,
        downloadRepo.observeAll(),
        inventoryManager.inventory,
        gameDetector.effectivePlatform,
        prefs.preferEnglish,
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val id = args[0] as String
        val catalog = args[1] as me.zincbox.tscs.data.repository.CatalogState
        val detail = args[2] as PackDetailResponse?
        val html = args[3] as String?
        val ugc = args[4] as UgcQueryResult?
        val loading = args[5] as Boolean
        val error = args[6] as String?
        val tasks = args[7] as List<me.zincbox.tscs.core.database.DownloadTaskEntity>
        val inventory = args[8] as me.zincbox.tscs.domain.model.LocalInventory
        val effective = args[9] as GamePlatform?
        val english = args[10] as Boolean

        val pack = catalog.packages[id]
        val uploader = pack?.let { catalog.uploaders[it.uploader] }

        val platformStates = buildPlatformStates(id, detail, inventory, tasks)

        val ugcWebUrl = if (pack != null && catalog.endpoints.ugcServer != null) {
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
            ugcStats = ugc,
            ugcWebUrl = ugcWebUrl,
            platformStates = platformStates,
            effectivePlatform = effective,
            preferEnglish = english,
            homepage = detail?.homepage ?: "",
            autoOpen = detail?.autoOpen ?: false,
            disallowSwitchTrain = detail?.disallowSwitchTrain ?: false,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PackDetailUiState())

    fun loadPack(identifier: String) {
        if (_identifier.value == identifier && _detailResponse.value != null) return
        _identifier.value = identifier
        _isDetailLoading.value = true
        _detailError.value = null

        viewModelScope.launch {
            supervisorScope {
                val detailJob = async { fetchPackDetail(identifier) }
                val descJob = async { fetchDescription(identifier) }
                val ugcJob = async { fetchUgcStats(identifier) }
                detailJob.await()
                descJob.await()
                ugcJob.await()
            }
            _isDetailLoading.value = false
        }
    }

    private suspend fun fetchPackDetail(identifier: String) {
        val apiUrl = catalogRepo.state.value.source?.apiUrl ?: return
        try {
            val request = Request.Builder().url("$apiUrl/v2/mobile/packages/$identifier").build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string() ?: return
                    _detailResponse.value = json.decodeFromString<PackDetailResponse>(body)
                } else {
                    _detailError.value = "HTTP ${response.code}"
                }
            }
        } catch (e: Exception) {
            _detailError.value = "${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private suspend fun fetchDescription(identifier: String) {
        val result = contentRepo.fetchPackDescription(identifier)
        result.onSuccess { _descriptionHtml.value = it }
    }

    private suspend fun fetchUgcStats(identifier: String) {
        val pack = catalogRepo.state.value.packages[identifier] ?: return
        val version = pack.latestFiles.values.firstOrNull()?.version ?: return
        // Report view
        ugcRepo.reportView(identifier, version, pack.uploader)
        // Fetch stats
        val result = ugcRepo.queryStats(identifier, version, pack.uploader)
        result.onSuccess { _ugcStats.value = it }
    }

    private fun buildPlatformStates(
        packId: String,
        detail: PackDetailResponse?,
        inventory: me.zincbox.tscs.domain.model.LocalInventory,
        tasks: List<me.zincbox.tscs.core.database.DownloadTaskEntity>,
    ): Map<GamePlatform, DetailPlatformState> {
        val files = detail?.files ?: return emptyMap()
        val grouped = files.groupBy { GamePlatform.fromApiName(it.platform) }

        return grouped.mapNotNull { (platform, fileList) ->
            platform ?: return@mapNotNull null
            val sorted = fileList.sortedByDescending { try { Version(it.version) } catch (_: Exception) { Version("0") } }
            val latest = sorted.firstOrNull()
            val key = PackPlatformKey(packId, platform)
            val installed = inventory.activeVersions[key]?.version
            val hasUpdate = if (installed != null && latest != null) {
                try { Version(latest.version) > installed } catch (_: Exception) { false }
            } else false
            val task = tasks.find { it.packId == packId && it.platform == platform.apiName }
            platform to DetailPlatformState(
                installedVersion = installed,
                latestFile = latest,
                allFiles = sorted,
                hasUpdate = hasUpdate,
                downloadTask = task?.toDomainState(),
                canSwitchTrain = platform == GamePlatform.HMMSIM && installed != null,
            )
        }.toMap()
    }
}
