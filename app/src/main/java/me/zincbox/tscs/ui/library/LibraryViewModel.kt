package me.zincbox.tscs.ui.library

import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.FilenameCodec
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.storage.HmmsimInstaller
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.core.storage.LegacyInstaller
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.core.storage.PlatformInstaller
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.data.telemetry.RemovalReason
import me.zincbox.tscs.data.telemetry.Telemetry
import me.zincbox.tscs.domain.model.DelistedPackInfo
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.domain.model.PackPlatformKey
import me.zincbox.tscs.domain.model.PlatformLocalState
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.domain.model.matchesSearchQuery
import me.zincbox.tscs.domain.model.toDomainState
import me.zincbox.tscs.domain.usecase.ObserveRichCatalogUseCase
import java.io.File
import javax.inject.Inject

data class LibraryUiState(
    val platformFilter: GamePlatform? = null,
    val activeTasks: List<DownloadTaskState> = emptyList(),
    val matchedPacks: List<RichPack> = emptyList(),
    val delistedPacks: List<DelistedPackInfo> = emptyList(),
    val orphanedSwitched: List<ParsedLocalFile.SwitchedRoute> = emptyList(),
    val unmanagedFiles: List<ParsedLocalFile.UnmanagedExternal> = emptyList(),
    val totalUpdatable: Int = 0,
    val hasLegacyApp: Boolean = false,
    val effectivePlatform: GamePlatform? = null,
    val preferEnglish: Boolean = false,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    observeRichCatalog: ObserveRichCatalogUseCase,
    private val inventoryManager: HmmsimInventoryManager,
    private val downloadRepo: DownloadRepository,
    private val catalogRepo: CatalogRepository,
    private val telemetry: Telemetry,
    gameDetector: GameEnvironmentDetector,
    prefs: AppPreferencesDataSource,
    @HmmsimInstaller private val hmmsimInstaller: PlatformInstaller,
    @LegacyInstaller private val legacyInstaller: PlatformInstaller,
) : ViewModel() {

    private val platformFilter = MutableStateFlow<GamePlatform?>(null)
    private val searchQuery = MutableStateFlow("")
    private val hasLegacyApp = MutableStateFlow(false)

    fun setSearchQuery(query: String) { searchQuery.value = query }

    @Suppress("UNCHECKED_CAST")
    val state: StateFlow<LibraryUiState> = combine(
        observeRichCatalog(),
        inventoryManager.inventory,
        downloadRepo.observeAll(),
        gameDetector.effectivePlatform,
        prefs.preferEnglish,
        platformFilter,
        searchQuery,
        hasLegacyApp,
    ) { args ->
        val richPacks = args[0] as List<RichPack>
        val inventory = args[1] as me.zincbox.tscs.domain.model.LocalInventory
        val tasks = args[2] as List<me.zincbox.tscs.core.database.DownloadTaskEntity>
        val effective = args[3] as GamePlatform?
        val english = args[4] as Boolean
        val pf = args[5] as GamePlatform?
        val query = args[6] as String
        val legacyInstalled = args[7] as Boolean

        val taskStates = tasks.map { it.toDomainState() }
        val activeTasks = taskStates.filter {
            it.status in setOf(
                DownloadStatus.PENDING, DownloadStatus.QUEUED, DownloadStatus.RUNNING,
                DownloadStatus.PAUSED, DownloadStatus.VERIFYING, DownloadStatus.FAILED,
            )
        }

        val catalogIds = catalogRepo.state.value.packages.keys

        // Enrich richPacks for Library: attach local platforms whose platform
        // isn't in catalog latestFiles but whose parent IS in the catalog.
        val enrichedPacks = richPacks.map { rp ->
            val packId = rp.catalog.identifier
            val attachedPlatforms = rp.platformStates.keys
            val missingPlatforms = buildSet {
                inventory.bcsGrouped.keys
                    .filter { it.packId == packId && it.platform !in attachedPlatforms }
                    .forEach { add(it.platform) }
                inventory.switchedRoutes
                    .filter { it.parentPackId == packId && it.platform !in attachedPlatforms }
                    .forEach { add(it.platform) }
            }
            if (missingPlatforms.isEmpty()) rp
            else {
                val extraStates = missingPlatforms.associateWith { platform ->
                    val key = PackPlatformKey(packId, platform)
                    val files = inventory.bcsGrouped[key].orEmpty()
                    val routes = inventory.switchedRoutes.filter {
                        it.parentPackId == packId && it.platform == platform
                    }
                    PlatformLocalState(
                        installedVersion = inventory.activeVersions[key]?.version,
                        latestRemoteVersion = null,
                        remoteSize = null,
                        hasUpdate = false,
                        downloadTask = taskStates.firstOrNull {
                            it.packId == packId && it.platform == platform
                        },
                        localFiles = files,
                        switchedRoutes = routes,
                        isDelisted = files.isNotEmpty(),
                    )
                }
                rp.copy(platformStates = rp.platformStates + extraStates)
            }
        }

        val matched = enrichedPacks.filter { rp ->
            rp.platformStates.values.any { ps ->
                ps.localFiles.isNotEmpty() || ps.switchedRoutes.isNotEmpty()
            }
        }

        val allLocalBcsKeys = inventory.bcsGrouped.keys
        val delisted = allLocalBcsKeys
            .filter { key -> key.packId !in catalogIds }
            .flatMap { key ->
                inventory.bcsGrouped[key]?.map { bcs ->
                    DelistedPackInfo(
                        packId = bcs.packId, platform = bcs.platform,
                        version = bcs.version, sizeBytes = bcs.sizeBytes,
                        lastModifiedMillis = bcs.lastModifiedMillis, file = bcs.file,
                    )
                } ?: emptyList()
            }

        // Orphaned = switched routes not attached to any catalog pack
        val attachedSwitchedPaths = enrichedPacks.flatMapTo(mutableSetOf()) { rp ->
            rp.platformStates.values.flatMap { ps ->
                ps.switchedRoutes.map { it.file.absolutePath }
            }
        }
        val orphaned = inventory.switchedRoutes.filter { sr ->
            sr.file.absolutePath !in attachedSwitchedPaths
        }

        val unmanaged = inventory.unmanagedFiles

        val totalUpdatable = richPacks.sumOf { rp ->
            rp.platformStates.values.count { ps -> ps.hasUpdate }
        }

        // Apply platform filter
        val pfMatched = if (pf == null) matched else matched.filter { rp ->
            val ps = rp.platformStates[pf]
            ps != null && (ps.localFiles.isNotEmpty() || ps.switchedRoutes.isNotEmpty())
        }
        val pfDelisted = if (pf == null) delisted else delisted.filter { d -> d.platform == pf }
        val pfOrphaned = if (pf == null) orphaned else orphaned.filter { o -> o.platform == pf }
        val pfUnmanaged = if (pf == null) unmanaged else unmanaged.filter { u -> u.platform == pf }
        val pfTasks = if (pf == null) activeTasks else activeTasks.filter { t -> t.platform == pf }

        // Apply search filter
        val q = query.trim()
        val searchedMatched = pfMatched.filter { it.matchesSearchQuery(q) }
        val filteredMatched = searchedMatched.sortedWith(
            compareByDescending<RichPack> { it.hasAnyUpdate }
                .thenByDescending { it.catalog.timestamp }
        )
        val filteredDelisted = if (q.isBlank()) pfDelisted else pfDelisted.filter { d ->
            d.packId.contains(q, ignoreCase = true)
        }
        val filteredOrphaned = if (q.isBlank()) pfOrphaned else pfOrphaned.filter { sr ->
            sr.trainSummary.contains(q, ignoreCase = true) || sr.parentPackId.contains(q, ignoreCase = true)
        }
        val filteredUnmanaged = if (q.isBlank()) pfUnmanaged else pfUnmanaged.filter { uf ->
            uf.displayName.contains(q, ignoreCase = true)
        }
        val filteredTasks = if (q.isBlank()) pfTasks else pfTasks.filter { t ->
            t.titleLo.contains(q, ignoreCase = true) ||
                t.titleEn.contains(q, ignoreCase = true) ||
                t.packId.contains(q, ignoreCase = true)
        }

        LibraryUiState(
            platformFilter = pf,
            activeTasks = filteredTasks,
            matchedPacks = filteredMatched,
            delistedPacks = filteredDelisted,
            orphanedSwitched = filteredOrphaned,
            unmanagedFiles = filteredUnmanaged,
            totalUpdatable = totalUpdatable,
            hasLegacyApp = legacyInstalled,
            effectivePlatform = effective,
            preferEnglish = english,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState())

    fun setPlatformFilter(p: GamePlatform?) { platformFilter.value = p }

    /**
     * Re-checks the legacy package off the main thread. Called when Library becomes visible
     * or resumes (for example after returning from the system uninstall confirmation).
     */
    fun refreshLegacyAppPresence() {
        viewModelScope.launch {
            hasLegacyApp.value = withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    appContext.packageManager.getPackageInfo(LEGACY_PACKAGE_NAME, 0)
                    true
                } catch (_: PackageManager.NameNotFoundException) {
                    false
                } catch (_: Exception) {
                    false
                }
            }
        }
    }

    fun refreshInventory() {
        viewModelScope.launch {
            inventoryManager.refresh()
            downloadRepo.reconcileExternallyInstalled(inventoryManager.inventory.value)
        }
    }

    fun cancelTask(packId: String, platform: GamePlatform) {
        viewModelScope.launch { downloadRepo.cancelAndCleanup(packId, platform.apiName) }
    }

    fun pauseTask(packId: String, platform: GamePlatform) {
        viewModelScope.launch { downloadRepo.pauseTask(packId, platform.apiName) }
    }

    fun resumeTask(packId: String, platform: GamePlatform) {
        viewModelScope.launch { downloadRepo.resumeTask(packId, platform.apiName) }
    }

    fun retryTask(packId: String, platform: GamePlatform) {
        viewModelScope.launch { downloadRepo.resumeTask(packId, platform.apiName) }
    }

    fun uninstallPack(packId: String, platform: GamePlatform) {
        viewModelScope.launch(Dispatchers.IO) {
            val key = PackPlatformKey(packId, platform)
            val files = inventoryManager.inventory.value.bcsGrouped[key] ?: return@launch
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
            }
        }
    }

    private fun installerFor(platform: GamePlatform): PlatformInstaller = when (platform) {
        GamePlatform.HMMSIM -> hmmsimInstaller
        GamePlatform.HMMSIM_LEGACY -> legacyInstaller
    }

    fun deleteFile(file: File, platform: GamePlatform) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val parsed = FilenameCodec.parse(file, platform)
                val deleted = file.delete()
                if (deleted) {
                    telemetry.recordFilesRemoved(
                        listOf(parsed),
                        RemovalReason.forUserDeleted(parsed),
                    )
                }
                inventoryManager.refresh()
            }
        }
    }

    private companion object {
        const val LEGACY_PACKAGE_NAME = "tk.zbx1425.bvecontentservice"
    }
}
