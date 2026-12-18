package me.zincbox.tscs.ui.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.domain.model.DownloadTaskState
import kotlin.time.Duration.Companion.milliseconds

/**
 * Anti-jitter download progress block shared by PlatformActionCard and DownloadQueueCard.
 * Uses OpenType tabular numerals (`tnum`), split-anchor telemetry, and unified byte units.
 */
@Composable
fun TransferProgressBlock(
    task: DownloadTaskState,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isRunning = task.status == DownloadStatus.RUNNING
    val isPaused = task.status == DownloadStatus.PAUSED
    val hasDeterminateProgress = when {
        isPaused -> true // PAUSED always shows a determinate (gray) bar, even if totalBytes is 0
        isRunning -> task.totalBytes > 0L
        else -> false
    }

    val animatedProgress by animateFloatAsState(
        targetValue = task.progress.coerceIn(0f, 1f),
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "transferProgress",
    )

    val titleText = when (task.status) {
        DownloadStatus.PENDING, DownloadStatus.QUEUED -> stringResource(R.string.transfer_task_pending, task.targetVersion)
        DownloadStatus.VERIFYING -> stringResource(R.string.transfer_task_verifying, task.targetVersion)
        DownloadStatus.PAUSED -> stringResource(R.string.transfer_task_paused, task.targetVersion)
        else -> when (task.installMode) {
            InstallMode.UPDATE -> stringResource(R.string.transfer_task_updating, task.targetVersion)
            InstallMode.CHANGE_VERSION -> stringResource(R.string.transfer_task_changing_version, task.targetVersion)
            InstallMode.INSTALL -> stringResource(R.string.transfer_task_downloading, task.targetVersion)
        }
    }

    val leftTelemetry = when (task.status) {
        DownloadStatus.PENDING, DownloadStatus.QUEUED -> stringResource(R.string.transfer_task_pending_hint)
        DownloadStatus.VERIFYING -> stringResource(R.string.transfer_task_verifying_hint)
        else -> formatProgressBytes(task.downloadedBytes, task.totalBytes)
    }

    val rightTelemetry = when (task.status) {
        DownloadStatus.RUNNING -> formatSpeed(task.speedBytesPerSec)
        DownloadStatus.PAUSED -> stringResource(R.string.transfer_status_paused)
        else -> ""
    }

    val tabularSmall = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Row 1: Contextual status title (left) + Percentage (right)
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
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Full-width edge-to-edge expandable error band (no nested card borders).
 * Shared by PlatformActionCard and DownloadQueueCard.
 */
@Composable
fun ExpandableErrorBand(
    errorMessage: String?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500.milliseconds)
            copied = false
        }
    }

    val expandRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "errorExpandRotation",
    )

    Column(
        modifier = modifier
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
                text = stringResource(R.string.transfer_status_failed),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.error,
                modifier = Modifier.weight(1f),
            )
            if (!errorMessage.isNullOrBlank()) {
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        @Suppress("UsePropertyAccessSyntax")
                        clipboard.setPrimaryClip(ClipData.newPlainText("error", errorMessage))
                        copied = true
                    },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(
                            if (copied) R.string.common_cd_copied else R.string.common_cd_copy_error,
                        ),
                        tint = if (copied) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = stringResource(
                            if (expanded) R.string.common_cd_collapse else R.string.common_cd_expand,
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
