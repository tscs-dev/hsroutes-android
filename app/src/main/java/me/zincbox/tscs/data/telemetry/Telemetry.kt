package me.zincbox.tscs.data.telemetry

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.zincbox.tscs.BuildConfig
import me.zincbox.tscs.core.database.TelemetryOutboxDao
import me.zincbox.tscs.core.database.TelemetryOutboxEntity
import me.zincbox.tscs.core.database.TscsDatabase
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.storage.ParsedLocalFile
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.di.ApplicationScope
import me.zincbox.tscs.di.CatalogHttpClient
import me.zincbox.tscs.domain.model.LocalInventory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Telemetry @Inject constructor(
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val catalogRepository: CatalogRepository,
    private val identityManager: DeviceIdentityManager,
    private val outboxDao: TelemetryOutboxDao,
    private val database: TscsDatabase,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private val log = AppLog.logger<Telemetry>()
    private val sid: String = UUID.randomUUID().toString()
    private val started = AtomicBoolean(false)
    private val mainReadyReported = AtomicBoolean(false)
    private val flushSignal = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        appScope.launch(Dispatchers.IO) {
            try {
                var previousEndpoint: String? = null
                var endpointLogged = false
                catalogRepository.state
                    .map { it.endpoints.telemetryServer?.trim()?.trimEnd('/')?.takeIf(String::isNotEmpty) }
                    .distinctUntilChanged()
                    .collect { current ->
                        if (!endpointLogged || current != previousEndpoint) {
                            log.debug("Telemetry endpoint: {}", current ?: "none")
                            endpointLogged = true
                        }
                        val changed = current != previousEndpoint
                        previousEndpoint = current
                        if (current != null && changed) {
                            flushSignal.trySend(Unit)
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.warn("Telemetry endpoint observer failed", e)
            }
        }
        appScope.launch(Dispatchers.IO) {
            try {
                flushLoop()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.warn("Telemetry flush loop terminated", e)
            }
        }
        flushSignal.trySend(Unit)
    }

    fun onMainReady(inventory: LocalInventory, scanSucceeded: Boolean) {
        if (!mainReadyReported.compareAndSet(false, true)) return
        launchTelemetry("onMainReady") {
            val base = baseOrNull() ?: return@launchTelemetry
            val now = System.currentTimeMillis()
            val events = buildList {
                add(TelemetryPayloads.appStarted(base, tsMs = now))
                if (scanSucceeded) {
                    add(TelemetryPayloads.inventorySnapshot(base, inventory, tsMs = now))
                }
            }
            enqueueEvents(events)
        }
    }

    fun recordFilesRemoved(parsedFiles: List<ParsedLocalFile>, reason: RemovalReason) {
        if (parsedFiles.isEmpty()) return
        launchTelemetry("recordFilesRemoved") {
            val base = baseOrNull() ?: return@launchTelemetry
            enqueueEvents(TelemetryPayloads.packageRemoves(base, parsedFiles, reason))
        }
    }

    fun recordDownloadResult(info: DownloadResultInfo) {
        recordDownloadResults(listOf(info))
    }

    fun recordDownloadResults(infos: List<DownloadResultInfo>) {
        if (infos.isEmpty()) return
        launchTelemetry("recordDownloadResults") {
            val base = baseOrNull() ?: return@launchTelemetry
            enqueueEvents(infos.map { TelemetryPayloads.downloadResult(base, it) })
        }
    }

    private fun launchTelemetry(tag: String, block: suspend () -> Unit) {
        appScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.warn("Telemetry {} failed", tag, e)
            }
        }
    }

    private suspend fun baseOrNull(): TelemetryBase? {
        val uuid = try {
            identityManager.ensureUuid()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn("Telemetry identity unavailable", e)
            null
        }
        if (uuid == null) {
            log.warn("Telemetry skipped: no valid device uuid")
            return null
        }
        return TelemetryBase(
            sid = sid,
            uuid = uuid.lowercase(),
            appVer = BuildConfig.VERSION_NAME,
            appCode = BuildConfig.VERSION_CODE,
        )
    }

    private suspend fun enqueueEvents(events: List<OutboxEvent>) {
        if (events.isEmpty()) return
        val now = System.currentTimeMillis()
        database.withTransaction {
            outboxDao.insertAll(
                events.map {
                    TelemetryOutboxEntity(
                        eid = it.eid,
                        payloadJson = it.payloadJson,
                        queuedAtMs = now,
                    )
                }
            )
            outboxDao.deleteExpired(now - TelemetryProtocol.OUTBOX_RETENTION_MS)
            outboxDao.trimToNewest(TelemetryProtocol.OUTBOX_MAX_EVENTS)
        }
        log.debug("Telemetry enqueued {} event(s)", events.size)
        flushSignal.trySend(Unit)
    }

    private suspend fun flushLoop() {
        var failureCount = 0
        while (currentCoroutineContext().isActive) {
            val tick = try {
                flushAvailable(failureCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failureCount += 1
                val delayMs = TelemetryProtocol.backoffDelay(failureCount)
                log.warn("Telemetry flush failed; retrying in {}ms", delayMs, e)
                FlushTick(
                    wait = false,
                    delayMs = delayMs,
                    failureCount = failureCount,
                )
            }
            failureCount = tick.failureCount
            when {
                tick.delayMs != null -> delay(tick.delayMs)
                tick.wait -> flushSignal.receive()
            }
        }
    }

    private suspend fun flushAvailable(initialFailureCount: Int): FlushTick {
        var failureCount = initialFailureCount
        val endpoint = catalogRepository.state.value.endpoints.telemetryServer
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() }
            ?: return FlushTick(wait = true, failureCount = failureCount)

        val now = System.currentTimeMillis()
        outboxDao.deleteExpired(now - TelemetryProtocol.OUTBOX_RETENTION_MS)
        outboxDao.trimToNewest(TelemetryProtocol.OUTBOX_MAX_EVENTS)

        while (true) {
            val oldest = outboxDao.oldest(TelemetryProtocol.MAX_EVENTS_PER_BATCH)
            if (oldest.isEmpty()) {
                return FlushTick(wait = true, failureCount = 0)
            }

            val batchId = UUID.randomUUID().toString()
            val sentMs = System.currentTimeMillis()
            val selection = TelemetryProtocol.selectBatch(oldest, batchId, sentMs)
            val oversizedEid = selection.oversizedEid
            if (oversizedEid != null) {
                outboxDao.deleteByEids(listOf(oversizedEid))
                log.error(
                    "Dropping oversized telemetry event eid={} bytes={}",
                    oversizedEid,
                    selection.oversizedBytes,
                )
                continue
            }
            if (selection.events.isEmpty()) {
                return FlushTick(wait = true, failureCount = failureCount)
            }

            val json = TelemetryProtocol.buildBatchJson(selection.events, batchId, sentMs)
            val compressed = TelemetryProtocol.gzipIfNeeded(json)
            val url = "$endpoint/v2/"
            log.debug(
                "Telemetry POST {} batch={} events={} bytes={} gzip={}",
                url,
                batchId,
                selection.events.size,
                compressed.bytes.size,
                compressed.gzipped,
            )
            val requestBuilder = Request.Builder()
                .url(url)
                .post(compressed.bytes.toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (compressed.gzipped) {
                requestBuilder.header("Content-Encoding", "gzip")
            }

            val response = try {
                httpClient.newCall(requestBuilder.build()).execute()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failureCount += 1
                val delayMs = TelemetryProtocol.backoffDelay(failureCount)
                log.warn("Telemetry upload failed; retrying in {}ms", delayMs, e)
                return FlushTick(
                    wait = false,
                    delayMs = delayMs,
                    failureCount = failureCount,
                )
            }

            val tick: FlushTick? = response.use { resp ->
                val code = resp.code
                when {
                    code == 200 -> {
                        val body = try {
                            resp.peekBody(TelemetryProtocol.MAX_ACK_RESPONSE_BYTES.toLong()).string()
                        } catch (e: Exception) {
                            failureCount += 1
                            val delayMs = TelemetryProtocol.backoffDelay(failureCount)
                            log.warn("Telemetry ack read failed; retrying in {}ms", delayMs, e)
                            return@use FlushTick(
                                wait = false,
                                delayMs = delayMs,
                                failureCount = failureCount,
                            )
                        }
                        val ack = TelemetryProtocol.parseAckResponse(body)
                        if (ack == null) {
                            failureCount += 1
                            val delayMs = TelemetryProtocol.backoffDelay(failureCount)
                            log.warn(
                                "Telemetry ack parse failed; retrying in {}ms body={}",
                                delayMs,
                                body.take(TelemetryProtocol.MAX_ERROR_LOG_BODY_CHARS),
                            )
                            return@use FlushTick(
                                wait = false,
                                delayMs = delayMs,
                                failureCount = failureCount,
                            )
                        }
                        val batchEids = selection.events.map { it.eid }.toSet()
                        val acknowledged = ack.ack.filterTo(mutableSetOf<String>()) { it in batchEids }
                        val toDelete = acknowledged.toMutableSet()
                        var rejectedCount = 0
                        var retryableCount = 0
                        for (rejected in ack.rejected) {
                            if (rejected.eid !in batchEids) continue
                            if (rejected.retry) {
                                retryableCount += 1
                                log.debug(
                                    "Telemetry retryable rejection eid={} code={}",
                                    rejected.eid,
                                    rejected.code,
                                )
                            } else {
                                rejectedCount += 1
                                toDelete += rejected.eid
                                log.warn(
                                    "Telemetry rejected eid={} code={}",
                                    rejected.eid,
                                    rejected.code,
                                )
                            }
                        }
                        log.debug(
                            "Telemetry batch {} acked={} rejected={} retryable={}",
                            batchId,
                            acknowledged.size,
                            rejectedCount,
                            retryableCount,
                        )
                        if (toDelete.isNotEmpty()) {
                            outboxDao.deleteByEids(toDelete.toList())
                            failureCount = 0
                            null
                        } else {
                            failureCount += 1
                            val delayMs = TelemetryProtocol.backoffDelay(failureCount)
                            log.warn(
                                "Telemetry ack made no progress batch={} eids={}; retrying in {}ms",
                                batchId,
                                selection.events.joinToString(",") { it.eid },
                                delayMs,
                            )
                            FlushTick(
                                wait = false,
                                delayMs = delayMs,
                                failureCount = failureCount,
                            )
                        }
                    }
                    code == 429 -> {
                        val retryAfterMs = TelemetryProtocol.parseRetryAfterMs(resp.header("Retry-After"))
                        failureCount += 1
                        val delayMs = TelemetryProtocol.backoffDelay(failureCount, retryAfterMs)
                        log.warn(
                            "Telemetry rate limited HTTP 429 retryAfter={} retryingIn={}ms",
                            resp.header("Retry-After"),
                            delayMs,
                        )
                        FlushTick(
                            wait = false,
                            delayMs = delayMs,
                            failureCount = failureCount,
                        )
                    }
                    TelemetryProtocol.isRetryableHttpStatus(code) -> {
                        failureCount += 1
                        val delayMs = TelemetryProtocol.backoffDelay(failureCount)
                        log.warn(
                            "Telemetry upload failed HTTP {} body={}; retrying in {}ms",
                            code,
                            errorBodySnippet(resp),
                            delayMs,
                        )
                        FlushTick(
                            wait = false,
                            delayMs = delayMs,
                            failureCount = failureCount,
                        )
                    }
                    else -> {
                        log.error(
                            "Telemetry upload rejected HTTP {} eids={} body={}",
                            code,
                            selection.events.joinToString(",") { it.eid },
                            errorBodySnippet(resp),
                        )
                        outboxDao.deleteByEids(selection.events.map { it.eid })
                        failureCount = 0
                        null
                    }
                }
            }
            if (tick != null) return tick
        }
    }

    private fun errorBodySnippet(response: Response): String = try {
        response.peekBody(64L * 1024).string().take(TelemetryProtocol.MAX_ERROR_LOG_BODY_CHARS)
    } catch (_: Exception) {
        ""
    }

    private data class FlushTick(
        val wait: Boolean,
        val delayMs: Long? = null,
        val failureCount: Int,
    )
}
