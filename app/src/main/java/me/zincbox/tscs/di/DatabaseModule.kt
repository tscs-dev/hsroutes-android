package me.zincbox.tscs.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import me.zincbox.tscs.core.database.DownloadTaskDao
import me.zincbox.tscs.core.database.MIGRATION_4_5
import me.zincbox.tscs.core.database.TelemetryOutboxDao
import me.zincbox.tscs.core.database.TscsDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideTscsDatabase(@ApplicationContext context: Context): TscsDatabase =
        Room.databaseBuilder(context, TscsDatabase::class.java, "tscs_catalog.db")
            .addMigrations(MIGRATION_4_5)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideDownloadTaskDao(database: TscsDatabase): DownloadTaskDao =
        database.downloadTaskDao()

    @Provides
    fun provideTelemetryOutboxDao(database: TscsDatabase): TelemetryOutboxDao =
        database.telemetryOutboxDao()
}
