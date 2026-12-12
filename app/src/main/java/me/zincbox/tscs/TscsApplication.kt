package me.zincbox.tscs

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import me.zincbox.tscs.data.transfer.DownloadNotificationManager
import me.zincbox.tscs.di.LqImageLoaderQualifier
import javax.inject.Inject

@HiltAndroidApp
class TscsApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    @LqImageLoaderQualifier
    lateinit var lqImageLoader: ImageLoader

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

    override fun newImageLoader(context: android.content.Context): ImageLoader = lqImageLoader
}
