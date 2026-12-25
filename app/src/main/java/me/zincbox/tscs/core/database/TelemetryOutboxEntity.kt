package me.zincbox.tscs.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "telemetry_outbox",
    indices = [Index(value = ["eid"], unique = true)],
)
data class TelemetryOutboxEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val eid: String,
    val payloadJson: String,
    val queuedAtMs: Long,
)
