package me.zincbox.tscs.data.cache

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.data.dto.CatalogResponse
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single-file JSON snapshot of the last successful `/v2/mobile/catalog`
 * response, stored in the app-private directory.
 *
 * Used for:
 * - ETag-based conditional requests (304 Not Modified).
 * - Offline fallback when the user enters the app without network.
 *
 * Write/clear operations are serialized. Writes use tmp + fsync + atomic replace so a process
 * crash never leaves a new snapshot paired with an old ETag. Directory entries themselves are
 * not fsynced for a sudden-power-loss guarantee.
 */
@Singleton
class CatalogSnapshotCache internal constructor(
    cacheDir: File,
    private val json: Json,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        json: Json,
    ) : this(File(context.filesDir, "cache"), json)

    private val cacheDir = cacheDir.also { it.mkdirs() }
    private val snapshotFile = File(cacheDir, "catalog_snapshot.json")
    private val etagFile = File(cacheDir, "catalog_etag.txt")
    private val ioMutex = Mutex()

    suspend fun readSnapshot(): CatalogResponse? = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            try {
                if (!snapshotFile.exists()) return@withLock null
                val text = snapshotFile.readText(Charsets.UTF_8)
                json.decodeFromString<CatalogResponse>(text)
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun readEtag(): String? = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            try {
                if (!etagFile.exists()) return@withLock null
                etagFile.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun writeSnapshot(response: CatalogResponse, etag: String?): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            // Invalidate the old validator first. If it cannot be removed, do not replace the
            // snapshot: an old ETag pointing at a newer snapshot is the unsafe combination.
            if (!deleteIfExists(etagFile)) return@withLock false
            if (!atomicWrite(snapshotFile, json.encodeToString(CatalogResponse.serializer(), response))) {
                return@withLock false
            }
            val newEtag = etag?.takeIf { it.isNotBlank() }
            if (newEtag != null && !atomicWrite(etagFile, newEtag)) {
                deleteIfExists(etagFile)
                return@withLock false
            }
            true
        }
    }

    suspend fun clear(): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            // Never remove the snapshot while an old validator might remain.
            if (!deleteIfExists(etagFile)) return@withLock false
            deleteIfExists(snapshotFile)
        }
    }

    private fun deleteIfExists(file: File): Boolean = try {
        Files.deleteIfExists(file.toPath())
        true
    } catch (_: Exception) {
        false
    }

    private fun atomicWrite(target: File, content: String): Boolean {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        return try {
            FileOutputStream(tmp).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.fd.sync()
            }
            try {
                // Unlike File.renameTo on Windows, Files.move can atomically replace an
                // existing target. java.nio.file is available from minSdk 26.
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
                true
            } catch (_: AtomicMoveNotSupportedException) {
                // Preserve the previous rename behaviour on file systems that cannot
                // guarantee an atomic replacement. A failure returns false and the caller
                // keeps the cache safe by not writing a matching ETag.
                tmp.renameTo(target)
            }
        } catch (_: Exception) {
            false
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}
