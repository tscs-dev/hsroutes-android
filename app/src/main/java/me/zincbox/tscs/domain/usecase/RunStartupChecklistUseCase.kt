package me.zincbox.tscs.domain.usecase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.zincbox.tscs.core.common.AppLogger
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.network.ClientMetadataInterceptor
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.DevSpec
import me.zincbox.tscs.data.repository.SourceDiscoveryService
import me.zincbox.tscs.data.repository.UgcRepository
import me.zincbox.tscs.di.CatalogHttpClient
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.ChecklistTask
import me.zincbox.tscs.domain.model.StartupChecklistState
import me.zincbox.tscs.domain.model.TASK_CATALOG
import me.zincbox.tscs.domain.model.TASK_DEVSPEC
import me.zincbox.tscs.domain.model.TASK_IDENTITY
import me.zincbox.tscs.domain.model.TASK_LOCAL_SCAN
import me.zincbox.tscs.domain.model.TASK_PERMISSION
import me.zincbox.tscs.domain.model.TASK_SOURCE
import me.zincbox.tscs.domain.model.TASK_UGC_POP
import me.zincbox.tscs.domain.model.TaskStatus
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates the five-phase Splash startup checklist.
 *
 * Writes progress to a caller-provided [MutableStateFlow] so the UI
 * can render each task's live status.
 */
@Singleton
class RunStartupChecklistUseCase @Inject constructor(
    private val workspace: ExternalWorkspace,
    private val identityManager: DeviceIdentityManager,
    private val gameDetector: GameEnvironmentDetector,
    private val inventoryManager: HmmsimInventoryManager,
    private val sourceDiscovery: SourceDiscoveryService,
    private val catalogRepository: CatalogRepository,
    private val ugcRepository: UgcRepository,
    private val interceptor: ClientMetadataInterceptor,
    private val prefs: AppPreferencesDataSource,
    @CatalogHttpClient private val httpClient: OkHttpClient,
    private val json: Json,
    private val logger: AppLogger,
) {
    enum class NotificationPhaseResult { NEEDS_CHECK, GRANTED, SKIPPED }

    /**
     * Runs the full checklist. Call from a ViewModel's coroutineScope.
     *
     * @param state The mutable state flow to update with live task progress.
     * @param skipPermissionPhase True if storage permission was already confirmed.
     * @param notificationResult Notification permission outcome.
     */
    suspend fun run(
        state: MutableStateFlow<StartupChecklistState>,
        skipPermissionPhase: Boolean = false,
        notificationResult: NotificationPhaseResult = NotificationPhaseResult.NEEDS_CHECK,
    ) {
        if (!skipPermissionPhase) {
            state.updateTask(TASK_PERMISSION) { it.copy(status = TaskStatus.RUNNING) }
            state.update { it.copy(phase = ChecklistPhase.PERMISSION_STORAGE) }
            return // ViewModel resumes after permission grant
        }

        // ── Notification permission phase ──────────────────────────
        when (notificationResult) {
            NotificationPhaseResult.NEEDS_CHECK -> {
                state.updateTask(TASK_PERMISSION) { it.copy(status = TaskStatus.RUNNING) }
                state.update { it.copy(phase = ChecklistPhase.PERMISSION_NOTIFICATION) }
                return // ViewModel resumes after notification permission grant/skip
            }
            NotificationPhaseResult.GRANTED -> {
                state.updateTask(TASK_PERMISSION) {
                    it.copy(status = TaskStatus.SUCCESS, durationMs = 0)
                }
            }
            NotificationPhaseResult.SKIPPED -> {
                state.updateTask(TASK_PERMISSION) {
                    it.copy(status = TaskStatus.WARNING, durationMs = 0)
                }
            }
        }

        // Warm up language preference cache for the interceptor
        try {
            interceptor.cachedPreferEnglish = prefs.preferEnglish.first()
        } catch (_: Exception) { /* ignore */ }

        // ── Phase 1: Local Init (parallel) ─────────────────────────
        state.update { it.copy(phase = ChecklistPhase.LOCAL_INIT) }

        coroutineScope {
            val identityJob = async {
                runTask(state, TASK_IDENTITY) {
                    workspace.ensureDirectories()
                    identityManager.reconcileQuorum()
                    gameDetector.refresh()
                }
            }
            val scanJob = async {
                runTask(state, TASK_LOCAL_SCAN) {
                    inventoryManager.refresh()
                }
            }
            identityJob.await()
            scanJob.await()
        }

        if (state.value.tasks.any { it.id in setOf(TASK_IDENTITY, TASK_LOCAL_SCAN) && it.status == TaskStatus.FAILED }) {
            state.update { it.copy(phase = ChecklistPhase.FAILED) }
            return
        }

        // ── Phase 2: Source Discovery ──────────────────────────────
        state.update { it.copy(phase = ChecklistPhase.SOURCE_DISCOVERY) }

        runTask(state, TASK_SOURCE) {
            val result = sourceDiscovery.discoverSource(httpClient)
            catalogRepository.updateFromDiscovery(result)

            // Protocol version hard error: sources.json declares a version beyond client support
            if (result.protocolTooNew) {
                throw ProtocolVersionException(
                    remoteVersion = result.protocolVersion ?: "?",
                    clientVersion = SourceDiscoveryService.CLIENT_PROTOCOL_VERSION,
                )
            }

            if (result.activeSource == null) {
                // Throw the aggregated exception with per-mirror details, or a generic one
                throw result.error
                    ?: IllegalStateException("No source server found")
            }
            val src = result.activeSource
            val ep = result.endpoints
            logger.info("Checklist", "Source: ${src.apiUrl}")
            logger.info("Checklist", "Endpoints: UGC=${ep.ugcServer ?: "none"}, Update=${ep.updateServer ?: "none"}, Telemetry=${ep.telemetryServer ?: "none"}")
        }

        if (state.value.tasks.first { it.id == TASK_SOURCE }.status == TaskStatus.FAILED) {
            val hasSnapshot = catalogRepository.loadOfflineSnapshot()
            state.update { it.copy(phase = ChecklistPhase.FAILED, hasOfflineSnapshot = hasSnapshot) }
            return
        }

        // ── Phase 3: Remote Sync (supervisor, non-critical tasks can fail) ──
        state.update { it.copy(phase = ChecklistPhase.REMOTE_SYNC) }

        supervisorScope {
            val catalogJob = async {
                runTask(state, TASK_CATALOG, critical = true) {
                    when (val result = catalogRepository.syncCatalog()) {
                        is CatalogRepository.SyncResult.Fresh -> {
                            logger.info("Catalog", "Fresh catalog loaded (${result.response.packages.size} packages)")
                            // Check CatalogResponse protocolVersion
                            checkCatalogProtocolVersion(result.response.protocolVersion)
                        }
                        is CatalogRepository.SyncResult.NotModified ->
                            logger.info("Catalog", "304 Not Modified — cache is current")
                        is CatalogRepository.SyncResult.Error ->
                            throw RuntimeException(result.message, result.cause)
                    }
                }
            }
            val devspecJob = async {
                runTask(state, TASK_DEVSPEC, critical = false) {
                    fetchDevSpec()
                }
            }
            val ugcJob = async {
                val ugcEnabled = try { prefs.useUgcSource.first() } catch (_: Exception) { true }
                if (ugcEnabled) {
                    runTask(state, TASK_UGC_POP, critical = false) {
                        val result = ugcRepository.fetchPopSequence()
                        val ranks = result.getOrThrow()
                        catalogRepository.updateUgcPopRanks(ranks)
                        logger.info("Checklist", "UGC pop loaded: ${ranks.size} entries")
                    }
                } else {
                    catalogRepository.updateUgcPopRanks(emptyList())
                    state.updateTask(TASK_UGC_POP) {
                        it.copy(status = TaskStatus.SUCCESS, durationMs = 0)
                    }
                    logger.info("Checklist", "[${TASK_UGC_POP}] skipped (UGC disabled)")
                }
            }
            catalogJob.await()
            devspecJob.await()
            ugcJob.await()
        }

        val catalogTask = state.value.tasks.first { it.id == TASK_CATALOG }
        if (catalogTask.status == TaskStatus.FAILED) {
            val hasSnapshot = catalogRepository.loadOfflineSnapshot()
            state.update { it.copy(phase = ChecklistPhase.FAILED, hasOfflineSnapshot = hasSnapshot) }
        } else {
            state.update { it.copy(phase = ChecklistPhase.DONE, canProceed = true) }
        }
    }

    // ── DevSpec fetch ──────────────────────────────────────────────

    private suspend fun fetchDevSpec() = withContext(Dispatchers.IO) {
        val apiUrl = catalogRepository.state.value.source?.apiUrl ?: return@withContext
        val uuid = identityManager.currentUuid.value
        val url = "$apiUrl/index/devspec.json"

        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext
            val body = response.body?.string() ?: return@withContext
            val root = json.parseToJsonElement(body).jsonObject

            val throttleObj = root["Throttle"]?.jsonObject
            val throttle = throttleObj?.get(uuid)?.jsonPrimitive?.int
                ?: throttleObj?.get("*")?.jsonPrimitive?.int
                ?: 0

            val notice = if (throttle != 0 && root.containsKey("Notice_Throttled")) {
                root["Notice_Throttled"]?.jsonPrimitive?.content
            } else {
                root["Notice"]?.jsonPrimitive?.content
            }

            catalogRepository.updateDevSpec(DevSpec(throttle, notice))
            logger.info("DevSpec", "throttle=$throttle, notice=${if (notice != null) "${notice.take(50)}…" else "none"}")
        }
    }

    // ── CatalogResponse protocol version guard ──────────────────────

    private fun checkCatalogProtocolVersion(catalogProtocolVersion: String) {
        try {
            if (Version(catalogProtocolVersion) > Version(SourceDiscoveryService.CLIENT_PROTOCOL_VERSION)) {
                throw ProtocolVersionException(
                    remoteVersion = catalogProtocolVersion,
                    clientVersion = SourceDiscoveryService.CLIENT_PROTOCOL_VERSION,
                )
            }
        } catch (e: ProtocolVersionException) {
            throw e
        } catch (_: Exception) {
            // Version parse failure — ignore
        }
    }

    // ── Task runner helper ─────────────────────────────────────────

    private suspend fun runTask(
        state: MutableStateFlow<StartupChecklistState>,
        taskId: String,
        critical: Boolean = true,
        block: suspend () -> Unit,
    ) {
        state.updateTask(taskId) { it.copy(status = TaskStatus.RUNNING) }
        val start = System.currentTimeMillis()
        try {
            block()
            val elapsed = System.currentTimeMillis() - start
            state.updateTask(taskId) { it.copy(status = TaskStatus.SUCCESS, durationMs = elapsed) }
            logger.info("Checklist", "[$taskId] completed in ${elapsed}ms")
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            val detail = e.toUserFriendlyString()
            val status = if (critical) TaskStatus.FAILED else TaskStatus.WARNING
            state.updateTask(taskId) { it.copy(status = status, durationMs = elapsed, errorDetail = detail) }
            logger.error("Checklist", "[$taskId] $status: $detail")
        }
    }

    private fun MutableStateFlow<StartupChecklistState>.updateTask(
        taskId: String,
        transform: (ChecklistTask) -> ChecklistTask,
    ) {
        update { state ->
            state.copy(tasks = state.tasks.map { if (it.id == taskId) transform(it) else it })
        }
    }

    private fun <T> MutableStateFlow<T>.update(transform: (T) -> T) {
        while (true) {
            val current = value
            val new = transform(current)
            if (compareAndSet(current, new)) return
        }
    }
}

/**
 * Thrown when the remote protocol version exceeds the client's supported version.
 * This is a hard error — the user must update the app.
 */
class ProtocolVersionException(
    val remoteVersion: String,
    val clientVersion: String,
) : RuntimeException(
    "服务端协议版本 $remoteVersion 高于客户端支持的 $clientVersion，请更新应用"
)
