package me.zincbox.tscs

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dagger.hilt.android.HiltAndroidApp
import me.zincbox.tscs.data.transfer.DownloadNotificationManager
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class TscsApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    @CatalogHttpClient
    lateinit var catalogHttpClient: OkHttpClient

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        DownloadNotificationManager.createNotificationChannel(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(context: android.content.Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { catalogHttpClient }))
            }
            .crossfade(true)
            .build()
}
