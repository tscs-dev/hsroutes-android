package me.zincbox.tscs.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import me.zincbox.tscs.data.dto.UpdateClientInfo
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Checks for app updates by fetching `{UPDATE_SERVER}/clients.json`
 * and parsing the `"Official-Android"` entry.
 */
@Singleton
class UpdateRepository @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val catalogRepository: CatalogRepository,
    private val json: Json,
) {
    suspend fun checkForUpdate(): Result<UpdateClientInfo?> = withContext(Dispatchers.IO) {
        val updateUrl = catalogRepository.state.value.endpoints.updateServer
            ?: return@withContext Result.success(null)

        val url = "$updateUrl/clients.json"
        try {
            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: "{}"
                val root = json.parseToJsonElement(body).jsonObject
                val androidObj = root[ARCH_KEY]?.jsonObject
                    ?: return@withContext Result.success(null)

                val info = json.decodeFromJsonElement(UpdateClientInfo.serializer(), androidObj)
                Result.success(info)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val ARCH_KEY = "Official-Android"
    }
}
