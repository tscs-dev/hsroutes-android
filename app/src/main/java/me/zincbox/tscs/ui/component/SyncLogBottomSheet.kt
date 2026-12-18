package me.zincbox.tscs.ui.component

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.nativeClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val entries = remember { logger.snapshot() }
    val clipboard = LocalClipboard.current
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT) }

    val errorColor = MaterialTheme.colorScheme.error
    val warnColor = MaterialTheme.colorScheme.tertiary
    val infoColor = MaterialTheme.colorScheme.onSurface
    val debugColor = MaterialTheme.colorScheme.onSurfaceVariant

    val annotatedLog = remember(entries) {
        buildAnnotatedString {
            if (entries.isEmpty()) {
                append("(empty)")
            } else {
                for ((index, entry) in entries.withIndex()) {
                    val ts = dateFormat.format(Date(entry.timestamp))
                    val color = when (entry.level) {
                        AppLogger.Level.ERROR -> errorColor
                        AppLogger.Level.WARN -> warnColor
                        AppLogger.Level.INFO -> infoColor
                        AppLogger.Level.DEBUG -> debugColor
                    }
                    withStyle(SpanStyle(color = color)) {
                        append("$ts [${entry.tag}] ${entry.message}")
                    }
                    if (index < entries.size - 1) append("\n")
                }
            }
        }
    }

    val plainText = remember(entries) {
        entries.joinToString("\n") { e ->
            "${dateFormat.format(Date(e.timestamp))} [${e.level}] [${e.tag}] ${e.message}"
        }
    }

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

            val shape = RoundedCornerShape(8.dp)
            SelectionContainer(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 400.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                Text(
                    text = annotatedLog,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(onClick = {
                    @Suppress("UsePropertyAccessSyntax")
                    clipboard.nativeClipboardManager.setPrimaryClip(ClipData.newPlainText("log", plainText))
                }) {
                    Text(stringResource(R.string.sync_log_btn_copy_all))
                }
                OutlinedButton(onClick = {
                    logger.clear()
                    onDismiss()
                }) {
                    Text(stringResource(R.string.sync_log_btn_clear))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
