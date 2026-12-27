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

    // ── Atomic move ────────────────────────────────────────────────────

    /**
     * Atomically moves [source] to [target].
     *
     * Prefers [File.renameTo] (metadata-level, zero-copy on the same mount).
     * Falls back to buffered copy + rename + delete when [File.renameTo] returns
     * false (e.g. cross-mount moves to an external SD card).
     */
    suspend fun moveAtomically(source: File, target: File) = withContext(Dispatchers.IO) {
        require(source.exists()) { "Source file does not exist: $source" }
        target.parentFile?.mkdirs()

        if (source.renameTo(target)) {
            if (!target.exists()) {
                log.error("ANOMALY: renameTo returned true but target does not exist: {}", target.absolutePath)
            }
            return@withContext
        }

        log.debug("renameTo failed, falling back to copy+rename: {}", target.absolutePath)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            copyFileAndSync(source, tmp)
            if (!tmp.renameTo(target)) {
                throw IOException("Failed to rename tmp to target: $target")
            }
            source.delete()
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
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
