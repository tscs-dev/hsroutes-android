package me.zincbox.tscs.ui.splash

import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.ChecklistTask
import me.zincbox.tscs.domain.model.StartupChecklistState
import me.zincbox.tscs.domain.model.TASK_PERMISSION
import me.zincbox.tscs.domain.model.TaskStatus
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SplashChecklistScreen(
    onNavigateToMain: () -> Unit,
    viewModel: SplashChecklistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        viewModel.navigationEvent.collect { target ->
            when (target) {
                is NavigationTarget.Main -> onNavigateToMain()
            }
        }
    }

    // 当进入失败或需要权限阶段时，给一次轻触反馈提示用户注意
    LaunchedEffect(state.phase) {
        if (state.phase in setOf(ChecklistPhase.FAILED, ChecklistPhase.PERMISSION_STORAGE, ChecklistPhase.PERMISSION_NOTIFICATION)) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            viewModel.onPermissionGranted()
        }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            viewModel.onPermissionGranted()
        }
    }

    val activity = context as? android.app.Activity
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldShowRationale = Build.VERSION.SDK_INT >= 33 && activity != null && activity.shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS)
        viewModel.onNotificationPermissionResult(granted, shouldShowRationale)
    }

    val notificationSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            viewModel.onNotificationPermissionResult(granted, shouldShowRationale = false)
        }
    }

    val completedCount = remember(state.tasks) {
        state.tasks.count { it.status == TaskStatus.SUCCESS || it.status == TaskStatus.WARNING }
    }
    val totalCount = state.tasks.size.coerceAtLeast(1)
    val animatedProgress by animateFloatAsState(
        targetValue = completedCount.toFloat() / totalCount.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "checklist_progress",
    )

    val showSheet = state.phase == ChecklistPhase.PERMISSION_STORAGE
            || state.phase == ChecklistPhase.PERMISSION_NOTIFICATION
            || state.phase == ChecklistPhase.FAILED

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            AnimatedVisibility(
                visible = showSheet,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
            ) {
                SplashActionBottomSheet(
                    phase = state.phase,
                    hasOfflineSnapshot = state.hasOfflineSnapshot,
                    notificationDeniedPermanently = state.notificationDeniedPermanently,
                    onGrantPermission = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (Build.VERSION.SDK_INT >= 30) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                "package:${context.packageName}".toUri()
                            )
                            permissionLauncher.launch(intent)
                        } else {
                            legacyPermissionLauncher.launch(
                                arrayOf(
                                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                )
                            )
                        }
                    },
                    onGrantNotificationPermission = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenNotificationSettings = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        notificationSettingsLauncher.launch(intent)
                    },
                    onSkipNotificationPermission = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onSkipNotificationPermission()
                    },
                    onRetryFailed = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onRetryFailed()
                    },
                    onEnterOffline = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onEnterOffline()
                    },
                )
            }
        }
    ) { innerPadding ->
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                // Left pane: Hero (centered, slightly above center)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier.padding(bottom = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SplashHeroHeader()
                    }
                }
                // Right pane: Checklist
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .padding(end = 24.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Spacer(Modifier.height(16.dp))
                    ChecklistItems(state)
                    Spacer(Modifier.height(16.dp))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(20.dp))
                Spacer(Modifier.height(96.dp))
                SplashHeroHeader()
                Spacer(Modifier.height(28.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChecklistItems(state)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ChecklistItems(state: StartupChecklistState) {
    state.tasks.forEachIndexed { index, task ->
        val isFirst = index == 0
        val isLast = index == state.tasks.lastIndex
        val prevCompleted = index > 0 && state.tasks[index - 1].status in setOf(
            TaskStatus.SUCCESS, TaskStatus.WARNING
        )
        TaskStepperItem(
            task = task,
            isFirst = isFirst,
            isLast = isLast,
            isPrevCompleted = prevCompleted,
            phase = state.phase,
        )
    }
}

@Composable
private fun SplashHeroHeader(
    modifier: Modifier = Modifier
) {
    // 应用主标题
    Text(
        modifier = modifier,
        text = stringResource(R.string.app_title),
        style = MaterialTheme.typography.headlineMedium.copy(
            fontWeight = FontWeight.Bold,
        ),
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun TaskStepperItem(
    task: ChecklistTask,
    isFirst: Boolean,
    isLast: Boolean,
    isPrevCompleted: Boolean,
    phase: ChecklistPhase = ChecklistPhase.NOT_STARTED,
) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember(task.errorDetail) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000.milliseconds)
            copied = false
        }
    }

    val isRunning = task.status == TaskStatus.RUNNING
    val isFailed = task.status == TaskStatus.FAILED
    val isWarning = task.status == TaskStatus.WARNING
    val isPending = task.status == TaskStatus.PENDING

    // 活跃项/失败项提亮表面层级，已完成项沉淀下去
    val containerColor by animateColorAsState(
        targetValue = when {
            isFailed -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
            isRunning -> MaterialTheme.colorScheme.surfaceContainerHigh
            isWarning -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "item_container",
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isFailed -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            isRunning -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else -> Color.Transparent
        },
        label = "item_border",
    )

    val shape = RoundedCornerShape(10.dp)

    Surface(
        color = containerColor,
        shape = shape,
        border = if (borderColor != Color.Transparent) BorderStroke(1.dp, borderColor) else null,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isPending) 0.65f else 1f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(24.dp),
                ) {
                    TaskStatusBadge(status = task.status)
                }

                Spacer(Modifier.width(14.dp))

                // 任务标题：权限行在等待用户操作时显示引导文案
                val isPermissionAwaitingUser = task.id == TASK_PERMISSION
                        && isRunning
                        && phase in setOf(ChecklistPhase.PERMISSION_STORAGE, ChecklistPhase.PERMISSION_NOTIFICATION)
                val displayLabel = if (isPermissionAwaitingUser) {
                    stringResource(R.string.task_permission_awaiting_user)
                } else {
                    stringResource(task.labelRes)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = displayLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isRunning || isFailed) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isFailed)
                            MaterialTheme.colorScheme.error
                        else
                            MaterialTheme.colorScheme.onSurface,
                    )
                    if (isPermissionAwaitingUser) {
                        Spacer(Modifier.width(4.dp))
                        BouncingArrowDown(color = MaterialTheme.colorScheme.primary)
                    }
                }

                // 右侧耗时徽章（使用 tnum 等宽数字防止跳动）
                AnimatedVisibility(
                    visible = task.durationMs != null && task.status == TaskStatus.SUCCESS,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "${task.durationMs}ms",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // 可展开的终端风错误诊断块
            // 可展开的终端风错误诊断块（全宽）
            AnimatedVisibility(
                visible = task.errorDetail != null && task.status in setOf(TaskStatus.FAILED, TaskStatus.WARNING),
                enter = expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp), // 去掉了 start = 38.dp，与上方 Badge 左对齐
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        SelectionContainer(
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = task.errorDetail.orEmpty(),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = if (isFailed)
                                    MaterialTheme.colorScheme.error
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(task.errorDetail.orEmpty()))
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                copied = true
                            },
                            modifier = Modifier.padding(top = 2.dp, end = 2.dp),
                        ) {
                            AnimatedContent(
                                targetState = copied,
                                label = "copy_state",
                            ) { isCopied ->
                                if (isCopied) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = stringResource(R.string.cd_success),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = stringResource(R.string.splash_copy_error),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TaskStatusBadge(status: TaskStatus) {
    AnimatedContent(
        targetState = status,
        transitionSpec = {
            (fadeIn(tween(180))).togetherWith(fadeOut(tween(150)))
        },
        label = "status_badge",
    ) { current ->
        when (current) {
            TaskStatus.PENDING -> {
                // 空心等待环，避免用灰色 CheckCircle 造成语义混淆
                val ringColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(modifier = Modifier.size(16.dp)) {
                    drawCircle(
                        color = ringColor,
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                }
            }
            TaskStatus.RUNNING -> {
                LoadingIndicator(modifier = Modifier.size(22.dp))
            }
            TaskStatus.SUCCESS -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = stringResource(R.string.cd_success),
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            TaskStatus.WARNING -> {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = stringResource(R.string.cd_warning),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
            TaskStatus.FAILED -> {
                Icon(
                    Icons.Filled.Error,
                    contentDescription = stringResource(R.string.cd_error),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun SplashActionBottomSheet(
    phase: ChecklistPhase,
    hasOfflineSnapshot: Boolean,
    notificationDeniedPermanently: Boolean = false,
    onGrantPermission: () -> Unit,
    onGrantNotificationPermission: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onSkipNotificationPermission: () -> Unit = {},
    onRetryFailed: () -> Unit,
    onEnterOffline: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 20.dp, bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            when (phase) {
                ChecklistPhase.PERMISSION_STORAGE -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.splash_storage_desc),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onGrantPermission,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.splash_grant_storage),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
                ChecklistPhase.PERMISSION_NOTIFICATION -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.splash_notification_desc),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))

                        if (notificationDeniedPermanently) {
                            Button(
                                onClick = onOpenNotificationSettings,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.splash_open_notification_settings),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        } else {
                            Button(
                                onClick = onGrantNotificationPermission,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.splash_grant_notification),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onSkipNotificationPermission,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.splash_skip_notification),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                ChecklistPhase.FAILED -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = onRetryFailed,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.splash_retry_failed),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }

                        if (hasOfflineSnapshot) {
                            OutlinedButton(
                                onClick = onEnterOffline,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.splash_enter_offline),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun BouncingArrowDown(color: Color) {
    val infiniteTransition = rememberInfiniteTransition(label = "bounce")
    val offsetY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bounce_y",
    )
    Icon(
        Icons.Default.KeyboardArrowDown,
        contentDescription = null,
        modifier = Modifier
            .size(18.dp)
            .graphicsLayer { translationY = offsetY.dp.toPx() },
        tint = color,
    )
}

