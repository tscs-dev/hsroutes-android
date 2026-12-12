package me.zincbox.tscs.ui.uploader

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
import me.zincbox.tscs.data.repository.ContentRepository
import me.zincbox.tscs.domain.model.RichPack
import me.zincbox.tscs.domain.usecase.ObserveRichCatalogUseCase
import javax.inject.Inject

data class UploaderProfileUiState(
    val email: String = "",
    val uploader: UploaderDto? = null,
    val works: List<RichPack> = emptyList(),
    val worksCount: Int = 0,
    val descriptionHtml: String? = null,
    val isLoading: Boolean = true,
    val effectivePlatform: GamePlatform? = null,
    val preferEnglish: Boolean = false,
)

@HiltViewModel
class UploaderProfileViewModel @Inject constructor(
    private val observeRichCatalog: ObserveRichCatalogUseCase,
    private val catalogRepo: CatalogRepository,
    private val contentRepo: ContentRepository,
    private val prefs: AppPreferencesDataSource,
    private val gameDetector: GameEnvironmentDetector,
) : ViewModel() {

    private val _email = MutableStateFlow("")
    private val _descriptionHtml = MutableStateFlow<String?>(null)
    private val _isLoading = MutableStateFlow(true)

    val state: StateFlow<UploaderProfileUiState> = combine(
        _email,
        observeRichCatalog(),
        catalogRepo.state,
        prefs.preferEnglish,
        gameDetector.effectivePlatform,
        _descriptionHtml,
        _isLoading,
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val email = args[0] as String
        val allPacks = args[1] as List<RichPack>
        val catalog = args[2] as me.zincbox.tscs.data.repository.CatalogState
        val english = args[3] as Boolean
        val effective = args[4] as GamePlatform?
        val html = args[5] as String?
        val loading = args[6] as Boolean

        val uploader = catalog.uploaders[email]
        val works = allPacks
            .filter { it.catalog.uploader == email }
            .sortedByDescending { it.catalog.timestamp }

        UploaderProfileUiState(
            email = email,
            uploader = uploader,
            works = works,
            worksCount = works.size,
            descriptionHtml = html,
            isLoading = loading,
            effectivePlatform = effective,
            preferEnglish = english,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UploaderProfileUiState())

    fun loadUploader(email: String) {
        if (_email.value == email && _descriptionHtml.value != null) return
        _email.value = email
        _isLoading.value = true

        viewModelScope.launch {
            contentRepo.fetchUploaderDescription(email)
                .onSuccess { _descriptionHtml.value = it }
            _isLoading.value = false
        }
    }
}
