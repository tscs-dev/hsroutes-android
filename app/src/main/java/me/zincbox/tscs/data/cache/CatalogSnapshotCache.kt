package me.zincbox.tscs.data.cache

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.zincbox.tscs.data.dto.CatalogResponse
import java.io.File
import java.io.FileOutputStream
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
 * Write operations use `tmp + fsync + renameTo` for crash safety.
 */
@Singleton
class CatalogSnapshotCache @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
) {
    private val cacheDir = File(context.filesDir, "cache").also { it.mkdirs() }
    private val snapshotFile = File(cacheDir, "catalog_snapshot.json")
    private val etagFile = File(cacheDir, "catalog_etag.txt")

    suspend fun readSnapshot(): CatalogResponse? = withContext(Dispatchers.IO) {
        try {
            if (!snapshotFile.exists()) return@withContext null
            val text = snapshotFile.readText(Charsets.UTF_8)
            json.decodeFromString<CatalogResponse>(text)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun readEtag(): String? = withContext(Dispatchers.IO) {
        try {
            if (!etagFile.exists()) return@withContext null
            etagFile.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun writeSnapshot(response: CatalogResponse, etag: String?) = withContext(Dispatchers.IO) {
        atomicWrite(snapshotFile, json.encodeToString(CatalogResponse.serializer(), response))
        if (etag != null) {
            atomicWrite(etagFile, etag)
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        snapshotFile.delete()
        etagFile.delete()
    }

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(content.toByteArray(Charsets.UTF_8))
            fos.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            tmp.delete()
        }
    }
}
