package me.zincbox.tscs.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.ui.component.formatBytes

enum class LibrarySortOrder {
    /** Updatable packs first, then most recently modified. */
    DEFAULT,
    RECENT,
    SIZE_DESC,
    NAME,
}

@Composable
fun LibraryFilterBar(
    platformFilter: GamePlatform?,
    onPlatformSelected: (GamePlatform?) -> Unit,
    sortOrder: LibrarySortOrder,
    onSortSelected: (LibrarySortOrder) -> Unit,
    totalUpdatable: Int,
    updatableOnly: Boolean,
    onToggleUpdatableOnly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        LibraryPlatformDropdownChip(
            selected = platformFilter,
            onSelected = onPlatformSelected,
        )

        LibrarySortDropdownChip(
            selected = sortOrder,
            onSelected = onSortSelected,
        )

        if (totalUpdatable > 0) {
            val colors = MaterialTheme.colorScheme
            FilterChip(
                selected = updatableOnly,
                onClick = onToggleUpdatableOnly,
                leadingIcon = {
                    Icon(
                        imageVector = if (updatableOnly) Icons.Default.Check else Icons.Default.ArrowUpward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.library_chip_updatable_count, totalUpdatable),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.tertiaryContainer,
                    selectedLabelColor = colors.onTertiaryContainer,
                    selectedLeadingIconColor = colors.onTertiaryContainer,
                ),
            )
        }
    }
}

@Composable
private fun LibraryPlatformDropdownChip(
    selected: GamePlatform?,
    onSelected: (GamePlatform?) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val label = when (selected) {
        null -> stringResource(R.string.common_filter_label_platform)
        GamePlatform.HMMSIM -> "H2"
        GamePlatform.HMMSIM_LEGACY -> "HL"
    }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { expanded = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.common_filter_all)) },
                onClick = { onSelected(null); expanded = false },
            )
            DropdownMenuItem(
                text = { Text("Hmmsim 2 (H2)") },
                onClick = { onSelected(GamePlatform.HMMSIM); expanded = false },
            )
            DropdownMenuItem(
                text = { Text("Hmmsim Legacy (HL)") },
                onClick = { onSelected(GamePlatform.HMMSIM_LEGACY); expanded = false },
            )
        }
    }
}

@Composable
private fun LibrarySortDropdownChip(
    selected: LibrarySortOrder,
    onSelected: (LibrarySortOrder) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chipLabel = when (selected) {
        LibrarySortOrder.DEFAULT -> stringResource(R.string.library_sort_label)
        LibrarySortOrder.RECENT -> stringResource(
            R.string.library_sort_chip_value,
            stringResource(R.string.library_sort_recent),
        )
        LibrarySortOrder.SIZE_DESC -> stringResource(
            R.string.library_sort_chip_value,
            stringResource(R.string.library_sort_size),
        )
        LibrarySortOrder.NAME -> stringResource(
            R.string.library_sort_chip_value,
            stringResource(R.string.library_sort_name),
        )
    }

    Box {
        FilterChip(
            selected = selected != LibrarySortOrder.DEFAULT,
            onClick = { expanded = true },
            label = { Text(chipLabel) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SortMenuItem(
                label = stringResource(R.string.library_sort_default),
                isSelected = selected == LibrarySortOrder.DEFAULT,
                onClick = { onSelected(LibrarySortOrder.DEFAULT); expanded = false },
            )
            SortMenuItem(
                label = stringResource(R.string.library_sort_recent),
                isSelected = selected == LibrarySortOrder.RECENT,
                onClick = { onSelected(LibrarySortOrder.RECENT); expanded = false },
            )
            SortMenuItem(
                label = stringResource(R.string.library_sort_size),
                isSelected = selected == LibrarySortOrder.SIZE_DESC,
                onClick = { onSelected(LibrarySortOrder.SIZE_DESC); expanded = false },
            )
            SortMenuItem(
                label = stringResource(R.string.library_sort_name),
                isSelected = selected == LibrarySortOrder.NAME,
                onClick = { onSelected(LibrarySortOrder.NAME); expanded = false },
            )
        }
    }
}

@Composable
private fun SortMenuItem(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = if (isSelected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        },
        onClick = onClick,
    )
}

/**
 * Accent update banner. Tapping its action activates the pinned updatable filter chip.
 */
@Composable
fun LibraryUpdateBanner(
    updatableCount: Int,
    onViewUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.SystemUpdateAlt,
                contentDescription = null,
                tint = colors.onTertiaryContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = pluralStringResource(R.plurals.library_banner_updates, updatableCount, updatableCount),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onViewUpdates,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.tertiary,
                    contentColor = colors.onTertiary,
                ),
            ) {
                Text(
                    text = stringResource(R.string.library_btn_view_updates),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
fun LibraryToolsRow(
    onImportZip: () -> Unit,
    onNavigateToTrainSwitch: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalButton(
            onClick = onImportZip,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.library_btn_import_zip))
        }
        FilledTonalButton(
            onClick = onNavigateToTrainSwitch,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.library_btn_train_switch))
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onRefresh) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = stringResource(R.string.library_cd_refresh),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Collapsible section header with item count and total local disk footprint on the trailing side.
 */
@Composable
fun LibrarySectionHeader(
    title: String,
    itemCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    totalSizeBytes: Long? = null,
) {
    val colors = MaterialTheme.colorScheme
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        label = "sectionChevronRotation",
    )
    val statStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.ExpandMore,
            contentDescription = stringResource(if (expanded) R.string.common_cd_collapse else R.string.common_cd_expand),
            tint = colors.primary,
            modifier = Modifier
                .size(18.dp)
                .rotate(chevronRotation),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pluralStringResource(R.plurals.library_section_count, itemCount, itemCount),
                style = statStyle,
                color = colors.onSurfaceVariant,
            )
            if (totalSizeBytes != null && totalSizeBytes > 0L) {
                Text(
                    text = formatBytes(totalSizeBytes),
                    style = statStyle,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
