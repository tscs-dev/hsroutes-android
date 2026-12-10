package me.zincbox.tscs.domain.model

enum class TaskStatus { PENDING, RUNNING, SUCCESS, WARNING, FAILED }

enum class ChecklistPhase {
    NOT_STARTED,
    PERMISSION,
    LOCAL_INIT,
    SOURCE_DISCOVERY,
    REMOTE_SYNC,
    DONE,
    FAILED,
}

data class ChecklistTask(
    val id: String,
    val label: String,
    val status: TaskStatus = TaskStatus.PENDING,
    val durationMs: Long? = null,
    val errorDetail: String? = null,
)

data class StartupChecklistState(
    val tasks: List<ChecklistTask> = defaultTasks(),
    val phase: ChecklistPhase = ChecklistPhase.NOT_STARTED,
    val canProceed: Boolean = false,
    val hasOfflineSnapshot: Boolean = false,
)

fun defaultTasks(): List<ChecklistTask> = listOf(
    ChecklistTask(id = TASK_IDENTITY, label = "设备身份 & 游戏环境"),
    ChecklistTask(id = TASK_LOCAL_SCAN, label = "本地线路包扫描"),
    ChecklistTask(id = TASK_SOURCE, label = "数据源发现"),
    ChecklistTask(id = TASK_CATALOG, label = "线路目录同步"),
    ChecklistTask(id = TASK_DEVSPEC, label = "设备状态检查"),
    ChecklistTask(id = TASK_UGC_POP, label = "热度数据"),
)

const val TASK_IDENTITY = "identity"
const val TASK_LOCAL_SCAN = "local_scan"
const val TASK_SOURCE = "source"
const val TASK_CATALOG = "catalog"
const val TASK_DEVSPEC = "devspec"
const val TASK_UGC_POP = "ugc_pop"
