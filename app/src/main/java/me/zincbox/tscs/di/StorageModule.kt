package me.zincbox.tscs.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.storage.DirectoryMoveInstaller
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.HmmsimInstaller
import me.zincbox.tscs.core.storage.LegacyInstaller
import me.zincbox.tscs.core.storage.PlatformInstaller
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {

    @Provides
    @Singleton
    @HmmsimInstaller
    fun provideHmmsimInstaller(workspace: ExternalWorkspace): PlatformInstaller =
        DirectoryMoveInstaller(
            platform = GamePlatform.HMMSIM,
            hidesFiles = true,
            targetDirProvider = { workspace.getHmmsimDir() },
            workspace = workspace,
        )

    @Provides
    @Singleton
    @LegacyInstaller
    fun provideLegacyInstaller(workspace: ExternalWorkspace): PlatformInstaller =
        DirectoryMoveInstaller(
            platform = GamePlatform.HMMSIM_LEGACY,
            hidesFiles = false,
            targetDirProvider = { workspace.getLegacyDownloadDir() },
            workspace = workspace,
        )
}
