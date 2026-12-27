package me.zincbox.tscs.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.ZipInspectionCache
import me.zincbox.tscs.data.cache.CatalogSnapshotCache
import me.zincbox.tscs.data.diagnostics.DiagnosticLogUploader
import me.zincbox.tscs.data.diagnostics.LogUploadOutcome
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.di.HqDiskCache
import me.zincbox.tscs.di.LqDiskCache
import java.io.File
import javax.inject.Inject

data class LogUploadUiState(
    val isUploading: Boolean = false,
    val outcome: LogUploadOutcome? = null,
)

data class CacheUiState(
    val lqImageCacheBytes: Long = 0L,
    val hqImageCacheBytes: Long = 0L,
    val catalogSnapshotBytes: Long = 0L,
    val zipInspectionBytes: Long = 0L,
    val descriptionCacheEntries: Int = 0,
    val downloadTempBytes: Long = 0L,
    val switchTempBytes: Long = 0L,
    val logBytes: Long = 0L,
    val isLoading: Boolean = true,
    val isClearing: Boolean = false,
) {
    val totalBytes: Long
        get() = lqImageCacheBytes + hqImageCacheBytes + catalogSnapshotBytes +
                zipInspectionBytes + downloadTempBytes + switchTempBytes
}

@HiltViewModel
class CacheManagementViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @LqDiskCache private val lqDiskCache: DiskCache,
    @HqDiskCache private val hqDiskCache: DiskCache,
    private val sharedMemoryCache: MemoryCache,
    private val catalogSnapshotCache: CatalogSnapshotCache,
    private val zipInspectionCache: ZipInspectionCache,
    private val downloadRepository: DownloadRepository,
    private val workspace: ExternalWorkspace,
    private val logUploader: DiagnosticLogUploader,
    private val catalogRepository: CatalogRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(CacheUiState())
    val state: StateFlow<CacheUiState> = _state.asStateFlow()

    private val _logUploadState = MutableStateFlow(LogUploadUiState())
    val logUploadState: StateFlow<LogUploadUiState> = _logUploadState.asStateFlow()

    val canSendLogs: StateFlow<Boolean> = catalogRepository.state
        .map { !it.endpoints.telemetryServer.isNullOrBlank() }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            !catalogRepository.state.value.endpoints.telemetryServer.isNullOrBlank(),
        )

    init {
        refreshSizes()
    }

    fun refreshSizes() {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true)
            val sizes = withContext(Dispatchers.IO) { measureAllCaches() }
            _state.value = sizes.copy(isLoading = false)
        }
    }

    private fun refreshSizesSilent() {
        viewModelScope.launch {
            val sizes = withContext(Dispatchers.IO) { measureAllCaches() }
            _state.value = sizes.copy(isLoading = false, isClearing = false)
        }
    }

    fun clearLqImageCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { lqDiskCache.clear() }
            sharedMemoryCache.clear()
            refreshSizesSilent()
        }
    }

    fun clearHqImageCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { hqDiskCache.clear() }
            sharedMemoryCache.clear()
            refreshSizesSilent()
        }
    }

    fun clearCatalogSnapshot() {
        viewModelScope.launch {
            catalogRepository.clearSnapshotCache()
            refreshSizesSilent()
        }
    }

    fun clearZipInspection() {
        viewModelScope.launch {
            zipInspectionCache.clearCache()
            refreshSizesSilent()
        }
    }

    fun clearDownloadTemp() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { clearOrphanPartFiles() }
            refreshSizesSilent()
        }
    }

    fun clearSwitchTemp() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val tempDir = workspace.getTempDir()
                if (tempDir.exists()) {
                    tempDir.listFiles()?.forEach { it.delete() }
                }
            }
            refreshSizesSilent()
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { AppLog.clearStoredLogs() }
            refreshSizesSilent()
        }
    }

    fun sendDiagnosticLogs(token: String) {
        if (_logUploadState.value.isUploading) return
        viewModelScope.launch {
            _logUploadState.value = LogUploadUiState(isUploading = true)
            val outcome = logUploader.upload(token)
            _logUploadState.value = LogUploadUiState(isUploading = false, outcome = outcome)
        }
    }

    fun consumeLogUploadOutcome() {
        _logUploadState.value = _logUploadState.value.copy(outcome = null)
    }

    private fun measureAllCaches(): CacheUiState {
        val cacheDir = File(context.filesDir, "cache")
        val snapshotFile = File(cacheDir, "catalog_snapshot.json")
        val etagFile = File(cacheDir, "catalog_etag.txt")
        val zipCacheFile = File(cacheDir, "zip_inspection_cache.json")

        val catalogBytes = safeFileSize(snapshotFile) + safeFileSize(etagFile)
        val zipBytes = safeFileSize(zipCacheFile)
        val dlTempBytes = measureDownloadTempFiles()
        val switchTempBytes = measureSwitchTempFiles()
        val logStats = AppLog.storageStats()

        return CacheUiState(
            lqImageCacheBytes = lqDiskCache.size,
            hqImageCacheBytes = hqDiskCache.size,
            catalogSnapshotBytes = catalogBytes,
            zipInspectionBytes = zipBytes,
            descriptionCacheEntries = 0, // LRU cache doesn't expose size; show count hint
            downloadTempBytes = dlTempBytes,
            switchTempBytes = switchTempBytes,
            logBytes = logStats.totalBytes,
        )
    }

    private fun measureSwitchTempFiles(): Long {
        val tempDir = workspace.getTempDir()
        if (!tempDir.exists()) return 0L
        return tempDir.listFiles()
            ?.filter { it.isFile }
            ?.sumOf { it.length() }
            ?: 0L
    }

    private fun measureDownloadTempFiles(): Long {
        val dlDir = workspace.getDownloadsDir()
        if (!dlDir.exists()) return 0L
        return dlDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".part") }
            ?.sumOf { it.length() }
            ?: 0L
    }

    /**
     * Deletes `.part` files in the downloads directory that do NOT
     * correspond to a Room task in an active/pending/retained status
     * (including VERIFYING tasks still completing deployment).
     */
    private suspend fun clearOrphanPartFiles() {
        val dlDir = workspace.getDownloadsDir()
        if (!dlDir.exists()) return

        val activeTasks = downloadRepository.getAll()
            .filter {
                it.status in setOf(
                    DownloadStatus.RUNNING,
                    DownloadStatus.QUEUED,
                    DownloadStatus.PENDING,
                    DownloadStatus.PAUSED,
                    DownloadStatus.FAILED,
                    DownloadStatus.VERIFYING,
                )
            }
            .map { it.tempFilePath }
            .toSet()

        dlDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".part") }
            ?.filter { it.absolutePath !in activeTasks }
            ?.forEach { it.delete() }
    }

    private fun safeFileSize(file: File): Long =
        try { if (file.exists()) file.length() else 0L } catch (_: Exception) { 0L }
}
