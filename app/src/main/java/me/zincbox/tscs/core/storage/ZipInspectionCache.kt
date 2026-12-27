package me.zincbox.tscs.core.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.log.AppLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result of inspecting a ZIP file for Hmmsim pack validity and
 * train-switch eligibility.
 */
sealed class ZipInspectResult {
    data class Inspected(
        /** True when conditions 1-4 from AUD-05 are all satisfied. */
        val isValidHmmsimBvePack: Boolean,
        /**
         * True when the pack is a valid Hmmsim pack and train-switching
         * has not been restricted by the author or format.
         */
        val canSwitchTrain: Boolean,
        /** Sorted, deduplicated one-level sub-directory names under `train/`. */
        val trainFolders: List<String>,
        /** True when the ZIP contains a root-level `Scenarios.txt` (Hmmsim 2 native addon format). */
        val isValidHmmsim2NativePack: Boolean = false,
    ) : ZipInspectResult()

    /** The ZIP contains entry names that are not valid UTF-8. */
    data object NonUtf8EntryNames : ZipInspectResult()
}

/**
 * Inspects `.zip` files for Hmmsim pack structure (AUD-05 five-condition
 * check) and caches results keyed by `(cache version, path, size, lastModified)`.
 *
 * Uses [openZipFile] so legacy (non-UTF-8) entry names do not reject an
 * otherwise valid pack; malformed names that cannot be decoded with the
 * fallback charsets are mapped to [ZipInspectResult.NonUtf8EntryNames].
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
        private val log = AppLog.logger<ZipInspectionCache>()
        private const val CACHE_VERSION = 3

        internal fun inspectZip(file: File): ZipInspectResult {
            try {
                openZipFile(file).use { zip ->
                    var hasObject = false
                    var hasTrain = false
                    var hasRoute = false
                    var hasRouteIndex = false
                    var authorRestrictedSwitch = false
                    var hasScenariosTxt = false
                    val trainFolders = mutableSetOf<String>()

                    val entries = try {
                        zip.entries().toList()
                    } catch (_: IllegalArgumentException) {
                        log.warn(
                            "Zip rejected: non-UTF8 entry names in {} ({} bytes)",
                            file.absolutePath, file.length(),
                        )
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
                        if (fileName.equals("Scenarios.txt", ignoreCase = true) && '/' !in fileName) {
                            hasScenariosTxt = true
                        }
                    }

                    val isValid = hasObject && hasTrain && hasRoute && hasRouteIndex
                    val canSwitch = isValid && !authorRestrictedSwitch && !hasScenariosTxt
                    if (!isValid) {
                        log.warn(
                            "Not a valid Hmmsim pack: {} ({} bytes): object={}, train={}, route={}, routesTxt={}, scenariosTxt={}, entries={}",
                            file.absolutePath, file.length(),
                            hasObject, hasTrain, hasRoute, hasRouteIndex, hasScenariosTxt, entries.size,
                        )
                    } else if (!canSwitch) {
                        val reason = when {
                            authorRestrictedSwitch -> "author-restricted (railway/route/routes.txt)"
                            hasScenariosTxt -> "Hmmsim2 native (Scenarios.txt)"
                            else -> "unknown"
                        }
                        log.info(
                            "Pack {} is a valid BVE pack but train switch is disabled: {}",
                            file.absolutePath, reason,
                        )
                    }
                    return ZipInspectResult.Inspected(
                        isValidHmmsimBvePack = isValid,
                        canSwitchTrain = canSwitch,
                        trainFolders = trainFolders.sorted(),
                        isValidHmmsim2NativePack = hasScenariosTxt,
                    )
                }
            } catch (_: IllegalArgumentException) {
                log.warn(
                    "Zip rejected: non-UTF8 entry names in {} ({} bytes)",
                    file.absolutePath, file.length(),
                )
                return ZipInspectResult.NonUtf8EntryNames
            } catch (e: Exception) {
                log.warn(
                    "Zip rejected: cannot open/read {} ({} bytes)",
                    file.absolutePath, file.length(), e,
                )
                return ZipInspectResult.Inspected(
                    isValidHmmsimBvePack = false,
                    canSwitchTrain = false,
                    trainFolders = emptyList(),
                    isValidHmmsim2NativePack = false,
                )
            }
        }

        private fun cacheKey(file: File): String =
            "v$CACHE_VERSION|${file.absolutePath}|${file.length()}|${file.lastModified()}"
    }

    // ── Persistence ────────────────────────────────────────────────────

    @Serializable
    private data class CachedEntry(
        val isValidHmmsimBvePack: Boolean,
        val canSwitchTrain: Boolean,
        val trainFolders: List<String>,
        val isNonUtf8: Boolean = false,
        val isValidHmmsim2NativePack: Boolean = false,
    ) {
        fun toResult(): ZipInspectResult =
            if (isNonUtf8) ZipInspectResult.NonUtf8EntryNames
            else ZipInspectResult.Inspected(
                isValidHmmsimBvePack, canSwitchTrain, trainFolders, isValidHmmsim2NativePack,
            )

        companion object {
            fun from(result: ZipInspectResult): CachedEntry? = when (result) {
                is ZipInspectResult.Inspected -> CachedEntry(
                    isValidHmmsimBvePack = result.isValidHmmsimBvePack,
                    canSwitchTrain = result.canSwitchTrain,
                    trainFolders = result.trainFolders,
                    isValidHmmsim2NativePack = result.isValidHmmsim2NativePack,
                )
                is ZipInspectResult.NonUtf8EntryNames -> CachedEntry(
                    isValidHmmsimBvePack = false,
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
                    .filterKeys { it.startsWith("v$CACHE_VERSION|") }
                    .toMutableMap()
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
