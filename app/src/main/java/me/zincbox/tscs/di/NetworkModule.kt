package me.zincbox.tscs.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import me.zincbox.tscs.core.network.ClientMetadataInterceptor
import me.zincbox.tscs.core.network.RedirectCookieJar
import me.zincbox.tscs.core.network.TlsTrustConfig
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CatalogHttpClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadHttpClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    @CatalogHttpClient
    fun provideCatalogHttpClient(
        @ApplicationContext context: Context,
        interceptor: ClientMetadataInterceptor,
    ): OkHttpClient {
        val ssl = TlsTrustConfig.createCatalogSslConfig(context)
        return OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .sslSocketFactory(ssl.socketFactory, ssl.trustManager)
            .addInterceptor(interceptor)
            .build()
    }

    @Provides
    @Singleton
    @DownloadHttpClient
    fun provideDownloadHttpClient(
        @ApplicationContext context: Context,
        interceptor: ClientMetadataInterceptor,
        cookieJar: RedirectCookieJar,
    ): OkHttpClient {
        val ssl = TlsTrustConfig.createDownloadSslConfig(context)
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .sslSocketFactory(ssl.socketFactory, ssl.trustManager)
            .hostnameVerifier(TlsTrustConfig.IpAwareHostnameVerifier())
            .cookieJar(cookieJar)
            .addInterceptor(interceptor)
            .build()
    }

    @Provides
    @Singleton
    fun provideRedirectCookieJar(): RedirectCookieJar = RedirectCookieJar()
}
