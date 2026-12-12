package me.zincbox.tscs.domain.model

import androidx.annotation.StringRes
import me.zincbox.tscs.R

enum class TaskStatus { PENDING, RUNNING, SUCCESS, WARNING, FAILED }

enum class ChecklistPhase {
    NOT_STARTED,
    STORAGE_PERMISSION,
    NOTIFICATION_PERMISSION,
    LOCAL_INIT,
    SOURCE_DISCOVERY,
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
)

fun defaultTasks(): List<ChecklistTask> = listOf(
    ChecklistTask(id = TASK_NOTIFICATION, labelRes = R.string.task_notification),
    ChecklistTask(id = TASK_IDENTITY, labelRes = R.string.task_identity),
    ChecklistTask(id = TASK_LOCAL_SCAN, labelRes = R.string.task_local_scan),
    ChecklistTask(id = TASK_SOURCE, labelRes = R.string.task_source),
    ChecklistTask(id = TASK_CATALOG, labelRes = R.string.task_catalog),
    ChecklistTask(id = TASK_DEVSPEC, labelRes = R.string.task_devspec),
    ChecklistTask(id = TASK_UGC_POP, labelRes = R.string.task_ugc_pop),
)

const val TASK_NOTIFICATION = "notification"
const val TASK_IDENTITY = "identity"
const val TASK_LOCAL_SCAN = "local_scan"
const val TASK_SOURCE = "source"
const val TASK_CATALOG = "catalog"
const val TASK_DEVSPEC = "devspec"
const val TASK_UGC_POP = "ugc_pop"
