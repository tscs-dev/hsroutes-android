package me.zincbox.tscs.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN dlId TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN attNo INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN attNetBytes INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE download_tasks ADD COLUMN cancelRequested INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `telemetry_outbox` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`eid` TEXT NOT NULL, " +
                "`payloadJson` TEXT NOT NULL, " +
                "`queuedAtMs` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_telemetry_outbox_eid` " +
                "ON `telemetry_outbox` (`eid`)"
        )
    }
}
