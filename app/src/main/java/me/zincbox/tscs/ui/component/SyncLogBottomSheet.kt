package me.zincbox.tscs.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.AppLogger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncLogBottomSheet(
    logger: AppLogger,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val entries = remember { logger.snapshot() }
    val clipboard = LocalClipboardManager.current
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                stringResource(R.string.sync_log_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
            ) {
                if (entries.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.sync_log_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(entries) { entry ->
                    val color = when (entry.level) {
                        AppLogger.Level.ERROR -> MaterialTheme.colorScheme.error
                        AppLogger.Level.WARN -> MaterialTheme.colorScheme.tertiary
                        AppLogger.Level.INFO -> MaterialTheme.colorScheme.onSurface
                    }
                    val ts = dateFormat.format(Date(entry.timestamp))
                    Text(
                        text = "$ts [${entry.tag}] ${entry.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = color,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 1.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(onClick = {
                    val text = entries.joinToString("\n") { e ->
                        "${dateFormat.format(Date(e.timestamp))} [${e.level}] [${e.tag}] ${e.message}"
                    }
                    clipboard.setText(AnnotatedString(text))
                }) {
                    Text(stringResource(R.string.btn_copy_all))
                }
                OutlinedButton(onClick = {
                    logger.clear()
                    onDismiss()
                }) {
                    Text(stringResource(R.string.btn_clear))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
