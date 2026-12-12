package me.zincbox.tscs.ui.importzip

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.zincbox.tscs.domain.usecase.ImportExternalZipUseCase
import javax.inject.Inject

enum class ImportDialogPhase {
    READY,
    COPYING,
    VALIDATING,
    OVERWRITE_CONFIRM,
    SUCCESS,
    ERROR,
}

data class ImportZipUiState(
    val phase: ImportDialogPhase = ImportDialogPhase.READY,
    val fileName: String = "",
    val fileSize: Long = -1,
    val copiedBytes: Long = 0,
    /** Error reason key: "not_zip", "not_hmmsim_pack", "non_utf8", or free-form message. */
    val errorMessage: String? = null,
    val existingFileName: String? = null,
)

@HiltViewModel
class ImportZipViewModel @Inject constructor(
    private val importUseCase: ImportExternalZipUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(ImportZipUiState())
    val state: StateFlow<ImportZipUiState> = _state.asStateFlow()

    private var importJob: Job? = null

    fun initialize(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            val info = importUseCase.resolveFileInfo(uri, contentResolver)
            if (info != null) {
                _state.value = ImportZipUiState(
                    phase = ImportDialogPhase.READY,
                    fileName = info.displayName,
                    fileSize = info.sizeBytes,
                )
            } else {
                _state.value = ImportZipUiState(
                    phase = ImportDialogPhase.ERROR,
                    errorMessage = "Cannot read file",
                )
            }
        }
    }

    fun startImport(uri: Uri, contentResolver: ContentResolver) {
        importJob = viewModelScope.launch {
            _state.update { it.copy(phase = ImportDialogPhase.COPYING, copiedBytes = 0) }

            val result = importUseCase.copyAndValidate(uri, contentResolver) { copied, total ->
                _state.update { it.copy(copiedBytes = copied, fileSize = if (total > 0) total else it.fileSize) }
            }

            handleResult(result)
        }
    }

    fun confirmOverwrite() {
        importJob = viewModelScope.launch {
            _state.update { it.copy(phase = ImportDialogPhase.VALIDATING) }
            val result = importUseCase.commitImport(overwrite = true)
            handleResult(result)
        }
    }

    private fun handleResult(result: ImportExternalZipUseCase.ImportResult) {
        when (result) {
            is ImportExternalZipUseCase.ImportResult.Success -> {
                _state.update { it.copy(phase = ImportDialogPhase.SUCCESS) }
            }
            is ImportExternalZipUseCase.ImportResult.NeedOverwriteConfirm -> {
                _state.update {
                    it.copy(
                        phase = ImportDialogPhase.OVERWRITE_CONFIRM,
                        existingFileName = result.existingFileName,
                    )
                }
            }
            is ImportExternalZipUseCase.ImportResult.InvalidZip -> {
                _state.update { it.copy(phase = ImportDialogPhase.ERROR, errorMessage = result.reason) }
            }
            is ImportExternalZipUseCase.ImportResult.Error -> {
                _state.update { it.copy(phase = ImportDialogPhase.ERROR, errorMessage = result.message) }
            }
        }
    }

    fun cancel() {
        importJob?.cancel()
        importUseCase.cleanup()
    }

    override fun onCleared() {
        super.onCleared()
        importJob?.cancel()
        importUseCase.cleanup()
    }
}
