package me.zincbox.tscs.ui.splash

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.data.dto.UpdateV2Info
import me.zincbox.tscs.domain.model.ChecklistPhase

private val SheetPhases = setOf(
    ChecklistPhase.PERMISSION_STORAGE,
    ChecklistPhase.PERMISSION_NOTIFICATION,
    ChecklistPhase.FAILED,
    ChecklistPhase.UPDATE_AVAILABLE,
)

@Composable
internal fun SplashActionBottomSheet(
    phase: ChecklistPhase,
    hasOfflineSnapshot: Boolean,
    notificationDeniedPermanently: Boolean = false,
    storageDeniedPermanently: Boolean = false,
    pendingUpdate: UpdateV2Info? = null,
    updateNonDismissable: Boolean = false,
    onGrantPermission: () -> Unit,
    onGrantNotificationPermission: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenStorageSettings: () -> Unit = {},
    onSkipNotificationPermission: () -> Unit = {},
    onRetryFailed: () -> Unit,
    onEnterOffline: () -> Unit,
    onUpdateDismissed: () -> Unit = {},
) {
    // 缓存最后一次有效 Sheet 状态，确保退出缩起动画期间内容不会提前变空白
    var activePhase by remember { mutableStateOf(phase) }
    if (phase in SheetPhases) {
        activePhase = phase
    }
    var cachedUpdate by remember { mutableStateOf(pendingUpdate) }
    if (pendingUpdate != null) {
        cachedUpdate = pendingUpdate
    }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 24.dp, bottom = 24.dp)
                .navigationBarsPadding()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                ),
        ) {
            AnimatedContent(
                targetState = activePhase,
                transitionSpec = {
                    fadeIn(tween(200, delayMillis = 60)).togetherWith(fadeOut(tween(120)))
                },
                label = "sheet_phase_content",
            ) { currentPhase ->
                when (currentPhase) {
                    ChecklistPhase.PERMISSION_STORAGE -> {
                        PermissionStorageContent(
                            deniedPermanently = storageDeniedPermanently,
                            onGrant = onGrantPermission,
                            onOpenSettings = onOpenStorageSettings,
                        )
                    }
                    ChecklistPhase.PERMISSION_NOTIFICATION -> {
                        PermissionNotificationContent(
                            deniedPermanently = notificationDeniedPermanently,
                            onGrant = onGrantNotificationPermission,
                            onOpenSettings = onOpenNotificationSettings,
                            onSkip = onSkipNotificationPermission,
                        )
                    }
                    ChecklistPhase.FAILED -> {
                        FailedContent(
                            hasOfflineSnapshot = hasOfflineSnapshot,
                            onRetry = onRetryFailed,
                            onEnterOffline = onEnterOffline,
                        )
                    }
                    ChecklistPhase.UPDATE_AVAILABLE -> {
                        val info = pendingUpdate ?: cachedUpdate
                        if (info != null) {
                            UpdateSheetContent(
                                updateInfo = info,
                                nonDismissable = updateNonDismissable,
                                onDismiss = onUpdateDismissed,
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun PermissionStorageContent(
    deniedPermanently: Boolean,
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.splash_permission_storage_desc),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        if (deniedPermanently) {
            Button(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.splash_btn_open_storage_settings),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        } else {
            Button(
                onClick = onGrant,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.splash_btn_grant_storage),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}

@Composable
private fun PermissionNotificationContent(
    deniedPermanently: Boolean,
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.splash_permission_notification_desc),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))

        if (deniedPermanently) {
            Button(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.splash_btn_open_notification_settings),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        } else {
            Button(
                onClick = onGrant,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.splash_btn_grant_notification),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }

        OutlinedButton(
            onClick = onSkip,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(
                text = stringResource(R.string.splash_btn_skip_notification),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun FailedContent(
    hasOfflineSnapshot: Boolean,
    onRetry: () -> Unit,
    onEnterOffline: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Button(
            onClick = onRetry,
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
                text = stringResource(R.string.splash_btn_retry_failed),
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
                    text = stringResource(R.string.splash_btn_enter_offline),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}