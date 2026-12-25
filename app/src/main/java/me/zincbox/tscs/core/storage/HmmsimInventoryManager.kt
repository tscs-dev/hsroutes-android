package me.zincbox.tscs.core.storage

import kotlinx.coroutines.CancellationException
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
) {
    private val _inventory = MutableStateFlow(LocalInventory.EMPTY)
    val inventory: StateFlow<LocalInventory> = _inventory.asStateFlow()

    @Volatile
    var lastScanSucceeded: Boolean = false
        private set

    /**
     * Re-scans both directories on [Dispatchers.IO] and publishes
     * a new [LocalInventory] snapshot.
     */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        try {
            workspace.ensureDirectories()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastScanSucceeded = false
            log.warn("Inventory scan failed: ensureDirectories threw", e)
            return@withContext
        }
        val h2Dir = workspace.getHmmsimDir()
        val hlDir = workspace.getLegacyDownloadDir()
        val h2Files = scanDirectory(h2Dir, GamePlatform.HMMSIM)
        val hlFiles = scanDirectory(hlDir, GamePlatform.HMMSIM_LEGACY)
        if (h2Files == null || hlFiles == null) {
            lastScanSucceeded = false
            log.warn("Inventory scan failed: H2={}, HL={}", h2Files != null, hlFiles != null)
            return@withContext
        }
        val inventory = LocalInventory.from(h2Files + hlFiles)
        _inventory.value = inventory
        lastScanSucceeded = true

        val h2Bcs = h2Files.count { it is ParsedLocalFile.ManagedBcs }
        val hlBcs = hlFiles.count { it is ParsedLocalFile.ManagedBcs }
        val h2Ext = h2Files.count { it is ParsedLocalFile.UnmanagedExternal }
        val hlExt = hlFiles.count { it is ParsedLocalFile.UnmanagedExternal }
        val switched = h2Files.count { it is ParsedLocalFile.SwitchedRoute }
        log.debug(
            "Result: H2={} ({}bcs/{}sw/{}ext), HL={} ({}bcs/{}ext)",
            h2Files.size, h2Bcs, switched, h2Ext, hlFiles.size, hlBcs, hlExt,
        )
    }

    companion object {
        private val log = AppLog.logger<HmmsimInventoryManager>()

        private val NON_ZIP_HIDDEN = setOf(
            ".nomedia", ".bcs_identity", ".bcs_id_v2",
        )

        internal fun scanDirectory(dir: File, platform: GamePlatform): List<ParsedLocalFile>? {
            if (!dir.isDirectory) {
                log.debug("Scan skipped (not a directory): {} ({})", platform.apiName, dir.absolutePath)
                return null
            }
            val files = try {
                dir.listFiles()
            } catch (e: Exception) {
                log.warn("Cannot list directory: {} ({})", platform.apiName, dir.absolutePath, e)
                return null
            }
            if (files == null) {
                log.warn("Cannot list directory: {} ({})", platform.apiName, dir.absolutePath)
                return null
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
