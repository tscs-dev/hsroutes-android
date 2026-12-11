package me.zincbox.tscs.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onShowSyncLog: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    // Update dialog
    state.updateInfo?.let { info ->
        AppUpdateDialog(
            info = info,
            preferEnglish = state.preferEnglish,
            onDismiss = viewModel::dismissUpdate,
        )
    }

    // Source server edit dialog
    var showSourceDialog by remember { mutableStateOf(false) }
    if (showSourceDialog) {
        SourceServerDialog(
            useIndexServer = state.useIndexServer,
            indexServers = state.indexServers,
            sourceServer = state.sourceServer,
            onUseIndexChanged = viewModel::setUseIndexServer,
            onIndexServersChanged = viewModel::setIndexServers,
            onSourceServerChanged = viewModel::setSourceServer,
            onDismiss = { showSourceDialog = false },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        // ── Section: 显示 ──────────────────────────────────────
        SectionHeader(stringResource(R.string.settings_section_display))

        SwitchItem(
            title = stringResource(R.string.settings_prefer_english),
            subtitle = stringResource(R.string.settings_prefer_english_desc),
            checked = state.preferEnglish,
            onCheckedChange = viewModel::setPreferEnglish,
        )
        SwitchItem(
            title = stringResource(R.string.settings_pop_sort),
            subtitle = stringResource(R.string.settings_pop_sort_desc),
            checked = state.popSort,
            onCheckedChange = viewModel::setPopSort,
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 游戏 ──────────────────────────────────────
        SectionHeader(stringResource(R.string.settings_section_game))

        // Target game mode dropdown
        var gameModeExpanded by remember { mutableStateOf(false) }
        val gameModeLabel = when (state.targetGameMode) {
            "FORCE_HMMSIM2" -> "Hmmsim 2"
            "FORCE_HMMSIM_LEGACY" -> "Hmmsim Legacy"
            else -> stringResource(R.string.settings_game_mode_auto)
        }
        ClickableItem(
            title = stringResource(R.string.settings_game_mode),
            subtitle = stringResource(R.string.settings_game_mode_desc, gameModeLabel, state.detectedGameLabel),
            onClick = { gameModeExpanded = true },
        ) {
            DropdownMenu(
                expanded = gameModeExpanded,
                onDismissRequest = { gameModeExpanded = false },
            ) {
                DropdownMenuItem(text = { Text(stringResource(R.string.settings_game_mode_auto)) }, onClick = {
                    viewModel.setTargetGameMode("AUTO"); gameModeExpanded = false
                })
                DropdownMenuItem(text = { Text("Hmmsim 2") }, onClick = {
                    viewModel.setTargetGameMode("FORCE_HMMSIM2"); gameModeExpanded = false
                })
                DropdownMenuItem(text = { Text("Hmmsim Legacy") }, onClick = {
                    viewModel.setTargetGameMode("FORCE_HMMSIM_LEGACY"); gameModeExpanded = false
                })
            }
        }

        SwitchItem(
            title = stringResource(R.string.settings_close_after_launch),
            checked = state.closeAfterLaunch,
            onCheckedChange = viewModel::setCloseAfterLaunch,
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 网络 ──────────────────────────────────────
        SectionHeader(stringResource(R.string.settings_section_network))

        SwitchItem(
            title = stringResource(R.string.settings_ugc_source),
            subtitle = stringResource(R.string.settings_ugc_source_desc),
            checked = state.useUgcSource,
            onCheckedChange = viewModel::setUseUgcSource,
        )
        ClickableItem(
            title = stringResource(R.string.settings_source_config),
            subtitle = if (state.useIndexServer) stringResource(R.string.settings_using_index) else stringResource(R.string.settings_using_direct),
            onClick = { showSourceDialog = true },
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 诊断与关于 ──────────────────────────────────
        SectionHeader(stringResource(R.string.settings_section_about))

        // Check update
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !state.isCheckingUpdate) { viewModel.checkForUpdate() }
                .padding(vertical = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_check_update), style = MaterialTheme.typography.bodyMedium)
                if (state.updateError != null) {
                    Text(
                        state.updateError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        stringResource(R.string.settings_version, state.appVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.isCheckingUpdate) {
                CircularProgressIndicator(Modifier.size(24.dp).padding(end = 8.dp))
            }
        }

        ClickableItem(
            title = stringResource(R.string.settings_diag_log),
            subtitle = stringResource(R.string.settings_diag_log_desc),
            onClick = onShowSyncLog,
        )

        // UUID
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_device_uuid), style = MaterialTheme.typography.bodyMedium)
                Text(
                    state.uuid.ifBlank { stringResource(R.string.settings_uuid_generating) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = {
                clipboardManager.setText(AnnotatedString(state.uuid))
                Toast.makeText(context, context.getString(R.string.toast_uuid_copied), Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.cd_copy_uuid))
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            stringResource(R.string.settings_license),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(32.dp))
    }
}

// ── Reusable settings items ───────────────────────────────────────

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun SwitchItem(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ClickableItem(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    trailingContent: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailingContent?.invoke()
    }
}

// ── Source server edit dialog ─────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceServerDialog(
    useIndexServer: Boolean,
    indexServers: String,
    sourceServer: String,
    onUseIndexChanged: (Boolean) -> Unit,
    onIndexServersChanged: (String) -> Unit,
    onSourceServerChanged: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var localUseIndex by remember { mutableStateOf(useIndexServer) }
    var localIndexServers by remember { mutableStateOf(indexServers) }
    var localSourceServer by remember { mutableStateOf(sourceServer) }

    val defaultIndex = me.zincbox.tscs.data.repository.SourceDiscoveryService.DEFAULT_INDEX_SERVERS
    val defaultDirect = me.zincbox.tscs.data.repository.SourceDiscoveryService.DEFAULT_SOURCE_SERVER

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                stringResource(R.string.settings_source_dialog_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(16.dp))

            // Mode toggle: SegmentedButton row
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = localUseIndex,
                    onClick = { localUseIndex = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) { Text(stringResource(R.string.settings_source_mode_index)) }
                SegmentedButton(
                    selected = !localUseIndex,
                    onClick = { localUseIndex = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) { Text(stringResource(R.string.settings_source_mode_direct)) }
            }

            Spacer(Modifier.height(16.dp))

            if (localUseIndex) {
                OutlinedTextField(
                    value = localIndexServers,
                    onValueChange = { localIndexServers = it },
                    label = { Text(stringResource(R.string.settings_index_servers_label)) },
                    placeholder = { Text(defaultIndex, maxLines = 1) },
                    supportingText = { Text(stringResource(R.string.settings_source_empty_default)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3,
                )
            } else {
                OutlinedTextField(
                    value = localSourceServer,
                    onValueChange = { localSourceServer = it },
                    label = { Text(stringResource(R.string.settings_direct_server_label)) },
                    placeholder = { Text(defaultDirect) },
                    supportingText = { Text(stringResource(R.string.settings_source_empty_default)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    onUseIndexChanged(localUseIndex)
                    if (localUseIndex) {
                        onIndexServersChanged(localIndexServers)
                    } else {
                        onSourceServerChanged(localSourceServer)
                    }
                    onDismiss()
                }) { Text(stringResource(R.string.btn_save)) }
            }
        }
    }
}
