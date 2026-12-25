package me.zincbox.tscs.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface TelemetryOutboxDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(events: List<TelemetryOutboxEntity>)

    @Query("SELECT * FROM telemetry_outbox ORDER BY id ASC LIMIT :limit")
    suspend fun oldest(limit: Int): List<TelemetryOutboxEntity>

    @Query("DELETE FROM telemetry_outbox WHERE eid IN (:eids)")
    suspend fun deleteByEids(eids: List<String>)

    @Query("DELETE FROM telemetry_outbox WHERE queuedAtMs < :cutoffMs")
    suspend fun deleteExpired(cutoffMs: Long)

    @Query(
        "DELETE FROM telemetry_outbox WHERE id NOT IN (" +
            "SELECT id FROM telemetry_outbox ORDER BY id DESC LIMIT :keep)"
    )
    suspend fun trimToNewest(keep: Int)
}
