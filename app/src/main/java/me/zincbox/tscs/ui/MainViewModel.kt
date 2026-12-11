package me.zincbox.tscs.ui

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.domain.usecase.LaunchGameUseCase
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
) : ViewModel()
