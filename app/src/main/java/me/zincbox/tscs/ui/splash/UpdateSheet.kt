package me.zincbox.tscs.ui.splash

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.normalizeExternalUrl
import me.zincbox.tscs.data.dto.UpdateV2Info
import me.zincbox.tscs.ui.component.richtext.MarkdownText

/**
 * Bottom sheet inner content for the app update prompt.
 * 外层容器由 [SplashActionBottomSheet] 统一承载，支持跨阶段平滑形变。
 */
@Composable
fun UpdateSheetContent(
    updateInfo: UpdateV2Info,
    nonDismissable: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxDescriptionHeight = screenHeight * 0.5f

    Column(modifier = Modifier.fillMaxWidth()) {
        // Title
        Text(
            text = stringResource(R.string.update_title, updateInfo.version),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(12.dp))

        // Floor message banner
        val floorMessage = updateInfo.matchedFloor?.message
        if (!floorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = floorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        // Markdown description (scrollable, max height)
        if (!updateInfo.descriptionMarkdown.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MarkdownText(
                    markdown = updateInfo.descriptionMarkdown,
                    modifier = Modifier
                        .heightIn(max = maxDescriptionHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // Action buttons
        if (nonDismissable) {
            Button(
                onClick = { openInBrowser(context, updateInfo.homepage) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.update_btn_download),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) {
                    Text(
                        text = stringResource(R.string.common_btn_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Button(
                    onClick = { openInBrowser(context, updateInfo.homepage) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(2f)
                        .height(52.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.update_btn_download),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
    }
}

private fun openInBrowser(context: Context, url: String) {
    val normalized = normalizeExternalUrl(url) ?: return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, normalized.toUri()))
    } catch (_: Exception) {
    }
}