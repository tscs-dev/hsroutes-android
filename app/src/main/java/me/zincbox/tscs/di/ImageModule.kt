package me.zincbox.tscs.di

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LqImageLoaderQualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HqImageLoaderQualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LqDiskCache

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HqDiskCache

@Module
@InstallIn(SingletonComponent::class)
object ImageModule {

    private const val LQ_CACHE_MAX_BYTES = 50L * 1024 * 1024  // 50 MB
    private const val HQ_CACHE_MAX_BYTES = 100L * 1024 * 1024 // 100 MB

    @Provides
    @Singleton
    fun provideSharedMemoryCache(
        @ApplicationContext context: Context,
    ): MemoryCache = MemoryCache.Builder()
        .maxSizePercent(context, 0.25)
        .build()

    @Provides
    @Singleton
    @LqDiskCache
    fun provideLqDiskCache(
        @ApplicationContext context: Context,
    ): DiskCache = DiskCache.Builder()
        .directory(context.cacheDir.resolve("image_cache_lq").toOkioPath())
        .maxSizeBytes(LQ_CACHE_MAX_BYTES)
        .build()

    @Provides
    @Singleton
    @HqDiskCache
    fun provideHqDiskCache(
        @ApplicationContext context: Context,
    ): DiskCache = DiskCache.Builder()
        .directory(context.cacheDir.resolve("image_cache_hq").toOkioPath())
        .maxSizeBytes(HQ_CACHE_MAX_BYTES)
        .build()

    @Provides
    @Singleton
    @LqImageLoaderQualifier
    fun provideLqImageLoader(
        @ApplicationContext context: Context,
        memoryCache: MemoryCache,
        @LqDiskCache diskCache: DiskCache,
        @CatalogHttpClient httpClient: OkHttpClient,
    ): ImageLoader = ImageLoader.Builder(context)
        .memoryCache(memoryCache)
        .diskCache(diskCache)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { httpClient })) }
        .crossfade(true)
        .build()

    @Provides
    @Singleton
    @HqImageLoaderQualifier
    fun provideHqImageLoader(
        @ApplicationContext context: Context,
        memoryCache: MemoryCache,
        @HqDiskCache diskCache: DiskCache,
        @CatalogHttpClient httpClient: OkHttpClient,
    ): ImageLoader = ImageLoader.Builder(context)
        .memoryCache(memoryCache)
        .diskCache(diskCache)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { httpClient })) }
        .crossfade(true)
        .build()
}
