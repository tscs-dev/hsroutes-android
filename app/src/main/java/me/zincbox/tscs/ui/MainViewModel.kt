package me.zincbox.tscs.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.AppSessionState
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.di.LqImageLoaderQualifier
import me.zincbox.tscs.domain.usecase.LaunchGameUseCase
import me.zincbox.tscs.domain.usecase.ObserveRichCatalogUseCase
import me.zincbox.tscs.ui.bulletin.BulletinWebViewHolder
import javax.inject.Inject

/**
 * Action resolved from an incoming Intent (Deep Link or external ZIP).
 */
sealed class PendingAction {
    data class OpenPack(val packId: String) : PendingAction()
    data class ImportZip(val uri: Uri) : PendingAction()
}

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
    val bulletinHolder: BulletinWebViewHolder,
    val logger: AppLogger,
    val prefs: AppPreferencesDataSource,
    @LqImageLoaderQualifier val lqImageLoader: ImageLoader,
    observeRichCatalog: ObserveRichCatalogUseCase,
    private val appSessionState: AppSessionState,
) : ViewModel() {

    val totalUpdatable: StateFlow<Int> = observeRichCatalog()
        .map { richPacks ->
            richPacks.sumOf { rp -> rp.platformStates.values.count { ps -> ps.hasUpdate } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    // ── App Session State ─────────────────────────────────────────

    val isInitialized: StateFlow<Boolean> = appSessionState.isInitialized
    val reloadCount: StateFlow<Int> = appSessionState.reloadCount

    fun markInitialized() = appSessionState.markInitialized()
    fun requestReload() {
        bulletinHolder.reset()
        appSessionState.requestReload()
    }

    // ── Pending Action from Intent ────────────────────────────────

    private val _pendingAction = MutableStateFlow<PendingAction?>(null)
    val pendingAction: StateFlow<PendingAction?> = _pendingAction.asStateFlow()

    fun setPendingAction(action: PendingAction?) { _pendingAction.value = action }
    fun consumeAction() { _pendingAction.value = null }

    override fun onCleared() {
        bulletinHolder.destroy()
    }
}
