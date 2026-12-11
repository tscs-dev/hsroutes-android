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
    /**
     * Runs the full checklist. Call from a ViewModel's coroutineScope.
     *
     * @param state The mutable state flow to update with live task progress.
     * @param skipPermissionPhase True if storage permission was already confirmed.
     */
    suspend fun run(state: MutableStateFlow<StartupChecklistState>, skipPermissionPhase: Boolean = false) {
        if (!skipPermissionPhase) {
            state.update { it.copy(phase = ChecklistPhase.PERMISSION) }
            return // ViewModel resumes after permission grant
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
            if (result.activeSource == null) {
                throw IllegalStateException("No source server found")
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
                        is CatalogRepository.SyncResult.Fresh ->
                            logger.info("Catalog", "Fresh catalog loaded (${result.response.packages.size} packages)")
                        is CatalogRepository.SyncResult.NotModified ->
                            logger.info("Catalog", "304 Not Modified — cache is current")
                        is CatalogRepository.SyncResult.Error ->
                            throw RuntimeException(result.message)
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
            val detail = "${e.javaClass.simpleName}: ${e.message}"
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
