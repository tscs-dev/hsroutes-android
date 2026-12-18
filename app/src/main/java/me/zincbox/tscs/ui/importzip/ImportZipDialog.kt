package me.zincbox.tscs.ui.importzip

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import me.zincbox.tscs.R
import java.util.Locale

@Composable
fun ImportZipDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    viewModel: ImportZipViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val contentResolver = context.contentResolver

    LaunchedEffect(uri) {
        viewModel.initialize(uri, contentResolver)
    }

    val dismissible = state.phase in setOf(
        ImportDialogPhase.READY,
        ImportDialogPhase.SUCCESS,
        ImportDialogPhase.ERROR,
        ImportDialogPhase.OVERWRITE_CONFIRM,
    )

    AlertDialog(
        onDismissRequest = { if (dismissible) { viewModel.cancel(); onDismiss() } },
        title = { Text(stringResource(R.string.import_zip_title)) },
        text = {
            Column {
                when (state.phase) {
                    ImportDialogPhase.READY -> {
                        Text(state.fileName, style = MaterialTheme.typography.bodyLarge)
                        if (state.fileSize > 0) {
                            Text(formatImportSize(state.fileSize), style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.import_zip_hint_target_dir),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ImportDialogPhase.COPYING -> {
                        Text(state.fileName, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.import_zip_status_copying), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        if (state.fileSize > 0) {
                            LinearProgressIndicator(
                                progress = { state.copiedBytes.toFloat() / state.fileSize },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${formatImportSize(state.copiedBytes)} / ${formatImportSize(state.fileSize)}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    ImportDialogPhase.VALIDATING -> {
                        Text(state.fileName, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.import_zip_status_validating))
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    ImportDialogPhase.OVERWRITE_CONFIRM -> {
                        Text(
                            stringResource(R.string.import_zip_dialog_overwrite_message, state.existingFileName ?: state.fileName),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    ImportDialogPhase.SUCCESS -> {
                        Text(
                            stringResource(R.string.import_zip_status_success),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    ImportDialogPhase.ERROR -> {
                        val msg = when (state.errorMessage) {
                            "not_hmmsim_pack" -> stringResource(R.string.import_zip_error_not_hmmsim)
                            "non_utf8" -> stringResource(R.string.import_zip_error_non_utf8)
                            else -> state.errorMessage ?: stringResource(R.string.import_zip_error_not_zip)
                        }
                        Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            when (state.phase) {
                ImportDialogPhase.READY -> {
                    Button(onClick = { viewModel.startImport(uri, contentResolver) }) {
                        Text(stringResource(R.string.import_zip_btn_import))
                    }
                }
                ImportDialogPhase.COPYING, ImportDialogPhase.VALIDATING -> {
                    // No confirm button during progress
                }
                ImportDialogPhase.OVERWRITE_CONFIRM -> {
                    Button(onClick = { viewModel.confirmOverwrite() }) {
                        Text(stringResource(R.string.import_zip_btn_overwrite))
                    }
                }
                ImportDialogPhase.SUCCESS, ImportDialogPhase.ERROR -> {
                    TextButton(onClick = { viewModel.cancel(); onDismiss() }) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        },
        dismissButton = {
            when (state.phase) {
                ImportDialogPhase.READY -> {
                    OutlinedButton(onClick = { viewModel.cancel(); onDismiss() }) {
                        Text(stringResource(R.string.common_btn_cancel))
                    }
                }
                ImportDialogPhase.COPYING -> {
                    OutlinedButton(onClick = { viewModel.cancel(); onDismiss() }) {
                        Text(stringResource(R.string.common_btn_cancel))
                    }
                }
                ImportDialogPhase.OVERWRITE_CONFIRM -> {
                    OutlinedButton(onClick = { viewModel.cancel(); onDismiss() }) {
                        Text(stringResource(R.string.common_btn_cancel))
                    }
                }
                else -> { /* no dismiss button */ }
            }
        },
    )
}

private fun formatImportSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(Locale.ROOT, "%.1f GB", mb / 1024.0)
    else if (mb >= 1) String.format(Locale.ROOT, "%.1f MB", mb)
    else String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
}
