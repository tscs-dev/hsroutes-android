package me.zincbox.tscs.ui.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.ExpandableErrorBand
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.TransferProgressBlock

@Composable
fun PlatformActionCard(
    platform: GamePlatform,
    state: DetailPlatformState,
    isEffective: Boolean,
    disallowSwitchTrain: Boolean,
    detectedPlatform: GamePlatform?,
    isBatteryRestricted: Boolean,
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
    val isPending = task?.status == DownloadStatus.PENDING || task?.status == DownloadStatus.QUEUED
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
                        TransferProgressBlock(task = task)
                    } else {
                        IdleSpecContent(platform = platform, state = state)
                    }
                }
            }

            // ── Expandable Full-Width Error Band (Failed state only) ─────────
            if (isFailed && task != null) {
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
                ExpandableErrorBand(errorMessage = task.errorMessage)
            }

            // ── Footer (Actions) ─────────────────────────────────────────────
            // ── Hints (above action buttons) ────────────────────────────────
            val showPlatformMismatch = detectedPlatform != null && detectedPlatform != platform
            val showBatteryHint = (isSpinning || isPaused) && isBatteryRestricted
            val showHlImportHint = platform == GamePlatform.HMMSIM_LEGACY && state.installedVersion != null
            val showHints = showPlatformMismatch || showBatteryHint || showHlImportHint

            if (showHints || showFooter) {
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
            }

            if (showHints) {
                FooterHints(
                    platform = platform,
                    detectedPlatform = detectedPlatform,
                    showPlatformMismatch = showPlatformMismatch,
                    showBatteryHint = showBatteryHint,
                    showHlImportHint = showHlImportHint,
                    isIdle = !isSpinning && !isPaused && !isFailed && state.installedVersion == null && task == null,
                )
            }

            if (showFooter) {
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
                    text = stringResource(R.string.detail_btn_history_versions, versionCount),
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
            text = stringResource(R.string.detail_chip_current_game),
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
                        value = stringResource(R.string.common_status_not_installed),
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

        // HL import hint moved to FooterHints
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
        stringResource(R.string.detail_btn_delete_file)
    } else {
        stringResource(R.string.detail_btn_uninstall)
    }
    val uninstallCd = if (platform == GamePlatform.HMMSIM_LEGACY) {
        stringResource(R.string.common_cd_delete)
    } else {
        stringResource(R.string.common_cd_uninstall)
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
                        Text(stringResource(R.string.common_btn_cancel))
                    }
                    FilledTonalButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.common_btn_pause))
                    }
                }
            }

            DownloadStatus.PAUSED -> {
                RightAlignedActions {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.common_btn_cancel))
                    }
                    FilledTonalButton(onClick = onResume) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.common_btn_resume))
                    }
                }
            }

            DownloadStatus.PENDING, DownloadStatus.QUEUED -> {
                RightAlignedActions {
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.common_btn_cancel))
                    }
                }
            }

            DownloadStatus.VERIFYING -> {
                RightAlignedActions {
                    TextButton(onClick = {}, enabled = false) {
                        Text(stringResource(R.string.common_btn_cancel))
                    }
                }
            }

            DownloadStatus.FAILED -> {
                RightAlignedActions {
                    if (task.retryable) {
                        TextButton(onClick = onCancel) {
                            Text(stringResource(R.string.common_btn_cancel))
                        }
                        Button(onClick = onRetry) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_btn_retry))
                        }
                    } else {
                        OutlinedButton(onClick = onCancel) {
                            Text(stringResource(R.string.common_btn_dismiss))
                        }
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
                                    Text(stringResource(R.string.detail_btn_update), maxLines = 1)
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
                                            Text(stringResource(R.string.detail_btn_switch_train), maxLines = 1)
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
                                            Text(stringResource(R.string.detail_btn_switch_train), maxLines = 1)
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
                                                contentDescription = stringResource(R.string.detail_btn_switch_train),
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
                                    Text(stringResource(R.string.detail_btn_switch_train), maxLines = 1)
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
                                Text(stringResource(R.string.common_btn_download), maxLines = 1)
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

// ── Footer Hints ─────────────────────────────────────────────────────────

@Composable
private fun FooterHints(
    platform: GamePlatform,
    detectedPlatform: GamePlatform?,
    showPlatformMismatch: Boolean,
    showBatteryHint: Boolean,
    showHlImportHint: Boolean,
    isIdle: Boolean,
) {
    val colors = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showPlatformMismatch && detectedPlatform != null) {
            val (bg, fg) = if (isIdle) {
                colors.surfaceVariant to colors.onSurfaceVariant
            } else {
                colors.secondaryContainer to colors.onSecondaryContainer
            }
            val thisPlatformName = when (platform) {
                GamePlatform.HMMSIM -> "Hmmsim 2"
                GamePlatform.HMMSIM_LEGACY -> "Hmmsim Legacy"
            }
            val detectedName = when (detectedPlatform) {
                GamePlatform.HMMSIM -> "Hmmsim 2"
                GamePlatform.HMMSIM_LEGACY -> "Hmmsim Legacy"
            }
            HintBand(
                text = stringResource(R.string.detail_hint_platform_mismatch, thisPlatformName, detectedName),
                backgroundColor = bg,
                contentColor = fg,
                icon = Icons.Outlined.Info,
            )
        }

        if (showBatteryHint) {
            HintBand(
                text = stringResource(R.string.detail_hint_battery_restricted),
                backgroundColor = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
                icon = Icons.Outlined.Info,
            )
        }

        if (showHlImportHint) {
            HintBand(
                text = stringResource(R.string.detail_hint_hmmsim_legacy_import),
                backgroundColor = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
                icon = Icons.Outlined.Info,
            )
        }
    }
}

@Composable
private fun HintBand(
    text: String,
    backgroundColor: Color,
    contentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = contentColor,
        )
    }
}
