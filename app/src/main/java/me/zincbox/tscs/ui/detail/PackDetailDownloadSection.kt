package me.zincbox.tscs.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LeadingIconTab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R

private const val TAB_DOWNLOAD = 0
internal val DownloadSectionTopSpacer = 8.dp

@Composable
internal fun PackDetailDownloadSection(
    minHeight: Dp,
    ugcAvailable: Boolean,
    isOffline: Boolean,
    onDownloadClick: () -> Unit,
    onCommentsClick: () -> Unit,
    onRequestFullReload: (() -> Unit)?,
    onTabRowHeightChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    platformCards: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight),
    ) {
        Spacer(Modifier.height(DownloadSectionTopSpacer))

        DetailTabRow(
            ugcAvailable = ugcAvailable,
            onDownloadClick = onDownloadClick,
            onCommentsClick = onCommentsClick,
            isDownloadSelected = true,
            modifier = Modifier.onSizeChanged {
                if (it.height > 0) onTabRowHeightChanged(it.height)
            },
        )

        Spacer(Modifier.height(12.dp))

        if (isOffline) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp),
                ) {
                    Icon(
                        Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.detail_hint_offline_no_download),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    if (onRequestFullReload != null) {
                        TextButton(onClick = onRequestFullReload) {
                            Text(stringResource(R.string.common_btn_refresh_data))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            content = platformCards,
        )
    }
}

/** Shared tab row used both inline and as the bottom-sticky overlay. */
@Composable
internal fun DetailTabRow(
    ugcAvailable: Boolean,
    onDownloadClick: () -> Unit,
    onCommentsClick: () -> Unit,
    isDownloadSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    SecondaryScrollableTabRow(
        selectedTabIndex = TAB_DOWNLOAD,
        edgePadding = 16.dp,
        modifier = modifier.fillMaxWidth(),
        indicator = {
            if (isDownloadSelected) {
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(
                        selectedTabIndex = TAB_DOWNLOAD,
                        matchContentSize = true,
                    ),
                    height = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                null
            }
        },
    ) {
        LeadingIconTab(
            selected = true,
            onClick = onDownloadClick,
            icon = {
                Icon(
                    Icons.Default.Inventory2,
                    stringResource(R.string.detail_tab_download),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            text = { Text(stringResource(R.string.detail_tab_download)) },
        )
        if (ugcAvailable) {
            LeadingIconTab(
                selected = false,
                onClick = onCommentsClick,
                icon = {
                    Icon(
                        Icons.AutoMirrored.Default.Comment,
                        stringResource(R.string.detail_tab_comments),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                text = { Text(stringResource(R.string.detail_tab_comments)) },
            )
        }
    }
}
