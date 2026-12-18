package me.zincbox.tscs.ui.settings

import android.annotation.SuppressLint
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.minus
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.ConfigurationCompat
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.ui.component.AppLauncherIcon
import me.zincbox.tscs.ui.component.richtext.MarkdownText
import java.time.Year
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SettingsScreen(
    onShowSyncLog: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestFullReload: () -> Unit,
    onNavigateToCacheManagement: () -> Unit,
    onNavigateToOssLicenses: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    // Source server edit dialog
    var showSourceDialog by remember { mutableStateOf(false) }
    if (showSourceDialog) {
        IndexServerDialog(
            indexServers = state.indexServers,
            onIndexServersChanged = viewModel::setIndexServers,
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
            leadingIcon = null
        )
        ListItem(
            leadingContent = settingsLeadingContent(null),
            modifier = Modifier.clickable { showSourceDialog = true },
        ) { Text(stringResource(R.string.settings_source_config)) }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        // ── Section: 诊断与关于 ──────────────────────────────────
        SectionHeader(stringResource(R.string.settings_section_about))

        // Version info
        ListItem(
            leadingContent = {
                AppLauncherIcon(R.mipmap.ic_launcher, modifier = Modifier.size(24.dp), shadowElevation = 0.dp)
            },
            contentPadding = ListItemDefaults.ContentPadding.minus(PaddingValues(bottom = ListItemDefaults.ContentPadding.calculateBottomPadding()))
        ) { Text(stringResource(R.string.settings_version, stringResource(R.string.app_name), state.appVersion)) }

        val configuration = LocalConfiguration.current
        val resources = LocalResources.current
        val localeTag = remember(configuration) {
            ConfigurationCompat.getLocales(configuration).toLanguageTags()
        }
        val currentYear = Year.now().value
        // This is tiny, no need to load it async
        val aboutMdContent = remember(resources, localeTag, currentYear) {
            resources.openRawResource(R.raw.about)
                .bufferedReader()
                .use { it.readText() }
                .replace("{{currentYear}}", currentYear.toString())
        }
        MarkdownText(
            aboutMdContent,
            modifier = Modifier
                .padding(ListItemDefaults.ContentPadding.minus(PaddingValues(top = ListItemDefaults.ContentPadding.calculateTopPadding())))
        )

        ListItem(
            leadingContent = settingsLeadingContent(Icons.Default.Balance),
            modifier = Modifier.clickable(onClick = onNavigateToOssLicenses),
            contentPadding = ListItemDefaults.ContentPadding.minus(PaddingValues(top = ListItemDefaults.ContentPadding.calculateTopPadding()))
        ) { Text(stringResource(R.string.settings_view_oss_licenses)) }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        SwitchListItem(
            title = stringResource(R.string.settings_close_after_launch),
            subtitle = stringResource(R.string.settings_close_after_launch_desc),
            checked = state.closeAfterLaunch,
            onCheckedChange = viewModel::setCloseAfterLaunch,
            leadingContent = null
        )

        ListItem(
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
            supportingContent = {
                Text(
                    text = state.uuid.ifBlank { stringResource(R.string.settings_uuid_generating) },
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
    SwitchListItem(title, subtitle, checked, onCheckedChange, settingsLeadingContent(leadingIcon))
}

@Composable
private fun SwitchListItem(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leadingContent: @Composable (() -> Unit)? = null,
) {
    ListItem(
        leadingContent = leadingContent,
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else null,
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable { onCheckedChange(!checked) },
    ) { Text(title) }
}

@Composable
private fun settingsLeadingContent(icon: ImageVector?): @Composable () -> Unit {
    return {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        } else {
            Spacer(Modifier.size(24.dp))
        }
    }
}

// ── Index server edit dialog (simplified — no direct mode) ────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IndexServerDialog(
    indexServers: String,
    onIndexServersChanged: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var localIndexServers by remember { mutableStateOf(indexServers) }

    val defaultIndex = me.zincbox.tscs.data.repository.SourceDiscoveryService.DEFAULT_INDEX_SERVERS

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

            OutlinedTextField(
                value = localIndexServers.replace(',', '\n'),
                onValueChange = { localIndexServers = it.replace('\n', ',') },
                label = { Text(stringResource(R.string.settings_index_servers_label)) },
                supportingText = { Text(stringResource(R.string.settings_source_empty_default)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                maxLines = 5,
            )

            Spacer(Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    onIndexServersChanged(localIndexServers)
                    onDismiss()
                }) { Text(stringResource(R.string.btn_save)) }
            }
        }
    }
}

@SuppressLint("ObsoleteSdkInt")
@Composable
private fun adaptiveIconPainterResource(@DrawableRes id: Int): Painter {
    val res = LocalResources.current
    val theme = LocalContext.current.theme
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val adaptiveIcon = ResourcesCompat.getDrawable(res, id, theme) as? AdaptiveIconDrawable
        if (adaptiveIcon != null) {
            BitmapPainter(adaptiveIcon.toBitmap().asImageBitmap())
        } else {
            painterResource(id)
        }
    } else {
        painterResource(id)
    }
}
