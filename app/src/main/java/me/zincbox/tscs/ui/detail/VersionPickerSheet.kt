package me.zincbox.tscs.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.Version
import me.zincbox.tscs.data.dto.PackFileDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionPickerSheet(
    platform: GamePlatform,
    files: List<PackFileDto>,
    installedVersion: Version?,
    onSelect: (PackFileDto) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Expanded, SheetValue.Hidden))
    val colors = MaterialTheme.colorScheme
    val latestVersion = files.mapNotNull {
        runCatching { Version(it.version) }.getOrNull()
    }.maxOrNull()
    val platformName = when (platform) {
        GamePlatform.HMMSIM -> "Hmmsim 2"
        GamePlatform.HMMSIM_LEGACY -> "Hmmsim Legacy"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            // Sheet header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.detail_version_picker_title, platformName),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    text = pluralStringResource(R.plurals.detail_version_picker_subtitle, files.size, files.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(
                    items = files,
                    key = { index, file -> "${file.platform}_${file.version}_$index" },
                ) { index, file ->
                    val fileVersion = runCatching { Version(file.version) }.getOrNull()
                    val isInstalled = fileVersion != null && installedVersion != null && fileVersion == installedVersion
                    val isLatest = fileVersion != null && latestVersion != null && fileVersion == latestVersion

                    VersionListItem(
                        file = file,
                        isInstalled = isInstalled,
                        isLatest = isLatest,
                        onClick = { onSelect(file) },
                    )

                    if (index < files.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 56.dp),
                            color = colors.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun VersionListItem(
    file: PackFileDto,
    isInstalled: Boolean,
    isLatest: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val enabled = !file.noFile && !isInstalled

    val deliveryModeText = when {
        file.noFile -> stringResource(R.string.detail_version_empty_no_file)
        else -> null
    }

    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Icon(
                imageVector = Icons.Default.Commit,
                contentDescription = null,
                tint = when {
                    !enabled -> colors.outline
                    isInstalled -> colors.primary
                    else -> colors.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp),
            )
        },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (file.size.isNotBlank()) {
                    Text(
                        text = file.size,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.5f),
                        maxLines = 1,
                    )
                }
                if (deliveryModeText != null) {
                    Text(
                        text = deliveryModeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (file.noFile) colors.error else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            when {
                file.noFile -> {
                    Icon(
                        imageVector = Icons.Outlined.Block,
                        contentDescription = stringResource(R.string.detail_version_empty_no_file),
                        tint = colors.outline,
                        modifier = Modifier.size(20.dp),
                    )
                }
                isInstalled -> {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.detail_version_cd_installed),
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = stringResource(R.string.common_btn_download),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "v${file.version}",
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isLatest) {
                CompactMetaTag(
                    text = stringResource(R.string.detail_version_badge_latest),
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                )
            }
            if (isInstalled) {
                CompactMetaTag(
                    text = stringResource(R.string.detail_version_badge_installed),
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun CompactMetaTag(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .background(containerColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
    }
}