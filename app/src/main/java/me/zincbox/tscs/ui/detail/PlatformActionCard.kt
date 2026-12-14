package me.zincbox.tscs.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.PlatformBadge

@Composable
fun PlatformActionCard(
    platform: GamePlatform,
    state: DetailPlatformState,
    isEffective: Boolean,
    disallowSwitchTrain: Boolean,
    onDownload: () -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onCancel: () -> Unit,
    onVersionPicker: () -> Unit,
    onSwitchTrain: () -> Unit,
    modifier: Modifier = Modifier,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val platformName = when (platform) {
        GamePlatform.HMMSIM -> "Hmmsim 2"
        GamePlatform.HMMSIM_LEGACY -> "Hmmsim Legacy"
    }

    val task = state.downloadTask
    val isRunning = task?.status == DownloadStatus.RUNNING
    val isPending = task?.status == DownloadStatus.PENDING
    val isVerifying = task?.status == DownloadStatus.VERIFYING
    val isPaused = task?.status == DownloadStatus.PAUSED
    val isFailed = task?.status == DownloadStatus.FAILED
    val isSpinning = isRunning || isPending || isVerifying
    val isTaskVisible = isSpinning || isPaused

    val colors = MaterialTheme.colorScheme
    val dividerColor = colors.outlineVariant.copy(alpha = 0.6f)

    val cardBorder = when {
        isFailed -> BorderStroke(1.5.dp, colors.error.copy(alpha = 0.65f))
        isSpinning -> BorderStroke(1.5.dp, colors.primary)
        isPaused -> BorderStroke(1.5.dp, colors.outline)
        isEffective -> BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
        else -> CardDefaults.outlinedCardBorder()
    }

    // Note: PAUSED falls back to local status so PlatformBadge doesn't keep spinning.
    val badgeStatus = when {
        isSpinning -> BadgeStatus.DOWNLOADING
        state.hasUpdate -> BadgeStatus.HAS_UPDATE
        state.installedVersion != null -> BadgeStatus.INSTALLED_LATEST
        else -> BadgeStatus.NOT_INSTALLED
    }

    val showFooter = isTaskVisible || isFailed || state.installedVersion != null || state.latestFile != null

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        border = cardBorder,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        ) {
            // ── Header ───────────────────────────────────────────────────────
            CardHeader(
                platform = platform,
                platformName = platformName,
                badgeStatus = badgeStatus,
                isEffective = isEffective,
                versionCount = state.allFiles.size,
                historyEnabled = !isTaskVisible,
                onVersionPicker = onVersionPicker,
            )

            HorizontalDivider(thickness = 1.dp, color = dividerColor)

            // ── Content (Equal min-height for idle & active task states) ─────
            AnimatedContent(
                targetState = isTaskVisible,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "platformCardContent",
            ) { showingTask ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .heightIn(min = 56.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (showingTask && task != null) {
                        ActiveTaskContent(task = task)
                    } else {
                        IdleSpecContent(platform = platform, state = state)
                    }
                }
            }

            // ── Expandable Full-Width Error Band (Failed state only) ─────────
            if (isFailed && task != null) {
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
                FailedErrorBand(errorMessage = task.errorMessage)
            }

            // ── Footer (Actions) ─────────────────────────────────────────────
            if (showFooter) {
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
                CardFooter(
                    platform = platform,
                    state = state,
                    task = task,
                    disallowSwitchTrain = disallowSwitchTrain,
                    onDownload = onDownload,
                    onUpdate = onUpdate,
                    onUninstall = onUninstall,
                    onCancel = onCancel,
                    onSwitchTrain = onSwitchTrain,
                    onPause = onPause,
                    onResume = onResume,
                    onRetry = onRetry,
                )
            }
        }
    }
}

// ── Header ───────────────────────────────────────────────────────────────────

@Composable
private fun CardHeader(
    platform: GamePlatform,
    platformName: String,
    badgeStatus: BadgeStatus,
    isEffective: Boolean,
    versionCount: Int,
    historyEnabled: Boolean,
    onVersionPicker: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = if (versionCount > 1) 8.dp else 16.dp,
                top = 10.dp,
                bottom = 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlatformBadge(
            platform = platform,
            status = badgeStatus,
            isEffective = isEffective,
        )
        Spacer(Modifier.width(8.dp))

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = platformName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isEffective) {
                Spacer(Modifier.width(6.dp))
                CurrentGameBadge()
            }
        }

        if (versionCount > 1) {
            Spacer(Modifier.width(4.dp))
            TextButton(
                onClick = onVersionPicker,
                enabled = historyEnabled,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 32.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.btn_history_versions_compact, versionCount),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Compact static badge matching [PlatformBadge]'s exact height, radius, and typography.
 */
@Composable
private fun CurrentGameBadge() {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(6.dp)

    Box(
        modifier = Modifier
            .background(colors.secondaryContainer, shape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.chip_current_game),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = colors.onSecondaryContainer,
            maxLines = 1,
        )
    }
}

// ── Content: Idle Spec Columns (Plan A, Zero Middle-Dots) ────────────────────

@Composable
private fun IdleSpecContent(
    platform: GamePlatform,
    state: DetailPlatformState,
) {
    val colors = MaterialTheme.colorScheme
    val latestVersionStr = state.latestFile?.version?.takeIf { it.isNotBlank() }?.let { "v$it" } ?: "—"
    val latestSizeStr = state.latestFile?.size?.takeIf { it.isNotBlank() } ?: "—"

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                state.hasUpdate -> {
                    SpecColumn(
                        label = stringResource(R.string.detail_col_installed),
                        value = "v${state.installedVersion}",
                        valueColor = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    SpecColumn(
                        label = stringResource(R.string.detail_col_latest),
                        value = latestVersionStr,
                        valueColor = colors.tertiary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    SpecColumn(
                        label = stringResource(R.string.detail_col_size),
                        value = latestSizeStr,
                        valueColor = colors.onSurfaceVariant,
                        modifier = Modifier.weight(0.9f),
                    )
                }

                state.installedVersion != null -> {
                    SpecColumn(
                        label = stringResource(R.string.detail_col_status),
                        value = if (platform == GamePlatform.HMMSIM_LEGACY) {
                            stringResource(R.string.detail_status_downloaded)
                        } else {
                            stringResource(R.string.detail_status_latest)
                        },
                        valueColor = colors.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    SpecColumn(
                        label = stringResource(R.string.detail_col_current_version),
                        value = "v${state.installedVersion}",
                        valueColor = colors.onSurface,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    SpecColumn(
                        label = stringResource(R.string.detail_col_size),
                        value = latestSizeStr,
                        valueColor = colors.onSurfaceVariant,
                        modifier = Modifier.weight(0.9f),
                    )
                }

                else -> {
                    SpecColumn(
                        label = stringResource(R.string.detail_col_status),
                        value = stringResource(R.string.detail_not_installed),
                        valueColor = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    SpecColumn(
                        label = stringResource(R.string.detail_col_latest),
                        value = latestVersionStr,
                        valueColor = colors.onSurface,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    SpecColumn(
                        label = stringResource(R.string.detail_col_size),
                        value = latestSizeStr,
                        valueColor = colors.onSurfaceVariant,
                        modifier = Modifier.weight(0.9f),
                    )
                }
            }
        }

        if (platform == GamePlatform.HMMSIM_LEGACY && state.installedVersion != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = stringResource(R.string.detail_hl_import_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SpecColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = fontWeight,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ── Content: Active Task (Anti-Jitter Progress Telemetry) ────────────────────

@Composable
private fun ActiveTaskContent(task: DownloadTaskState) {
    val colors = MaterialTheme.colorScheme
    val isRunning = task.status == DownloadStatus.RUNNING
    val isPaused = task.status == DownloadStatus.PAUSED
    val isPending = task.status == DownloadStatus.PENDING
    val isVerifying = task.status == DownloadStatus.VERIFYING
    val hasDeterminateProgress = (isRunning || isPaused) && task.totalBytes > 0L

    val animatedProgress by animateFloatAsState(
        targetValue = task.progress.coerceIn(0f, 1f),
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "downloadProgress",
    )

    val titleText = when (task.status) {
        DownloadStatus.PENDING -> stringResource(R.string.detail_task_pending, task.targetVersion)
        DownloadStatus.VERIFYING -> stringResource(R.string.detail_task_verifying, task.targetVersion)
        DownloadStatus.PAUSED -> stringResource(R.string.detail_task_paused, task.targetVersion)
        else -> when (task.installMode) {
            InstallMode.UPDATE -> stringResource(R.string.detail_task_updating, task.targetVersion)
            InstallMode.CHANGE_VERSION -> stringResource(R.string.detail_task_changing_version, task.targetVersion)
            InstallMode.INSTALL -> stringResource(R.string.detail_task_downloading, task.targetVersion)
        }
    }

    val leftTelemetry = when (task.status) {
        DownloadStatus.PENDING -> stringResource(R.string.detail_task_pending_hint)
        DownloadStatus.VERIFYING -> stringResource(R.string.detail_task_verifying_hint)
        else -> formatProgressBytes(task.downloadedBytes, task.totalBytes)
    }

    val rightTelemetry = when (task.status) {
        DownloadStatus.RUNNING -> formatSpeed(task.speedBytesPerSec)
        DownloadStatus.PAUSED -> stringResource(R.string.download_status_paused)
        else -> ""
    }

    val tabularSmall = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Row 1: Task title (left) + Percentage (right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = if (isPaused) colors.onSurfaceVariant else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (hasDeterminateProgress) {
                Spacer(Modifier.width(12.dp))
                val percent = (task.progress.coerceIn(0f, 1f) * 100).toInt()
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = if (isPaused) colors.onSurfaceVariant else colors.primary,
                    maxLines = 1,
                )
            }
        }

        // Row 2: Progress indicator tightly grouped with telemetry
        val barColor = if (isPaused) colors.outline else colors.primary
        val trackColor = colors.surfaceContainerHighest
        if (hasDeterminateProgress) {
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = barColor,
                trackColor = trackColor,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = barColor,
                trackColor = trackColor,
                strokeCap = StrokeCap.Round,
            )
        }

        // Row 3: Split-anchor telemetry (left = bytes/hint, right = speed/paused)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = leftTelemetry,
                style = tabularSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
            if (rightTelemetry.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = rightTelemetry,
                    style = tabularSmall,
                    color = if (isPending || isVerifying) colors.onSurfaceVariant else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

// ── Expandable Full-Width Error Band ─────────────────────────────────────────

@Composable
private fun FailedErrorBand(errorMessage: String?) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    val expandRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "errorExpandRotation",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.errorContainer.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 4.dp,
                    top = 4.dp,
                    bottom = if (errorMessage.isNullOrBlank()) 4.dp else 0.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.download_status_failed),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.error,
                modifier = Modifier.weight(1f),
            )
            if (!errorMessage.isNullOrBlank()) {
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("error", errorMessage))
                        copied = true
                    },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(
                            if (copied) R.string.cd_copied else R.string.cd_copy_error,
                        ),
                        tint = if (copied) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = stringResource(
                            if (expanded) R.string.cd_collapse else R.string.cd_expand,
                        ),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(expandRotation),
                    )
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            val monoStyle = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                color = colors.onSurface,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!expanded) Modifier.clickable { expanded = true } else Modifier,
                    )
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            ) {
                if (expanded) {
                    SelectionContainer {
                        Text(
                            text = errorMessage,
                            style = monoStyle,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Text(
                        text = errorMessage,
                        style = monoStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// ── Footer (Action Hierarchy & Non-Wrapping Degradation) ─────────────────────

@Composable
private fun CardFooter(
    platform: GamePlatform,
    state: DetailPlatformState,
    task: DownloadTaskState?,
    disallowSwitchTrain: Boolean,
    onDownload: () -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onCancel: () -> Unit,
    onSwitchTrain: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val uninstallLabel = if (platform == GamePlatform.HMMSIM_LEGACY) {
        stringResource(R.string.btn_delete_file)
    } else {
        stringResource(R.string.btn_uninstall)
    }
    val uninstallCd = if (platform == GamePlatform.HMMSIM_LEGACY) {
        stringResource(R.string.cd_delete)
    } else {
        stringResource(R.string.cd_uninstall)
    }
    val showSwitchTrain = state.canSwitchTrain && !disallowSwitchTrain

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        when (task?.status) {
            DownloadStatus.RUNNING -> {
                RightAlignedActions {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                    FilledTonalButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_pause))
                    }
                }
            }

            DownloadStatus.PAUSED -> {
                RightAlignedActions {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                    FilledTonalButton(onClick = onResume) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_resume))
                    }
                }
            }

            DownloadStatus.PENDING -> {
                RightAlignedActions {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            }

            DownloadStatus.VERIFYING -> {
                RightAlignedActions {
                    TextButton(onClick = {}, enabled = false) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            }

            DownloadStatus.FAILED -> {
                RightAlignedActions {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                    Button(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_retry))
                    }
                }
            }

            else -> {
                when {
                    state.hasUpdate -> {
                        ResponsiveUpdatableFooter(
                            leftContent = {
                                Button(onClick = onUpdate) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowUpward,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.btn_update), maxLines = 1)
                                }
                            },
                            rightFullContent = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(
                                        onClick = onUninstall,
                                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                                    ) {
                                        Text(uninstallLabel, maxLines = 1)
                                    }
                                    if (showSwitchTrain) {
                                        FilledTonalButton(onClick = onSwitchTrain) {
                                            Icon(
                                                imageVector = Icons.Default.SwapHoriz,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.btn_switch_train), maxLines = 1)
                                        }
                                    }
                                }
                            },
                            rightTier1Content = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(
                                        onClick = onUninstall,
                                        colors = IconButtonDefaults.iconButtonColors(contentColor = colors.error),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = uninstallCd,
                                        )
                                    }
                                    if (showSwitchTrain) {
                                        FilledTonalButton(onClick = onSwitchTrain) {
                                            Icon(
                                                imageVector = Icons.Default.SwapHoriz,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.btn_switch_train), maxLines = 1)
                                        }
                                    }
                                }
                            },
                            rightTier2Content = if (showSwitchTrain) {
                                {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        IconButton(
                                            onClick = onUninstall,
                                            colors = IconButtonDefaults.iconButtonColors(contentColor = colors.error),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = uninstallCd,
                                            )
                                        }
                                        FilledTonalIconButton(onClick = onSwitchTrain) {
                                            Icon(
                                                imageVector = Icons.Default.SwapHoriz,
                                                contentDescription = stringResource(R.string.btn_switch_train),
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }

                    state.installedVersion != null -> {
                        RightAlignedActions {
                            TextButton(
                                onClick = onUninstall,
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                            ) {
                                Text(uninstallLabel, maxLines = 1)
                            }
                            if (showSwitchTrain) {
                                FilledTonalButton(onClick = onSwitchTrain) {
                                    Icon(
                                        imageVector = Icons.Default.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.btn_switch_train), maxLines = 1)
                                }
                            }
                        }
                    }

                    state.latestFile != null -> {
                        RightAlignedActions {
                            Button(onClick = onDownload) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_download_short), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RightAlignedActions(
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

/**
 * Keeps [leftContent] flush-start and right actions flush-end on a single non-wrapping line.
 * Gracefully degrades right actions to icon buttons (tier 1 -> tier 2) when horizontal space is tight.
 */
@Composable
private fun ResponsiveUpdatableFooter(
    leftContent: @Composable () -> Unit,
    rightFullContent: @Composable () -> Unit,
    rightTier1Content: @Composable () -> Unit,
    rightTier2Content: (@Composable () -> Unit)?,
) {
    SubcomposeLayout(modifier = Modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val minGapPx = 8.dp.roundToPx()

        val leftPlaceable = subcompose("left", leftContent).first().measure(loose)
        val maxRightWidth = (constraints.maxWidth - leftPlaceable.width - minGapPx).coerceAtLeast(0)

        val fullRight = subcompose("rightFull", rightFullContent).first().measure(loose)
        val chosenRight = if (fullRight.width <= maxRightWidth) {
            fullRight
        } else {
            val tier1 = subcompose("rightTier1", rightTier1Content).first().measure(loose)
            if (tier1.width <= maxRightWidth || rightTier2Content == null) {
                tier1
            } else {
                subcompose("rightTier2", rightTier2Content).first().measure(loose)
            }
        }

        val height = maxOf(leftPlaceable.height, chosenRight.height)
        layout(constraints.maxWidth, height) {
            leftPlaceable.placeRelative(
                x = 0,
                y = (height - leftPlaceable.height) / 2,
            )
            chosenRight.placeRelative(
                x = (constraints.maxWidth - chosenRight.width).coerceAtLeast(leftPlaceable.width + minGapPx),
                y = (height - chosenRight.height) / 2,
            )
        }
    }
}

// ── Formatting Helpers ───────────────────────────────────────────────────────

private fun formatSpeed(bps: Long): String = when {
    bps >= 1_048_576 -> "%.1f MB/s".format(bps / 1_048_576.0)
    bps >= 1024 -> "%.0f KB/s".format(bps / 1024.0)
    else -> "$bps B/s"
}

/**
 * Aligns both downloaded and total byte counts to the same unit to prevent
 * width jumps (e.g. "0.8 / 45.2 MB" instead of "820.0 KB / 45.2 MB").
 */
private fun formatProgressBytes(downloaded: Long, total: Long): String {
    if (total <= 0L) return formatBytes(downloaded)
    return when {
        total >= 1024L * 1024 * 1024 -> {
            val unit = 1024.0 * 1024 * 1024
            "%.2f / %.2f GB".format(downloaded / unit, total / unit)
        }
        total >= 1024L * 1024 -> {
            val unit = 1024.0 * 1024
            "%.1f / %.1f MB".format(downloaded / unit, total / unit)
        }
        total >= 1024L -> {
            val unit = 1024.0
            "%.1f / %.1f KB".format(downloaded / unit, total / unit)
        }
        else -> "$downloaded / $total B"
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}