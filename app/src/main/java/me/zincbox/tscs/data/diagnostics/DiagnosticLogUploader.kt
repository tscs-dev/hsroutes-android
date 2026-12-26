package me.zincbox.tscs.data.diagnostics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.di.CatalogHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

enum class LogUploadOutcome {
    SUCCESS, NO_LOGS, UNAUTHORIZED, TOO_LARGE, FAILED
}

@Singleton
class DiagnosticLogUploader @Inject constructor(
    @ApplicationContext private val context: Context,
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val catalogRepository: CatalogRepository,
) {
    private val log = AppLog.logger<DiagnosticLogUploader>()

    @OptIn(InternalCoroutinesApi::class)
    suspend fun upload(token: String): LogUploadOutcome = withContext(Dispatchers.IO) {
        cleanupOrphanLogZips(context.cacheDir)

        val endpoint = catalogRepository.state.value.endpoints.telemetryServer
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() }
        if (endpoint == null) {
            log.warn("Diagnostic log upload skipped: no telemetry endpoint")
            return@withContext LogUploadOutcome.FAILED
        }

        AppLog.flush()
        val files = AppLog.sessionFilesForUpload()
        if (files.isEmpty()) return@withContext LogUploadOutcome.NO_LOGS

        val tempZip = File(context.cacheDir, "$TEMP_LOG_ZIP_PREFIX${UUID.randomUUID()}.zip")
        try {
            buildLogZip(files, tempZip)
            log.debug(
                "Diagnostic log upload starting: files={} zipBytes={}",
                files.size,
                tempZip.length(),
            )
            val request = buildLogUploadRequest(endpoint, token, tempZip)
            val uploadClient = httpClient.newBuilder()
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .build()
            val call = uploadClient.newCall(request)
            currentCoroutineContext().job.invokeOnCompletion(onCancelling = true) { cause ->
                if (cause != null) call.cancel()
            }
            call.execute().use { response ->
                val outcome = logUploadOutcomeForCode(response.code)
                if (outcome == LogUploadOutcome.SUCCESS) {
                    log.debug("Diagnostic log upload succeeded: HTTP {}", response.code)
                } else if (outcome == LogUploadOutcome.FAILED) {
                    val snippet = try {
                        response.peekBody(4096).string().take(1024)
                    } catch (_: Exception) {
                        ""
                    }
                    log.warn("Diagnostic log upload failed HTTP {} body={}", response.code, snippet)
                }
                outcome
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            log.warn("Diagnostic log upload failed", e)
            LogUploadOutcome.FAILED
        } finally {
            tempZip.delete()
        }
    }
}

private const val TEMP_LOG_ZIP_PREFIX = "diagnostic-logs-"

internal fun cleanupOrphanLogZips(cacheDir: File) {
    val files = try {
        cacheDir.listFiles()
    } catch (_: Exception) {
        null
    } ?: return
    for (file in files) {
        if (file.isFile &&
            file.name.startsWith(TEMP_LOG_ZIP_PREFIX) &&
            file.name.endsWith(".zip")
        ) {
            try {
                file.delete()
            } catch (_: Exception) {
            }
        }
    }
}

internal fun buildLogZip(files: List<File>, output: File) {
    output.parentFile?.mkdirs()
    ZipOutputStream(BufferedOutputStream(FileOutputStream(output))).use { zip ->
        for (file in files) {
            val entry = ZipEntry(file.name).apply { method = ZipEntry.DEFLATED }
            zip.putNextEntry(entry)
            FileInputStream(file).use { input -> input.copyTo(zip) }
            zip.closeEntry()
        }
    }
}

internal fun buildLogUploadRequest(endpoint: String, token: String, zipFile: File): Request =
    Request.Builder()
        .url("${endpoint.trimEnd('/')}/v2/logs/")
        .post(zipFile.asRequestBody("application/zip".toMediaType()))
        .header("Authorization", "Bearer ${token.trim()}")
        .build()

internal fun logUploadOutcomeForCode(code: Int): LogUploadOutcome = when {
    code in 200..299 -> LogUploadOutcome.SUCCESS
    code == 401 -> LogUploadOutcome.UNAUTHORIZED
    code == 413 -> LogUploadOutcome.TOO_LARGE
    else -> LogUploadOutcome.FAILED
}
