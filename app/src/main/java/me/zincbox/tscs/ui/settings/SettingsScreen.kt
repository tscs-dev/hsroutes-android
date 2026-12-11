package me.zincbox.tscs.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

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
        SectionHeader("显示")

        SwitchItem(
            title = "优先显示英文名称",
            subtitle = "线路包名、原作者名将优先使用英文",
            checked = state.preferEnglish,
            onCheckedChange = viewModel::setPreferEnglish,
        )
        SwitchItem(
            title = "默认按热度排序",
            subtitle = "探索页默认排序方式",
            checked = state.popSort,
            onCheckedChange = viewModel::setPopSort,
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 游戏 ──────────────────────────────────────
        SectionHeader("游戏")

        // Target game mode dropdown
        var gameModeExpanded by remember { mutableStateOf(false) }
        val gameModeLabel = when (state.targetGameMode) {
            "FORCE_HMMSIM2" -> "Hmmsim 2"
            "FORCE_HMMSIM_LEGACY" -> "Hmmsim Legacy"
            else -> "自动检测"
        }
        ClickableItem(
            title = "目标游戏模式",
            subtitle = "$gameModeLabel（检测到: ${state.detectedGameLabel}）",
            onClick = { gameModeExpanded = true },
        ) {
            DropdownMenu(
                expanded = gameModeExpanded,
                onDismissRequest = { gameModeExpanded = false },
            ) {
                DropdownMenuItem(text = { Text("自动检测") }, onClick = {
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
            title = "启动游戏后关闭客户端",
            checked = state.closeAfterLaunch,
            onCheckedChange = viewModel::setCloseAfterLaunch,
        )

        ClickableItem(
            title = "Hmmsim 2 目录",
            subtitle = state.customHmmDir,
            onClick = {
                Toast.makeText(context, "长按可编辑自定义路径", Toast.LENGTH_SHORT).show()
            },
        )
        Text(
            "Hmmsim Legacy 下载目录: /storage/emulated/0/HSRoutesDownload (只读)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 网络 ──────────────────────────────────────
        SectionHeader("网络")

        SwitchItem(
            title = "启用评论与热度统计",
            subtitle = "关闭后不显示 UGC 数据",
            checked = state.useUgcSource,
            onCheckedChange = viewModel::setUseUgcSource,
        )
        SwitchItem(
            title = "启用多源选择页",
            subtitle = "下载时是否展示源选择页面",
            checked = state.chooseSource,
            onCheckedChange = viewModel::setChooseSource,
        )
        ClickableItem(
            title = "源服务器配置",
            subtitle = if (state.useIndexServer) "使用索引服务器" else "使用直连源",
            onClick = { showSourceDialog = true },
        )

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 诊断与关于 ──────────────────────────────────
        SectionHeader("诊断与关于")

        // UUID
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("设备 UUID", style = MaterialTheme.typography.bodyMedium)
                Text(
                    state.uuid.ifBlank { "正在生成..." },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = {
                clipboardManager.setText(AnnotatedString(state.uuid))
                Toast.makeText(context, "已复制 UUID", Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "复制 UUID")
            }
        }

        ClickableItem(
            title = "诊断日志",
            subtitle = "查看启动与同步诊断日志",
            onClick = onShowSyncLog,
        )

        // Check update
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !state.isCheckingUpdate) { viewModel.checkForUpdate() }
                .padding(vertical = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("检查应用更新", style = MaterialTheme.typography.bodyMedium)
                if (state.updateError != null) {
                    Text(
                        state.updateError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.isCheckingUpdate) {
                CircularProgressIndicator(Modifier.padding(end = 8.dp))
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            "版本 ${state.appVersion}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "本软件以 GNU General Public License v3 授权开放源代码",
            style = MaterialTheme.typography.labelSmall,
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
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailingContent?.invoke()
    }
}

// ── Source server edit dialog ─────────────────────────────────────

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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("源服务器配置") },
        text = {
            Column {
                SwitchItem(
                    title = "使用索引服务器",
                    checked = localUseIndex,
                    onCheckedChange = { localUseIndex = it },
                )
                Spacer(Modifier.height(8.dp))
                if (localUseIndex) {
                    OutlinedTextField(
                        value = localIndexServers,
                        onValueChange = { localIndexServers = it },
                        label = { Text("索引服务器 (逗号分隔主备)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        maxLines = 3,
                    )
                } else {
                    OutlinedTextField(
                        value = localSourceServer,
                        onValueChange = { localSourceServer = it },
                        label = { Text("直连源服务器") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "单源体系仅最后一个 Source 生效",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onUseIndexChanged(localUseIndex)
                if (localUseIndex) {
                    onIndexServersChanged(localIndexServers)
                } else {
                    onSourceServerChanged(localSourceServer)
                }
                onDismiss()
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
