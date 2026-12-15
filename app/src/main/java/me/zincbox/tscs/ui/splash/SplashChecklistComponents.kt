package me.zincbox.tscs.ui.splash

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.ChecklistTask
import me.zincbox.tscs.domain.model.StartupChecklistState
import me.zincbox.tscs.domain.model.TASK_PERMISSION
import me.zincbox.tscs.domain.model.TaskStatus
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun SplashHeroHeader(
    modifier: Modifier = Modifier,
) {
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
internal fun ChecklistItems(state: StartupChecklistState) {
    state.tasks.forEachIndexed { index, task ->
        val prevCompleted = index > 0 && state.tasks[index - 1].status in setOf(
            TaskStatus.SUCCESS, TaskStatus.WARNING
        )
        TaskStepperItem(
            task = task,
            isFirst = index == 0,
            isLast = index == state.tasks.lastIndex,
            isPrevCompleted = prevCompleted,
            phase = state.phase,
        )
    }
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
                        .padding(top = 10.dp),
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
internal fun BouncingArrowDown(color: Color) {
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
