package me.zincbox.tscs.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import me.zincbox.tscs.core.database.DownloadTaskDao
import me.zincbox.tscs.core.database.TscsDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideTscsDatabase(@ApplicationContext context: Context): TscsDatabase =
        Room.databaseBuilder(context, TscsDatabase::class.java, "tscs_catalog.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideDownloadTaskDao(database: TscsDatabase): DownloadTaskDao =
        database.downloadTaskDao()
}
