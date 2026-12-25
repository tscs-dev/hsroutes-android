package me.zincbox.tscs

import android.app.Application
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.log.LogLevel
import me.zincbox.tscs.data.telemetry.Telemetry
import me.zincbox.tscs.data.transfer.DownloadNotificationManager
import me.zincbox.tscs.di.HqImageLoaderQualifier
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class TscsApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    @HqImageLoaderQualifier
    lateinit var hqImageLoader: ImageLoader

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var telemetry: Telemetry

    private val log = AppLog.logger<TscsApplication>()

    override fun onCreate() {
        super.onCreate()
        AppLog.init(
            logDirectory = File(filesDir, "logs"),
            logcatMinLevel = if (BuildConfig.DEBUG) LogLevel.DEBUG else LogLevel.INFO,
            fileMinLevel = LogLevel.DEBUG,
        )
        log.info(
            "App started: version={} ({}), sdk={}, device={} {}",
            BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT,
            Build.MANUFACTURER, Build.MODEL,
        )
        telemetry.start()
        DownloadNotificationManager.createNotificationChannel(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(context: android.content.Context): ImageLoader = hqImageLoader
}
