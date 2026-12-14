package me.zincbox.tscs.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {

    @Query("SELECT * FROM download_tasks ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks ORDER BY createdAtMillis DESC")
    suspend fun getAll(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE packId = :packId AND platform = :platform")
    suspend fun getByKey(packId: String, platform: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE packId = :packId AND platform = :platform")
    fun observeByKey(packId: String, platform: String): Flow<DownloadTaskEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity)

    @Update
    suspend fun update(task: DownloadTaskEntity)

    @Delete
    suspend fun delete(task: DownloadTaskEntity)

    @Query("DELETE FROM download_tasks WHERE packId = :packId AND platform = :platform")
    suspend fun deleteByKey(packId: String, platform: String)

    @Query(
        "UPDATE download_tasks SET status = :status, downloadedBytes = :downloadedBytes, " +
            "totalBytes = :totalBytes, speedBytesPerSec = :speed, updatedAtMillis = :now " +
            "WHERE packId = :packId AND platform = :platform"
    )
    suspend fun updateProgress(
        packId: String, platform: String,
        status: DownloadStatus, downloadedBytes: Long, totalBytes: Long, speed: Long, now: Long,
    )

    @Query("UPDATE download_tasks SET etag = :etag, updatedAtMillis = :now WHERE packId = :packId AND platform = :platform")
    suspend fun updateEtag(packId: String, platform: String, etag: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE download_tasks SET status = :status, errorMessage = :errorMessage, updatedAtMillis = :now WHERE packId = :packId AND platform = :platform")
    suspend fun updateStatus(packId: String, platform: String, status: DownloadStatus, errorMessage: String? = null, now: Long = System.currentTimeMillis())
}
