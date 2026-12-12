package me.zincbox.tscs.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.di.HqImageLoaderQualifier
import me.zincbox.tscs.domain.usecase.LaunchGameUseCase
import me.zincbox.tscs.domain.usecase.ObserveRichCatalogUseCase
import javax.inject.Inject

/**
 * Root-level ViewModel that provides Hilt-injected dependencies
 * to the [me.zincbox.tscs.ui.navigation.TscsAppShell] Composable.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    val gameDetector: GameEnvironmentDetector,
    val launchGameUseCase: LaunchGameUseCase,
    val catalogRepository: CatalogRepository,
    val configurator: WebViewConfigurator,
    val logger: AppLogger,
    val prefs: AppPreferencesDataSource,
    @HqImageLoaderQualifier val hqImageLoader: ImageLoader,
    observeRichCatalog: ObserveRichCatalogUseCase,
) : ViewModel() {

    val totalUpdatable: StateFlow<Int> = observeRichCatalog()
        .map { richPacks ->
            richPacks.sumOf { rp -> rp.platformStates.values.count { ps -> ps.hasUpdate } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
}
