package me.zincbox.tscs.ui.importzip

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
    val uri: Uri? = null, // null 表示无活动会话，对话框不显示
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
    @ApplicationContext private val appContext: Context,
    private val importUseCase: ImportExternalZipUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(ImportZipUiState())
    val state: StateFlow<ImportZipUiState> = _state.asStateFlow()

    @Volatile
    private var sessionSeq = 0L
    private var prepareJob: Job? = null
    private var importJob: Job? = null
    private var pendingImport: ImportExternalZipUseCase.PendingImport? = null

    private fun discardPending() {
        importUseCase.cleanup(pendingImport)
        pendingImport = null
    }

    fun submit(uri: Uri) {
        if (_state.value.uri == uri) return
        sessionSeq++
        val seq = sessionSeq
        prepareJob?.cancel()
        prepareJob = null
        importJob?.cancel()
        importJob = null
        discardPending()
        _state.value = ImportZipUiState(uri = uri)
        prepareJob = viewModelScope.launch {
            val info = importUseCase.resolveFileInfo(uri, appContext.contentResolver)
            if (seq != sessionSeq || _state.value.phase != ImportDialogPhase.READY) return@launch
            _state.value = if (info != null) {
                ImportZipUiState(
                    uri = uri,
                    phase = ImportDialogPhase.READY,
                    fileName = info.displayName,
                    fileSize = info.sizeBytes,
                )
            } else {
                ImportZipUiState(
                    uri = uri,
                    phase = ImportDialogPhase.ERROR,
                    errorMessage = "Cannot read file",
                )
            }
        }
    }

    fun startImport() {
        val uri = _state.value.uri ?: return
        if (_state.value.phase != ImportDialogPhase.READY) return
        prepareJob?.cancel()
        prepareJob = null
        val seq = sessionSeq
        _state.update { it.copy(phase = ImportDialogPhase.COPYING, copiedBytes = 0) }
        importJob = viewModelScope.launch {
            val result = importUseCase.copyAndValidate(uri, appContext.contentResolver) { copied, total ->
                if (seq == sessionSeq) {
                    _state.update {
                        it.copy(
                            copiedBytes = copied,
                            fileSize = if (total > 0) total else it.fileSize,
                        )
                    }
                }
            }
            if (seq != sessionSeq) {
                if (result is ImportExternalZipUseCase.ImportResult.NeedOverwriteConfirm) {
                    importUseCase.cleanup(result.pending)
                }
                return@launch
            }
            if (result is ImportExternalZipUseCase.ImportResult.NeedOverwriteConfirm) {
                pendingImport = result.pending
            }
            handleResult(result)
        }
    }

    fun confirmOverwrite() {
        val pending = pendingImport ?: return
        if (_state.value.phase != ImportDialogPhase.OVERWRITE_CONFIRM) return
        val seq = sessionSeq
        _state.update { it.copy(phase = ImportDialogPhase.VALIDATING) }
        importJob = viewModelScope.launch {
            val result = importUseCase.commitImport(pending, overwrite = true)
            if (seq != sessionSeq) {
                importUseCase.cleanup(pending)
                return@launch
            }
            if (result is ImportExternalZipUseCase.ImportResult.NeedOverwriteConfirm) {
                pendingImport = result.pending
                handleResult(result)
                return@launch
            }
            pendingImport = null
            importUseCase.cleanup(pending)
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

    fun dismiss() {
        sessionSeq++
        prepareJob?.cancel()
        prepareJob = null
        importJob?.cancel()
        importJob = null
        discardPending()
        _state.value = ImportZipUiState()
    }

    override fun onCleared() {
        prepareJob?.cancel()
        importJob?.cancel()
        discardPending()
    }
}
