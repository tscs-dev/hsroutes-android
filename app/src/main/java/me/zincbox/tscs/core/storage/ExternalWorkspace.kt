package me.zincbox.tscs.core.storage

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.log.AppLog
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the three external-storage directories used by the application:
 * - Hmmsim 2 target (`/Hmmsim`, customisable)
 * - Hmmsim Legacy download target (`/HSRoutesDownload`, fixed)
 * - Application workspace (`/bveContentService`, fixed)
 */
@Singleton
class ExternalWorkspace @Inject constructor(
    private val prefs: AppPreferencesDataSource,
) {
    private val log = AppLog.logger<ExternalWorkspace>()

    private val extRoot: File get() = Environment.getExternalStorageDirectory()

    // ── Directory accessors ────────────────────────────────────────────

    /**
     * Returns the Hmmsim 2 target directory. The user-configured custom path
     * is read from DataStore **once** (lazily, via [runBlocking] on [Dispatchers.IO])
     * and cached for the lifetime of the process.
     *
     * All callers of this method run on [Dispatchers.IO] (Splash checklist,
     * inventory scan, identity reconciliation), so the single blocking read
     * does not impact the main thread.
     *
     * To change the custom path at runtime (Settings page), call [updateHmmsimDir].
     */
    private val hmmsimDirLazy: File by lazy {
        val custom = runBlocking(Dispatchers.IO) { prefs.customHmmDir.first() }
        if (!custom.isNullOrBlank()) File(custom) else File(extRoot, "Hmmsim")
    }

    fun getHmmsimDir(): File = hmmsimDirLazy

    /**
     * Updates the custom Hmmsim directory at runtime.
     * The new value takes effect only after a process restart
     * because [hmmsimDirLazy] is a `by lazy` singleton.
     * The Settings UI should inform the user that an app restart is required.
     */
    suspend fun updateHmmsimDir(path: String?) {
        prefs.setCustomHmmDir(path)
    }

    fun getLegacyDownloadDir(): File = File(extRoot, "HSRoutesDownload")

    fun getWorkspaceDir(): File = File(extRoot, "bveContentService")

    fun getDownloadsDir(): File = File(getWorkspaceDir(), "downloads")

    fun getTempDir(): File = File(getWorkspaceDir(), "temp")

    // ── Initialisation ─────────────────────────────────────────────────

    /**
     * Creates all required directories and the `.nomedia` sentinel in the
     * workspace root. Safe to call multiple times.
     */
    suspend fun ensureDirectories() = withContext(Dispatchers.IO) {
        val hmmsim = getHmmsimDir()
        val legacy = getLegacyDownloadDir()
        val ws = getWorkspaceDir()

        hmmsim.mkdirs()
        legacy.mkdirs()
        ws.mkdirs()
        getDownloadsDir().mkdirs()
        getTempDir().mkdirs()

        for (dir in listOf(ws, hmmsim, legacy)) {
            val noMedia = File(dir, ".nomedia")
            if (!noMedia.exists()) noMedia.createNewFile()
        }
    }

    // ── Replacement move ───────────────────────────────────────────────

    /**
     * Replaces [target] with [source] through a break-before-make move.
     *
     * The historical name is kept for callers, but this deliberately does not rely on
     * rename-over-existing. See [moveFileReplacingTarget] for the FUSE normalization reason.
     * The previous target is gone during the short interval before the new file is published;
     * callers must report failures rather than pretending an old file is still installed.
     */
    suspend fun moveAtomically(source: File, target: File) = withContext(Dispatchers.IO) {
        val usedCopyFallback = moveFileReplacingTarget(source, target)
        if (usedCopyFallback) {
            log.debug("renameTo failed, replaced via copy fallback: {}", target.absolutePath)
        }
    }
}

/**
 * Replaces [target] with [source] by clearing the target entry before publishing the new one.
 *
 * BCS filenames encode the version with zero-width Unicode characters. On some Android
 * external-storage FUSE configurations two such names resolve to the same directory entry.
 * Installing the new name and then deleting "old" versions could therefore delete the file
 * that had just been installed. On those devices the previous "atomic" implementation
 * achieved a deterministic 100% loss of both versions -- very atomic, but not useful.
 *
 * We accept a short window where neither version exists: replacing a name that normalizes
 * onto another is inherently not atomic from userspace here, whereas make-before-break loses
 * files deterministically on affected filesystems. Do not reintroduce rename-over-existing.
 *
 * @return true when the cross-mount copy fallback was used, false for a direct rename.
 */
internal fun moveFileReplacingTarget(source: File, target: File): Boolean {
    require(source.exists()) { "Source file does not exist: $source" }
    require(source.absolutePath != target.absolutePath) { "Source and target must differ" }
    val expectedLength = source.length()
    target.parentFile?.mkdirs()

    // Remove the destination entry first and verify that it is really gone. On affected
    // storage a lookup through the new spelling can already resolve to an old version;
    // deleting it now is deliberate and must not be replaced with rename-over-existing.
    if (target.exists()) {
        if (!target.delete()) throw IOException("Failed to clear existing target: $target")
        if (target.exists()) throw IOException("Existing target still present after delete: $target")
    }

    if (source.renameTo(target)) {
        verifyReplacementTarget(target, expectedLength)
        return false
    }

    val tmp = File(target.parentFile, "${target.name}.tmp")
    try {
        copyFileAndSync(source, tmp)
        if (!tmp.renameTo(target)) {
            throw IOException("Failed to rename tmp to target: $target")
        }
        verifyReplacementTarget(target, expectedLength)
        source.delete()
        return true
    } catch (e: Exception) {
        tmp.delete()
        throw e
    }
}

private fun verifyReplacementTarget(target: File, expectedLength: Long) {
    if (!target.exists() || !target.isFile || target.length() != expectedLength) {
        // A rename can report success while the old directory entry is still what lookup
        // sees. Do not leave such a file where the caller will treat it as the new version.
        target.delete()
        val cleanup = if (target.exists()) "invalid target REMAINS" else "invalid target removed"
        throw IOException(
            "Target verification failed after move: $target " +
                "(expected $expectedLength bytes, $cleanup)"
        )
    }
}

/**
 * Copy [source] into [target] and fsync it while both streams are still open.
 * Kept top-level so the production fallback path can be tested directly without Android APIs.
 */
internal fun copyFileAndSync(source: File, target: File) {
    BufferedInputStream(FileInputStream(source)).use { input ->
        FileOutputStream(target).use { fos ->
            BufferedOutputStream(fos).use { output ->
                input.copyTo(output, bufferSize = 65536)
                output.flush()
                // BufferedOutputStream must flush first, but the FileDescriptor has to remain
                // open here: fsync on an already-closed fd fails on Android.
                fos.fd.sync()
            }
        }
    }
}
