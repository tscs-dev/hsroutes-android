package me.zincbox.tscs.domain.usecase

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.core.common.toUserFriendlyString
import me.zincbox.tscs.core.datastore.AppPreferencesDataSource
import me.zincbox.tscs.core.identity.DeviceIdentityManager
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.network.ClientMetadataInterceptor
import me.zincbox.tscs.core.storage.ExternalWorkspace
import me.zincbox.tscs.core.storage.GameEnvironmentDetector
import me.zincbox.tscs.core.storage.HmmsimInventoryManager
import me.zincbox.tscs.data.repository.CatalogRepository
import me.zincbox.tscs.data.repository.DetailRepository
import me.zincbox.tscs.data.repository.DownloadRepository
import me.zincbox.tscs.data.repository.SourceDiscoveryResult
import me.zincbox.tscs.data.repository.SourceDiscoveryService
import me.zincbox.tscs.data.repository.UgcRepository
import me.zincbox.tscs.di.CatalogHttpClient
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.ChecklistTask
import me.zincbox.tscs.domain.model.StartupChecklistState
import me.zincbox.tscs.domain.model.TASK_CATALOG
import me.zincbox.tscs.domain.model.TASK_IDENTITY
import me.zincbox.tscs.domain.model.TASK_LOCAL_SCAN
import me.zincbox.tscs.domain.model.TASK_PERMISSION
import me.zincbox.tscs.domain.model.TASK_SOURCE
import me.zincbox.tscs.domain.model.TASK_UGC_POP
import me.zincbox.tscs.domain.model.TaskStatus
import okhttp3.OkHttpClient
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
    private val detailRepository: DetailRepository,
    private val downloadRepository: DownloadRepository,
    private val ugcRepository: UgcRepository,
    private val interceptor: ClientMetadataInterceptor,
    private val prefs: AppPreferencesDataSource,
    @CatalogHttpClient private val httpClient: OkHttpClient,
) {
    private val log = AppLog.logger<RunStartupChecklistUseCase>()

    enum class NotificationPhaseResult { NEEDS_CHECK, GRANTED, SKIPPED }

    /** Stored discovery result for use after the update sheet is dismissed. */
    private var pendingDiscoveryResult: SourceDiscoveryResult? = null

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
        // Clear stale description HTML so a reload fetches fresh content
        detailRepository.clearCache()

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
            val zombieJob = async {
                try {
                    downloadRepository.reconcileZombieTasks()
                } catch (e: Exception) {
                    log.warn("Zombie task reconciliation failed", e)
                }
            }
            identityJob.await()
            scanJob.await()
            zombieJob.await()
        }

        if (state.value.tasks.any { it.id in setOf(TASK_IDENTITY, TASK_LOCAL_SCAN) && it.status == TaskStatus.FAILED }) {
            state.update { it.copy(phase = ChecklistPhase.FAILED) }
            return
        }

        // ── Phase 2: Source Discovery ──────────────────────────────
        state.update { it.copy(phase = ChecklistPhase.SOURCE_DISCOVERY) }

        var discoveryResult: SourceDiscoveryResult? = null
        runTask(state, TASK_SOURCE) {
            val result = sourceDiscovery.discoverSource(httpClient)
            catalogRepository.updateFromDiscovery(result)
            discoveryResult = result

            if (result.activeSource == null) {
                throw result.error
                    ?: IllegalStateException("No source server found")
            }
            val src = result.activeSource
            val ep = result.endpoints
            log.info(
                "Source: {} | UGC={} Telemetry={} Update={}",
                src.apiUrl,
                ep.ugcServer ?: "none",
                ep.telemetryServer ?: "none",
                ep.updateServer ?: "none",
            )
        }

        if (state.value.tasks.first { it.id == TASK_SOURCE }.status == TaskStatus.FAILED) {
            val hasSnapshot = catalogRepository.loadOfflineSnapshot(identityManager.currentUuid.value)
            state.update { it.copy(phase = ChecklistPhase.FAILED, hasOfflineSnapshot = hasSnapshot) }
            return
        }

        // ── Update check (before protocol error) ──────────────────
        val result = discoveryResult!!
        val updateInfo = result.updateV2

        if (updateInfo != null) {
            val nonDismissable = (updateInfo.matchedFloor?.nonDismissable == true)
                    || result.protocolTooNew
            pendingDiscoveryResult = result
            state.update {
                it.copy(
                    phase = ChecklistPhase.UPDATE_AVAILABLE,
                    pendingUpdate = updateInfo,
                    updateNonDismissable = nonDismissable,
                )
            }
            // Execution pauses here — the ViewModel will resume via onUpdateDismissed()
            return
        }

        // No update → check protocol as before
        if (result.protocolTooNew) {
            // Re-mark TASK_SOURCE as failed with the protocol error
            state.updateTask(TASK_SOURCE) {
                it.copy(
                    status = TaskStatus.FAILED,
                    errorDetail = ProtocolVersionException(
                        result.protocolVersion ?: "?",
                        SourceDiscoveryService.CLIENT_PROTOCOL_VERSION,
                    ).message,
                )
            }
            val hasSnapshot = catalogRepository.loadOfflineSnapshot(identityManager.currentUuid.value)
            state.update { it.copy(phase = ChecklistPhase.FAILED, hasOfflineSnapshot = hasSnapshot) }
            return
        }

        continueAfterSourceDiscovery(state)
    }

    /**
     * Resume the checklist after the user dismisses the update sheet.
     * Called by the ViewModel when the update is dismissable and the user taps "Cancel".
     */
    suspend fun resumeAfterUpdateDismissed(state: MutableStateFlow<StartupChecklistState>) {
        val result = pendingDiscoveryResult ?: return
        pendingDiscoveryResult = null

        // If protocol is still too new after dismissing update, fail
        if (result.protocolTooNew) {
            state.updateTask(TASK_SOURCE) {
                it.copy(
                    status = TaskStatus.FAILED,
                    errorDetail = ProtocolVersionException(
                        result.protocolVersion ?: "?",
                        SourceDiscoveryService.CLIENT_PROTOCOL_VERSION,
                    ).message,
                )
            }
            val hasSnapshot = catalogRepository.loadOfflineSnapshot(identityManager.currentUuid.value)
            state.update { it.copy(phase = ChecklistPhase.FAILED, hasOfflineSnapshot = hasSnapshot) }
            return
        }

        continueAfterSourceDiscovery(state)
    }

    private suspend fun continueAfterSourceDiscovery(state: MutableStateFlow<StartupChecklistState>) {
        // ── Phase 3: Remote Sync (supervisor, non-critical tasks can fail) ──
        state.update { it.copy(phase = ChecklistPhase.REMOTE_SYNC) }

        supervisorScope {
            val catalogJob = async {
                runTask(state, TASK_CATALOG, critical = true) {
                    val uuid = identityManager.currentUuid.value
                    when (val result = catalogRepository.syncCatalog()) {
                        is CatalogRepository.SyncResult.Fresh -> {
                            val devSpec = catalogRepository.resolveClientRules(result.response.clientRules, uuid)
                            catalogRepository.updateDevSpec(devSpec)
                            log.debug("Catalog loaded ({} packages)", result.response.packages.size)
                            checkCatalogProtocolVersion(result.response.protocolVersion)
                        }
                        is CatalogRepository.SyncResult.NotModified -> {
                            val cachedRules = result.cachedResponse?.clientRules ?: emptyList()
                            val devSpec = catalogRepository.resolveClientRules(cachedRules, uuid)
                            catalogRepository.updateDevSpec(devSpec)
                            log.debug("Catalog cache hit ({} packages)", result.cachedResponse?.packages?.size ?: 0)
                        }
                        is CatalogRepository.SyncResult.Error ->
                            throw RuntimeException(result.message, result.cause)
                    }
                }
            }
            val ugcJob = async {
                val ugcEnabled = try { prefs.useUgcSource.first() } catch (_: Exception) { true }
                if (ugcEnabled) {
                    runTask(state, TASK_UGC_POP, critical = false) {
                        val result = ugcRepository.fetchPopSequence()
                        val ranks = result.getOrThrow()
                        catalogRepository.updateUgcPopRanks(ranks)
                        log.info("UGC pop loaded: {} entries", ranks.size)
                    }
                } else {
                    catalogRepository.updateUgcPopRanks(emptyList())
                    state.updateTask(TASK_UGC_POP) {
                        it.copy(status = TaskStatus.SUCCESS, durationMs = 0)
                    }
                    log.debug("[{}] skipped (UGC disabled)", TASK_UGC_POP)
                }
            }
            catalogJob.await()
            ugcJob.await()
        }

        val catalogTask = state.value.tasks.first { it.id == TASK_CATALOG }
        if (catalogTask.status == TaskStatus.FAILED) {
            val hasSnapshot = catalogRepository.loadOfflineSnapshot(identityManager.currentUuid.value)
            state.update { it.copy(phase = ChecklistPhase.FAILED, hasOfflineSnapshot = hasSnapshot) }
        } else {
            state.update { it.copy(phase = ChecklistPhase.DONE, canProceed = true) }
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
            log.info("[{}] completed in {}ms", taskId, elapsed)
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            val detail = e.toUserFriendlyString()
            val status = if (critical) TaskStatus.FAILED else TaskStatus.WARNING
            state.updateTask(taskId) { it.copy(status = status, durationMs = elapsed, errorDetail = detail) }
            if (critical) {
                log.error("[{}] {}: {}", taskId, status, detail, e)
            } else {
                log.warn("[{}] {}: {}", taskId, status, detail, e)
            }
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
    "Server protocol version $remoteVersion exceeds client support ($clientVersion). Please update the app."
)
