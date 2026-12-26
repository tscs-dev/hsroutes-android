package me.zincbox.tscs.domain.model

import androidx.annotation.StringRes
import me.zincbox.tscs.R
import me.zincbox.tscs.data.dto.UpdateV2Info

enum class TaskStatus { PENDING, RUNNING, SUCCESS, WARNING, FAILED }

enum class ChecklistPhase {
    NOT_STARTED,
    PERMISSION_NOTIFICATION,
    PERMISSION_STORAGE,
    LOCAL_INIT,
    SOURCE_DISCOVERY,
    /** An app update is available; the update sheet is shown before proceeding. */
    UPDATE_AVAILABLE,
    REMOTE_SYNC,
    DONE,
    FAILED,
}

data class ChecklistTask(
    val id: String,
    @StringRes val labelRes: Int,
    val status: TaskStatus = TaskStatus.PENDING,
    val durationMs: Long? = null,
    val errorDetail: String? = null,
)

data class StartupChecklistState(
    val tasks: List<ChecklistTask> = defaultTasks(),
    val phase: ChecklistPhase = ChecklistPhase.NOT_STARTED,
    val canProceed: Boolean = false,
    val hasOfflineSnapshot: Boolean = false,
    val notificationDeniedPermanently: Boolean = false,
    val storageDeniedPermanently: Boolean = false,
    /** Non-null when [phase] == [ChecklistPhase.UPDATE_AVAILABLE]. */
    val pendingUpdate: UpdateV2Info? = null,
    /** True when the update sheet must not be dismissed. */
    val updateNonDismissable: Boolean = false,
)

fun defaultTasks(): List<ChecklistTask> = listOf(
    ChecklistTask(id = TASK_PERMISSION, labelRes = R.string.splash_task_permission),
    ChecklistTask(id = TASK_IDENTITY, labelRes = R.string.splash_task_identity),
    ChecklistTask(id = TASK_LOCAL_SCAN, labelRes = R.string.splash_task_local_scan),
    ChecklistTask(id = TASK_SOURCE, labelRes = R.string.splash_task_source),
    ChecklistTask(id = TASK_CATALOG, labelRes = R.string.splash_task_catalog),
    ChecklistTask(id = TASK_UGC_POP, labelRes = R.string.splash_task_ugc_popularity),
)

const val TASK_PERMISSION = "permission"
const val TASK_IDENTITY = "identity"
const val TASK_LOCAL_SCAN = "local_scan"
const val TASK_SOURCE = "source"
const val TASK_CATALOG = "catalog"
const val TASK_UGC_POP = "ugc_pop"
