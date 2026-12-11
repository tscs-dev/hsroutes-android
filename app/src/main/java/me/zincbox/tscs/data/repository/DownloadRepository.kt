package me.zincbox.tscs.data.repository

import kotlinx.coroutines.flow.Flow
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.DownloadTaskDao
import me.zincbox.tscs.core.database.DownloadTaskEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Thin wrapper around [DownloadTaskDao] for the data layer boundary. */
@Singleton
class DownloadRepository @Inject constructor(
    private val dao: DownloadTaskDao,
) {
    fun observeAll(): Flow<List<DownloadTaskEntity>> = dao.observeAll()

    fun observeByKey(packId: String, platform: String): Flow<DownloadTaskEntity?> =
        dao.observeByKey(packId, platform)

    suspend fun getAll(): List<DownloadTaskEntity> = dao.getAll()

    suspend fun getByKey(packId: String, platform: String): DownloadTaskEntity? =
        dao.getByKey(packId, platform)

    suspend fun upsert(task: DownloadTaskEntity) = dao.upsert(task)

    suspend fun update(task: DownloadTaskEntity) = dao.update(task)

    suspend fun delete(task: DownloadTaskEntity) = dao.delete(task)

    suspend fun deleteByKey(packId: String, platform: String) = dao.deleteByKey(packId, platform)

    suspend fun updateProgress(
        packId: String,
        platform: String,
        status: DownloadStatus,
        downloadedBytes: Long,
        totalBytes: Long,
        speed: Long,
    ) = dao.updateProgress(packId, platform, status, downloadedBytes, totalBytes, speed, System.currentTimeMillis())
}
