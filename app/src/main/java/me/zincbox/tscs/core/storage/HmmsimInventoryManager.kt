package me.zincbox.tscs.core.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.common.GamePlatform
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

    /**
     * Re-scans both directories on [Dispatchers.IO] and publishes
     * a new [LocalInventory] snapshot.
     */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val h2Files = scanDirectory(workspace.getHmmsimDir(), GamePlatform.HMMSIM)
        val hlFiles = scanDirectory(workspace.getLegacyDownloadDir(), GamePlatform.HMMSIM_LEGACY)
        _inventory.value = LocalInventory.from(h2Files + hlFiles)
    }

    companion object {
        private val NON_ZIP_HIDDEN = setOf(
            ".nomedia", ".bcs_identity", ".bcs_id_v2",
        )

        internal fun scanDirectory(dir: File, platform: GamePlatform): List<ParsedLocalFile> {
            if (!dir.isDirectory) return emptyList()
            val files = dir.listFiles() ?: return emptyList()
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
