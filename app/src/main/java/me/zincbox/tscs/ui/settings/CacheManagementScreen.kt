package me.zincbox.tscs.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import me.zincbox.tscs.R
import me.zincbox.tscs.data.diagnostics.LogUploadOutcome
import me.zincbox.tscs.ui.theme.AppBarTeal
import me.zincbox.tscs.ui.theme.OnAppBarTeal

@Composable
fun CacheManagementScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CacheManagementViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val canSendLogs by viewModel.canSendLogs.collectAsState()
    val logUploadState by viewModel.logUploadState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearLogsDialog by remember { mutableStateOf(false) }
    var showSendLogsSheet by remember { mutableStateOf(false) }

    val uploadOutcomeMessage = when (logUploadState.outcome) {
        LogUploadOutcome.SUCCESS -> stringResource(R.string.cache_logs_upload_success)
        LogUploadOutcome.NO_LOGS -> stringResource(R.string.cache_logs_upload_no_logs)
        LogUploadOutcome.UNAUTHORIZED -> stringResource(R.string.cache_logs_upload_unauthorized)
        LogUploadOutcome.TOO_LARGE -> stringResource(R.string.cache_logs_upload_too_large)
        LogUploadOutcome.FAILED -> stringResource(R.string.cache_logs_upload_failed)
        null -> null
    }
    LaunchedEffect(uploadOutcomeMessage) {
        if (uploadOutcomeMessage != null) {
            snackbarHostState.showSnackbar(uploadOutcomeMessage)
            viewModel.consumeLogUploadOutcome()
        }
    }

    if (showClearLogsDialog) {
        AlertDialog(
            onDismissRequest = { showClearLogsDialog = false },
            title = { Text(stringResource(R.string.cache_logs_clear_title)) },
            text = { Text(stringResource(R.string.cache_logs_clear_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearLogsDialog = false
                        viewModel.clearLogs()
                    },
                ) { Text(stringResource(R.string.cache_logs_clear_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsDialog = false }) {
                    Text(stringResource(R.string.common_btn_cancel))
                }
            },
        )
    }

    if (showSendLogsSheet) {
        SendDiagnosticLogsSheet(
            onDismiss = { showSendLogsSheet = false },
            onSubmit = { token ->
                viewModel.sendDiagnosticLogs(token)
                showSendLogsSheet = false
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cache_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_cd_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AppBarTeal,
                    titleContentColor = OnAppBarTeal,
                    navigationIconContentColor = OnAppBarTeal,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            // Overview card — animateContentSize prevents jitter when total changes
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.cache_total_usage),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        formatBytes(state.totalBytes),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (state.isLoading) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Cache items — using M3 ListItem with trailing delete IconButton
            CacheListItem(
                icon = Icons.Default.Image,
                label = stringResource(R.string.cache_lq_images),
                size = formatBytes(state.lqImageCacheBytes),
                onClear = viewModel::clearLqImageCache,
            )
            CacheListItem(
                icon = Icons.Default.Image,
                label = stringResource(R.string.cache_hq_images),
                size = formatBytes(state.hqImageCacheBytes),
                onClear = viewModel::clearHqImageCache,
            )
            CacheListItem(
                icon = Icons.Default.Inventory2,
                label = stringResource(R.string.cache_catalog_snapshot),
                size = formatBytes(state.catalogSnapshotBytes),
                onClear = viewModel::clearCatalogSnapshot,
            )
            CacheListItem(
                icon = Icons.Default.FolderZip,
                label = stringResource(R.string.cache_zip_inspection),
                size = formatBytes(state.zipInspectionBytes),
                onClear = viewModel::clearZipInspection,
            )
            CacheListItem(
                icon = Icons.Default.Download,
                label = stringResource(R.string.cache_download_temp),
                size = formatBytes(state.downloadTempBytes),
                onClear = viewModel::clearDownloadTemp,
            )
            CacheListItem(
                icon = Icons.Default.SwapHoriz,
                label = stringResource(R.string.cache_switch_temp),
                size = formatBytes(state.switchTempBytes),
                onClear = viewModel::clearSwitchTemp,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            CacheListItem(
                icon = Icons.Default.Description,
                label = stringResource(R.string.cache_logs),
                size = formatBytes(state.logBytes),
                onClear = { showClearLogsDialog = true },
            )

            if (canSendLogs) {
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(
                    onClick = { showSendLogsSheet = true },
                    enabled = !logUploadState.isUploading,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth(),
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(
                        stringResource(
                            if (logUploadState.isUploading) {
                                R.string.cache_logs_sending
                            } else {
                                R.string.cache_logs_send
                            },
                        )
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun CacheListItem(
    icon: ImageVector,
    label: String,
    size: String,
    onClear: () -> Unit,
) {
    ListItem(
        leadingContent = {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    size,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                IconButton(onClick = onClear) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.common_cd_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) { Text(label) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendDiagnosticLogsSheet(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var token by remember { mutableStateOf("") }
    val validation = remember(token) {
        if (token.isBlank()) null else JwtValidator.validate(token)
    }
    val errorText = when (val result = validation) {
        is JwtValidator.Result.Invalid -> stringResource(
            if (result.reason == JwtValidator.Reason.EXPIRED) {
                R.string.cache_logs_token_expired
            } else {
                R.string.cache_logs_token_invalid
            },
        )
        else -> null
    }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Expanded, SheetValue.Hidden),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.cache_logs_send),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.cache_logs_sheet_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it.filterNot { c -> c.isWhitespace() } },
                label = { Text(stringResource(R.string.cache_logs_token_label)) },
                isError = errorText != null,
                supportingText = if (errorText != null) {
                    { Text(errorText) }
                } else null,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_btn_cancel))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val trimmed = token.trim()
                        if (JwtValidator.validate(trimmed) is JwtValidator.Result.Valid) {
                            onSubmit(trimmed)
                        }
                    },
                    enabled = validation is JwtValidator.Result.Valid,
                ) { Text(stringResource(R.string.cache_logs_send_action)) }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}
