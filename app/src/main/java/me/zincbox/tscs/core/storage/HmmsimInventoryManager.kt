package me.zincbox.tscs.core.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.domain.model.LocalInventory
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scans both the Hmmsim (H2) and Hmmsim Legacy (HL) directories for
 * `.zip` files and maintains an in-memory [LocalInventory] snapshot.
 *
 * **No `FileObserver`**: refresh is triggered only at deterministic
 * points (Splash, ON_RESUME, after file writes, manual pull-to-refresh).
 */
@Singleton
class HmmsimInventoryManager @Inject constructor(
    private val workspace: ExternalWorkspace,
    private val logger: me.zincbox.tscs.core.common.AppLogger,
) {
    private val _inventory = MutableStateFlow(LocalInventory.EMPTY)
    val inventory: StateFlow<LocalInventory> = _inventory.asStateFlow()

    /**
     * Re-scans both directories on [Dispatchers.IO] and publishes
     * a new [LocalInventory] snapshot.
     */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val h2Dir = workspace.getHmmsimDir()
        val hlDir = workspace.getLegacyDownloadDir()
        val h2Files = scanDirectory(h2Dir, GamePlatform.HMMSIM)
        val hlFiles = scanDirectory(hlDir, GamePlatform.HMMSIM_LEGACY)
        val inventory = LocalInventory.from(h2Files + hlFiles)
        _inventory.value = inventory

        val h2Bcs = h2Files.count { it is ParsedLocalFile.ManagedBcs }
        val hlBcs = hlFiles.count { it is ParsedLocalFile.ManagedBcs }
        val h2Ext = h2Files.count { it is ParsedLocalFile.UnmanagedExternal }
        val hlExt = hlFiles.count { it is ParsedLocalFile.UnmanagedExternal }
        val switched = h2Files.count { it is ParsedLocalFile.SwitchedRoute }
        logger.info(TAG, "Result: H2=${h2Files.size} (${h2Bcs}bcs/${switched}sw/${h2Ext}ext), HL=${hlFiles.size} (${hlBcs}bcs/${hlExt}ext)")
    }

    companion object {
        private const val TAG = "LocalPack"
        private val log = AppLog.logger<HmmsimInventoryManager>()

        private val NON_ZIP_HIDDEN = setOf(
            ".nomedia", ".bcs_identity", ".bcs_id_v2",
        )

        internal fun scanDirectory(dir: File, platform: GamePlatform): List<ParsedLocalFile> {
            if (!dir.isDirectory) {
                log.debug("Scan skipped (not a directory): {} ({})", platform.apiName, dir.absolutePath)
                return emptyList()
            }
            val files = dir.listFiles()
            if (files == null) {
                log.warn("Cannot list directory: {} ({})", platform.apiName, dir.absolutePath)
                return emptyList()
            }
            return files.mapNotNull { file ->
                if (!file.isFile) return@mapNotNull null
                val name = file.name
                if (!name.endsWith(".zip", ignoreCase = true)) return@mapNotNull null
                if (name.endsWith(".part", ignoreCase = true)) return@mapNotNull null
                if (name.endsWith(".tmp", ignoreCase = true)) return@mapNotNull null
                if (name.lowercase() in NON_ZIP_HIDDEN) return@mapNotNull null
                FilenameCodec.parse(file, platform)
            }
        }
    }
}
