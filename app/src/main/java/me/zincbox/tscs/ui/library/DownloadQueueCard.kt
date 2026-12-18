package me.zincbox.tscs.ui.library

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.domain.model.DownloadTaskState
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.ExpandableErrorBand
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.TransferProgressBlock

@Composable
fun DownloadQueueCard(
    task: DownloadTaskState,
    preferEnglish: Boolean,
    onPackClick: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val dividerColor = colors.outlineVariant.copy(alpha = 0.6f)

    val isRunning = task.status == DownloadStatus.RUNNING
    val isPending = task.status == DownloadStatus.PENDING || task.status == DownloadStatus.QUEUED
    val isVerifying = task.status == DownloadStatus.VERIFYING
    val isPaused = task.status == DownloadStatus.PAUSED
    val isFailed = task.status == DownloadStatus.FAILED
    val isSpinning = isRunning || isPending || isVerifying

    val displayName = when {
        preferEnglish && task.titleEn.isNotBlank() -> task.titleEn
        task.titleLo.isNotBlank() -> task.titleLo
        else -> task.packId
    }

    val cardBorder = when {
        isFailed -> BorderStroke(1.5.dp, colors.error.copy(alpha = 0.65f))
        isSpinning -> BorderStroke(1.dp, colors.primary.copy(alpha = 0.7f))
        isPaused -> BorderStroke(1.dp, colors.outline)
        else -> CardDefaults.outlinedCardBorder()
    }

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        border = cardBorder,
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        ) {
            // ── Clickable Header (jumps to pack detail) ──────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onPackClick)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlatformBadge(
                    platform = task.platform,
                    status = if (isSpinning) BadgeStatus.DOWNLOADING else BadgeStatus.NOT_INSTALLED,
                    isEffective = isSpinning,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.library_cd_open_detail),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            HorizontalDivider(thickness = 1.dp, color = dividerColor)

            // ── Body: Progress Block or Expandable Error Band ────────────────
            if (isFailed) {
                ExpandableErrorBand(errorMessage = task.errorMessage)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    TransferProgressBlock(task = task)
                }
            }

            HorizontalDivider(thickness = 1.dp, color = dividerColor)

            // ── Footer Actions ───────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (task.status) {
                    DownloadStatus.RUNNING -> {
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.common_btn_cancel)) }
                        FilledTonalButton(onClick = onPause) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_btn_pause))
                        }
                    }

                    DownloadStatus.PAUSED -> {
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.common_btn_cancel)) }
                        FilledTonalButton(onClick = onResume) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_btn_resume))
                        }
                    }

                    DownloadStatus.PENDING, DownloadStatus.QUEUED -> {
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.common_btn_cancel)) }
                    }

                    DownloadStatus.VERIFYING -> {
                        TextButton(onClick = {}, enabled = false) { Text(stringResource(R.string.common_btn_cancel)) }
                    }

                    DownloadStatus.FAILED -> {
                        if (task.retryable) {
                            TextButton(onClick = onCancel) { Text(stringResource(R.string.common_btn_cancel)) }
                            Button(onClick = onRetry) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.common_btn_retry))
                            }
                        } else {
                            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.common_btn_dismiss)) }
                        }
                    }

                    else -> Unit
                }
            }
        }
    }
}
