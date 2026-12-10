package me.zincbox.tscs.core.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result of inspecting a ZIP file for Hmmsim pack validity and
 * train-switch eligibility.
 */
sealed class ZipInspectResult {
    data class Inspected(
        /** True when conditions 1-4 from AUD-05 are all satisfied. */
        val isValidHmmsimPack: Boolean,
        /**
         * True when the pack is a valid Hmmsim pack and train-switching
         * has not been restricted by the author.
         */
        val canSwitchTrain: Boolean,
        /** Sorted, deduplicated one-level sub-directory names under `train/`. */
        val trainFolders: List<String>,
    ) : ZipInspectResult()

    /** The ZIP contains entry names that are not valid UTF-8. */
    data object NonUtf8EntryNames : ZipInspectResult()
}

/**
 * Inspects `.zip` files for Hmmsim pack structure (AUD-05 five-condition
 * check) and caches results keyed by `(path, size, lastModified)`.
 *
 * Uses `java.util.zip.ZipFile` with `StandardCharsets.UTF_8` exclusively;
 * [IllegalArgumentException] from malformed UTF-8 entry names is caught
 * and mapped to [ZipInspectResult.NonUtf8EntryNames].
 */
@Singleton
class ZipInspectionCache @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private val cacheFile: File
        get() = File(File(context.filesDir, "cache").also { it.mkdirs() }, "zip_inspection_cache.json")

    private var memoryCache: MutableMap<String, CachedEntry> = mutableMapOf()
    private var loaded = false

    // ── Public API ─────────────────────────────────────────────────────

    /**
     * Returns the cached result for [file] if available and still valid,
     * or performs a fresh inspection and caches the result.
     */
    suspend fun getOrInspect(file: File): ZipInspectResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoaded()
            val key = cacheKey(file)
            val cached = memoryCache[key]
            if (cached != null) return@withContext cached.toResult()

            val result = inspectZip(file)
            val entry = CachedEntry.from(result)
            if (entry != null) {
                memoryCache[key] = entry
                persistCache()
            }
            result
        }
    }

    /** Evicts all cached entries. */
    suspend fun clearCache() = mutex.withLock {
        memoryCache.clear()
        loaded = true
        persistCache()
    }

    // ── Inspection logic (AUD-05) ──────────────────────────────────────

    companion object {
        internal fun inspectZip(file: File): ZipInspectResult {
            try {
                ZipFile(file, StandardCharsets.UTF_8).use { zip ->
                    var hasObject = false
                    var hasTrain = false
                    var hasRoute = false
                    var hasRouteIndex = false
                    var authorRestrictedSwitch = false
                    val trainFolders = mutableSetOf<String>()

                    val entries = try {
                        zip.entries().toList()
                    } catch (e: IllegalArgumentException) {
                        return ZipInspectResult.NonUtf8EntryNames
                    }

                    for (entry in entries) {
                        if (entry.isDirectory) continue
                        val fileName = entry.name
                            .trim(' ', '/', '\\')
                            .replace('\\', '/')
                        val dirName = if ('/' in fileName) {
                            fileName.substringBeforeLast('/').trim(' ', '/')
                        } else {
                            ""
                        }

                        if (dirName.startsWith("railway/object", ignoreCase = true)) {
                            hasObject = true
                        }
                        if (dirName.startsWith("train/", ignoreCase = true)) {
                            hasTrain = true
                            if (dirName.count { it == '/' } == 1) {
                                trainFolders.add(dirName.substring(6))
                            }
                        }
                        if (dirName.lowercase() == "railway/route") {
                            hasRoute = true
                        }
                        if (fileName.lowercase() == "routes.txt") {
                            hasRouteIndex = true
                        }
                        if (fileName.lowercase() == "railway/route/routes.txt") {
                            authorRestrictedSwitch = true
                        }
                    }

                    val isValid = hasObject && hasTrain && hasRoute && hasRouteIndex
                    return ZipInspectResult.Inspected(
                        isValidHmmsimPack = isValid,
                        canSwitchTrain = isValid && !authorRestrictedSwitch,
                        trainFolders = trainFolders.sorted(),
                    )
                }
            } catch (e: IllegalArgumentException) {
                return ZipInspectResult.NonUtf8EntryNames
            } catch (_: Exception) {
                return ZipInspectResult.Inspected(
                    isValidHmmsimPack = false,
                    canSwitchTrain = false,
                    trainFolders = emptyList(),
                )
            }
        }

        private fun cacheKey(file: File): String =
            "${file.absolutePath}|${file.length()}|${file.lastModified()}"
    }

    // ── Persistence ────────────────────────────────────────────────────

    @Serializable
    private data class CachedEntry(
        val isValidHmmsimPack: Boolean,
        val canSwitchTrain: Boolean,
        val trainFolders: List<String>,
        val isNonUtf8: Boolean = false,
    ) {
        fun toResult(): ZipInspectResult =
            if (isNonUtf8) ZipInspectResult.NonUtf8EntryNames
            else ZipInspectResult.Inspected(isValidHmmsimPack, canSwitchTrain, trainFolders)

        companion object {
            fun from(result: ZipInspectResult): CachedEntry? = when (result) {
                is ZipInspectResult.Inspected -> CachedEntry(
                    isValidHmmsimPack = result.isValidHmmsimPack,
                    canSwitchTrain = result.canSwitchTrain,
                    trainFolders = result.trainFolders,
                )
                is ZipInspectResult.NonUtf8EntryNames -> CachedEntry(
                    isValidHmmsimPack = false,
                    canSwitchTrain = false,
                    trainFolders = emptyList(),
                    isNonUtf8 = true,
                )
            }
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        try {
            val file = cacheFile
            if (file.exists()) {
                val text = file.readText(Charsets.UTF_8)
                memoryCache = json.decodeFromString<MutableMap<String, CachedEntry>>(text)
            }
        } catch (_: Exception) {
            memoryCache = mutableMapOf()
        }
        loaded = true
    }

    private fun persistCache() {
        try {
            val file = cacheFile
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(memoryCache), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.delete()
            }
        } catch (_: Exception) {
            // Best-effort persistence
        }
    }
}
