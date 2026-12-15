package me.zincbox.tscs.ui.splash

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.data.dto.UpdateV2Info
import me.zincbox.tscs.domain.model.ChecklistPhase

@Composable
internal fun SplashActionBottomSheet(
    phase: ChecklistPhase,
    hasOfflineSnapshot: Boolean,
    notificationDeniedPermanently: Boolean = false,
    pendingUpdate: UpdateV2Info? = null,
    updateNonDismissable: Boolean = false,
    onGrantPermission: () -> Unit,
    onGrantNotificationPermission: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onSkipNotificationPermission: () -> Unit = {},
    onRetryFailed: () -> Unit,
    onEnterOffline: () -> Unit,
    onUpdateDismissed: () -> Unit = {},
) {
    when (phase) {
        ChecklistPhase.UPDATE_AVAILABLE -> {
            if (pendingUpdate != null) {
                UpdateSheetContent(
                    updateInfo = pendingUpdate,
                    nonDismissable = updateNonDismissable,
                    onDismiss = onUpdateDismissed,
                )
            }
        }
        else -> {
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
                            PermissionStorageContent(onGrantPermission)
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
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStorageContent(onGrant: () -> Unit) {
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
            onClick = onGrant,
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
            text = stringResource(R.string.splash_notification_desc),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        if (deniedPermanently) {
            Button(
                onClick = onOpenSettings,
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
                onClick = onGrant,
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
            onClick = onSkip,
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
