package me.zincbox.tscs

import android.app.Application
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dagger.hilt.android.HiltAndroidApp
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class TscsApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    @CatalogHttpClient
    lateinit var catalogHttpClient: OkHttpClient

    override fun newImageLoader(context: android.content.Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { catalogHttpClient }))
            }
            .crossfade(true)
            .build()
}
