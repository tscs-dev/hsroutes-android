package me.zincbox.tscs.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.data.dto.UpdateClientInfo
import androidx.core.net.toUri

/**
 * Dialog showing available app update details with download link.
 */
@Composable
fun AppUpdateDialog(
    info: UpdateClientInfo,
    preferEnglish: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val desc = if (preferEnglish && info.descriptionEn.isNotBlank()) info.descriptionEn
    else info.descriptionLo
    val specialMsg = if (preferEnglish && info.specialMsgEn.isNotBlank()) info.specialMsgEn
    else info.specialMsgLo

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_new_version, info.version)) },
        text = {
            Column {
                if (desc.isNotBlank()) {
                    Text(desc, style = MaterialTheme.typography.bodyMedium)
                }
                if (specialMsg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(specialMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        },
        confirmButton = {
            val downloadUrl = info.downloadPage.ifBlank { info.file }
            if (downloadUrl.isNotBlank()) {
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, downloadUrl.toUri()))
                    } catch (_: Exception) { }
                    onDismiss()
                }) { Text(stringResource(R.string.btn_go_download)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_later)) }
        },
    )
}
