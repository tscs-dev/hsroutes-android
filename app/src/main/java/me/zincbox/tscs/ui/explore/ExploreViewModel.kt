package me.zincbox.tscs.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.data.dto.UploaderDto
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.NonCriticalWarning
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.domain.usecase.ObserveRichCatalogUseCase
import javax.inject.Inject

enum class InstallFilter { ALL, UPDATABLE, NOT_INSTALLED, INSTALLED }

data class ExploreUiState(
    val searchQuery: String = "",
    val platformFilter: GamePlatform? = null,
    val sortByPop: Boolean = false,
    val installFilter: InstallFilter = InstallFilter.ALL,
    val uploaderFilter: String? = null,
    val filteredPacks: List<RichPack> = emptyList(),
    val allUploaders: List<UploaderDto> = emptyList(),
    val isOffline: Boolean = false,
    val devNotice: String? = null,
    val nonCriticalWarnings: List<NonCriticalWarning> = emptyList(),
    val effectivePlatform: GamePlatform? = null,
    val preferEnglish: Boolean = false,
    val isRefreshing: Boolean = false,
)

@HiltViewModel
class ExploreViewModel @Inject constructor(
    observeRichCatalog: ObserveRichCatalogUseCase,
    private val catalogRepo: CatalogRepository,
    private val prefs: AppPreferencesDataSource,
    gameDetector: GameEnvironmentDetector,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val platformFilter = MutableStateFlow<GamePlatform?>(null)
    private val installFilter = MutableStateFlow(InstallFilter.ALL)
    private val uploaderFilter = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)

    val state: StateFlow<ExploreUiState> = combine(
        observeRichCatalog(),
        catalogRepo.state,
        prefs.popSort,
        prefs.preferEnglish,
        gameDetector.effectivePlatform,
        searchQuery,
        platformFilter,
        installFilter,
        uploaderFilter,
        isRefreshing,
        catalogRepo.nonCriticalWarnings,
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val packs = args[0] as List<RichPack>
        val catalog = args[1] as me.zincbox.tscs.data.repository.CatalogState
        val sortByPop = args[2] as Boolean
        val english = args[3] as Boolean
        val effective = args[4] as GamePlatform?
        val query = args[5] as String
        val pf = args[6] as GamePlatform?
        val inf = args[7] as InstallFilter
        val uf = args[8] as String?
        val refreshing = args[9] as Boolean
        val warnings = args[10] as List<NonCriticalWarning>

        val filtered = packs
            .filter { matchesSearch(it, query, english, catalog.uploaders) }
            .filter { matchesPlatform(it, pf) }
            .filter { matchesInstall(it, inf) }
            .filter { uf == null || it.catalog.uploader == uf }
            .let { list ->
                if (sortByPop) {
                    list.sortedByDescending { p ->
                        (p.ugcPop?.view ?: 0) + (p.ugcPop?.download ?: 0)
                    }
                } else {
                    list.sortedByDescending { it.catalog.timestamp }
                }
            }

        ExploreUiState(
            searchQuery = query,
            platformFilter = pf,
            sortByPop = sortByPop,
            installFilter = inf,
            uploaderFilter = uf,
            filteredPacks = filtered,
            allUploaders = catalog.uploaders.values.toList(),
            isOffline = catalog.isOfflineSnapshot,
            devNotice = catalog.devSpec.noticeRaw,
            nonCriticalWarnings = warnings,
            effectivePlatform = effective,
            preferEnglish = english,
            isRefreshing = refreshing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExploreUiState())

    fun setSearchQuery(query: String) { searchQuery.value = query }
    fun setPlatformFilter(p: GamePlatform?) { platformFilter.value = p }
    fun setInstallFilter(f: InstallFilter) { installFilter.value = f }
    fun togglePopSort() { viewModelScope.launch { prefs.setPopSort(!state.value.sortByPop) } }

    fun refresh() {
        viewModelScope.launch {
            isRefreshing.value = true
            try { catalogRepo.syncCatalog() } finally { isRefreshing.value = false }
        }
    }

    private fun matchesSearch(
        pack: RichPack, query: String, english: Boolean,
        uploaders: Map<String, UploaderDto>,
    ): Boolean {
        if (query.isBlank()) return true
        val q = query.lowercase()
        val c = pack.catalog
        val u = uploaders[c.uploader]
        return c.nameLo.lowercase().contains(q) ||
            c.nameEn.lowercase().contains(q) ||
            c.nameSa.lowercase().contains(q) ||
            c.identifier.lowercase().contains(q) ||
            c.originLo.lowercase().contains(q) ||
            c.originEn.lowercase().contains(q) ||
            c.originSa.lowercase().contains(q) ||
            (u?.nameLo?.lowercase()?.contains(q) == true) ||
            (u?.nameEn?.lowercase()?.contains(q) == true) ||
            (u?.nameSa?.lowercase()?.contains(q) == true)
    }

    private fun matchesPlatform(pack: RichPack, filter: GamePlatform?): Boolean {
        return filter == null || pack.platformStates.containsKey(filter)
    }

    private fun matchesInstall(pack: RichPack, filter: InstallFilter): Boolean = when (filter) {
        InstallFilter.ALL -> true
        InstallFilter.UPDATABLE -> pack.hasAnyUpdate
        InstallFilter.NOT_INSTALLED -> !pack.hasAnyInstalled
        InstallFilter.INSTALLED -> pack.hasAnyInstalled
    }
}
