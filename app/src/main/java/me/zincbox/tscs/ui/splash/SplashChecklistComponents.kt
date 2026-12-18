package me.zincbox.tscs.ui.splash

import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.ChecklistTask
import me.zincbox.tscs.domain.model.StartupChecklistState
import me.zincbox.tscs.domain.model.TASK_PERMISSION
import me.zincbox.tscs.domain.model.TaskStatus
import me.zincbox.tscs.ui.component.AppLauncherIcon
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun SplashHeroHeader(
    modifier: Modifier = Modifier,
    centered: Boolean = false,
) {
    if (centered) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppLauncherIcon(
                iconRes = R.mipmap.ic_launcher,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.Bottom,
        ) {
            AppLauncherIcon(
                iconRes = R.mipmap.ic_launcher,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Bottom,
                        trim = LineHeightStyle.Trim.LastLineBottom,
                    ),
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun ChecklistItems(state: StartupChecklistState) {
    state.tasks.forEachIndexed { index, task ->
        TaskStepperItem(
            task = task,
            index = index,
            isFirst = index == 0,
            isLast = index == state.tasks.lastIndex,
            phase = state.phase,
        )
    }
}

@Composable
private fun TaskStepperItem(
    task: ChecklistTask,
    index: Int,
    isFirst: Boolean,
    isLast: Boolean,
    phase: ChecklistPhase = ChecklistPhase.NOT_STARTED,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(task.errorDetail) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000.milliseconds)
            copied = false
        }
    }

    // ── 克制的错峰入场编排 ────────────────────────────────────────
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index * 35L).milliseconds)
        entered = true
    }

    val isRunning = task.status == TaskStatus.RUNNING
    val isFailed = task.status == TaskStatus.FAILED
    val isWarning = task.status == TaskStatus.WARNING
    val isPending = task.status == TaskStatus.PENDING
    val isFocused = isRunning || isFailed

    val entranceAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "item_entrance_alpha",
    )
    val entranceOffsetY by animateDpAsState(
        targetValue = if (entered) 0.dp else 10.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "item_entrance_offset",
    )
    val statusAlpha by animateFloatAsState(
        targetValue = if (isPending) 0.58f else 1f,
        animationSpec = tween(durationMillis = 200),
        label = "item_status_alpha",
    )

    // ── 分段胶囊几何与焦点项形变 ──────────────────────────────────
    val shapeSpring = spring<androidx.compose.ui.unit.Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    val topCorner by animateDpAsState(
        targetValue = 4.dp,
        animationSpec = shapeSpring,
        label = "item_top_corner",
    )
    val bottomCorner by animateDpAsState(
        targetValue = 4.dp,
        animationSpec = shapeSpring,
        label = "item_bottom_corner",
    )
    val topBreath by animateDpAsState(
        targetValue = if (isFocused && !isFirst) 4.dp else 0.dp,
        animationSpec = shapeSpring,
        label = "item_top_breath",
    )
    val bottomBreath by animateDpAsState(
        targetValue = if (isFocused && !isLast) 4.dp else 0.dp,
        animationSpec = shapeSpring,
        label = "item_bottom_breath",
    )

    // ── 纯浅色模式纸面层级：底色 96 → 静止 98 → 焦点纯白 100 + 弥散阴影 ─
    val containerColor by animateColorAsState(
        targetValue = when {
            isFocused -> MaterialTheme.colorScheme.surfaceContainerLowest
            isWarning -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.24f)
            else -> MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(durationMillis = 220),
        label = "item_container",
    )

    val elevation by animateDpAsState(
        targetValue = if (isFocused) 1.dp else 0.dp,
        animationSpec = tween(durationMillis = 220),
        label = "item_elevation",
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isFailed -> MaterialTheme.colorScheme.error.copy(alpha = 0.42f)
            isRunning -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 220),
        label = "item_border",
    )

    val shape = RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner,
    )

    Surface(
        color = containerColor,
        shape = shape,
        shadowElevation = elevation,
        border = if (borderColor != Color.Transparent) {
            BorderStroke(if (isFailed) 1.dp else 0.5.dp, borderColor)
        } else {
            null
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topBreath, bottom = bottomBreath)
            .graphicsLayer {
                alpha = entranceAlpha * statusAlpha
                translationY = entranceOffsetY.toPx()
            },
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(24.dp),
                ) {
                    TaskStatusBadge(status = task.status)
                }

                Spacer(Modifier.width(14.dp))

                val isPermissionAwaitingUser = task.id == TASK_PERMISSION &&
                        isRunning &&
                        phase in setOf(ChecklistPhase.PERMISSION_STORAGE, ChecklistPhase.PERMISSION_NOTIFICATION)

                val displayLabel = if (isPermissionAwaitingUser) {
                    stringResource(R.string.splash_task_permission_awaiting)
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
                            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isFailed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (isPermissionAwaitingUser) {
                        Spacer(Modifier.width(4.dp))
                        BouncingArrowDown(color = MaterialTheme.colorScheme.primary)
                    }
                }

                // 静默排版耗时数字，无厚重胶囊底框
                AnimatedVisibility(
                    visible = task.durationMs != null && task.status == TaskStatus.SUCCESS,
                    enter = fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 3 },
                    exit = fadeOut(tween(140)),
                ) {
                    Text(
                        text = "${task.durationMs}ms",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.padding(start = 8.dp),
                    )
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
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                                color = if (isFailed) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(task.errorDetail.orEmpty()))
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
                                        contentDescription = stringResource(R.string.splash_cd_success),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = stringResource(R.string.splash_cd_copy_error_log),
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
            (fadeIn(tween(150)) + scaleIn(
                initialScale = 0.62f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )).togetherWith(
                fadeOut(tween(110)) + scaleOut(targetScale = 0.80f)
            )
        },
        label = "status_badge",
    ) { current ->
        when (current) {
            TaskStatus.PENDING -> {
                val ringColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(modifier = Modifier.size(16.dp)) {
                    drawCircle(
                        color = ringColor,
                        style = Stroke(width = 1.6.dp.toPx()),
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
                        contentDescription = stringResource(R.string.splash_cd_success),
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            TaskStatus.WARNING -> {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = stringResource(R.string.splash_cd_warning),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
            TaskStatus.FAILED -> {
                Icon(
                    Icons.Filled.Error,
                    contentDescription = stringResource(R.string.splash_cd_error),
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