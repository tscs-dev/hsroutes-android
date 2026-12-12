package me.zincbox.tscs.ui.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onShowSyncLog: () -> Unit,
    onRequestFullReload: () -> Unit = {},
    onNavigateToCacheManagement: () -> Unit = {},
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

        SwitchListItem(
            title = stringResource(R.string.settings_prefer_english),
            subtitle = stringResource(R.string.settings_prefer_english_desc),
            checked = state.preferEnglish,
            onCheckedChange = viewModel::setPreferEnglish,
            leadingIcon = Icons.Default.Translate,
        )
        SwitchListItem(
            title = stringResource(R.string.settings_pop_sort),
            checked = state.popSort,
            onCheckedChange = viewModel::setPopSort,
            leadingIcon = Icons.AutoMirrored.Filled.TrendingUp,
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 网络 ──────────────────────────────────────
        SectionHeader(stringResource(R.string.settings_section_network_storage))

        ListItem(
            leadingContent = settingsLeadingContent(Icons.Default.Refresh),
            supportingContent = { Text(stringResource(R.string.settings_refresh_data_desc)) },
            modifier = Modifier.clickable(onClick = onRequestFullReload),
        ) { Text(stringResource(R.string.settings_refresh_data)) }

        ListItem(
            leadingContent = settingsLeadingContent(Icons.Default.Storage),
            supportingContent = { Text(stringResource(R.string.settings_cache_management_desc)) },
            modifier = Modifier.clickable(onClick = onNavigateToCacheManagement),
        ) { Text(stringResource(R.string.settings_cache_management)) }

        SwitchListItem(
            title = stringResource(R.string.settings_ugc_source),
            checked = state.useUgcSource,
            onCheckedChange = viewModel::setUseUgcSource,
        )
        ListItem(
            leadingContent = settingsLeadingContent(null),
            modifier = Modifier.clickable { showSourceDialog = true },
        ) { Text(stringResource(R.string.settings_source_config)) }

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
        Box {
            ListItem(
                leadingContent = settingsLeadingContent(null),
                supportingContent = { Text(stringResource(R.string.settings_game_mode_desc, gameModeLabel, state.detectedGameLabel)) },
                modifier = Modifier.clickable { gameModeExpanded = true },
            ) { Text(stringResource(R.string.settings_game_mode)) }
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

        SwitchListItem(
            title = stringResource(R.string.settings_close_after_launch),
            subtitle = stringResource(R.string.settings_close_after_launch_desc),
            checked = state.closeAfterLaunch,
            onCheckedChange = viewModel::setCloseAfterLaunch,
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 诊断与关于 ──────────────────────────────────
        SectionHeader(stringResource(R.string.settings_section_about))

        // Check update
        ListItem(
            leadingContent = settingsLeadingContent(Icons.Default.SystemUpdate),
            supportingContent = {
                Text(
                    state.updateError
                        ?: stringResource(R.string.settings_version, state.appVersion),
                )
            },
            trailingContent = if (state.isCheckingUpdate) {
                { CircularProgressIndicator(Modifier.size(24.dp)) }
            } else null,
            modifier = Modifier.clickable(enabled = !state.isCheckingUpdate) { viewModel.checkForUpdate() },
        ) { Text(stringResource(R.string.settings_check_update)) }

        ListItem(
            leadingContent = settingsLeadingContent(null),
            supportingContent = { Text(stringResource(R.string.settings_diag_log_desc)) },
            modifier = Modifier.clickable(onClick = onShowSyncLog),
        ) { Text(stringResource(R.string.settings_diag_log)) }

        // UUID
        var copied by remember { mutableStateOf(false) }
        LaunchedEffect(copied) {
            if (copied) {
                delay(2000L.milliseconds)
                copied = false
            }
        }
        ListItem(
            leadingContent = settingsLeadingContent(null),
            supportingContent = {
                val isReady = state.uuid.isNotBlank()
                val displayText = remember(state.uuid) {
                    when {
                        !isReady -> null
                        state.uuid.length > 15 -> "${state.uuid.take(8)}…${state.uuid.takeLast(6)}"
                        else -> state.uuid
                    }
                }

                Text(
                    text = displayText ?: stringResource(R.string.settings_uuid_generating),
                    fontFamily = if (isReady) FontFamily.Monospace else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                IconButton(
                    enabled = state.uuid.isNotBlank(),
                    onClick = {
                        clipboardManager.setText(AnnotatedString(state.uuid))
                        copied = true
                    },
                ) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.8f, animationSpec = tween(150)))
                                .togetherWith(
                                    fadeOut(tween(150)) + scaleOut(targetScale = 0.8f, animationSpec = tween(150)),
                                )
                        },
                        label = "copy_uuid_feedback",
                    ) { isCopied ->
                        if (isCopied) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = stringResource(R.string.toast_uuid_copied),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_uuid),
                            )
                        }
                    }
                }
            },
        ) { Text(stringResource(R.string.settings_device_uuid)) }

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
private fun SwitchListItem(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leadingIcon: ImageVector? = null,
) {
    ListItem(
        leadingContent = settingsLeadingContent(leadingIcon),
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else null,
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
        modifier = Modifier.clickable { onCheckedChange(!checked) },
    ) { Text(title) }
}

@Composable
private fun settingsLeadingContent(icon: ImageVector?): @Composable (() -> Unit)? {
    return {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        } else {
            Spacer(Modifier.size(24.dp))
        }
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
