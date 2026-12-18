package me.zincbox.tscs.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import coil3.request.crossfade
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.ui.component.AuthorAvatarChip
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.ClickableMetadataRow
import me.zincbox.tscs.ui.component.MetadataRow
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.ShimmerAsyncImage
import me.zincbox.tscs.ui.theme.AppBarTeal
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PackDetailTopBar(
    title: String,
    thumbnailUrl: String,
    thumbnailLqKey: String,
    expandedHeight: Dp,
    collapsedHeight: Dp,
    scrollBehavior: TopAppBarScrollBehavior,
    onNavigateBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val fraction = scrollBehavior.state.collapsedFraction
    val context = LocalContext.current
    val imageModel = remember(context, thumbnailUrl, thumbnailLqKey) {
        if (thumbnailUrl.isNotBlank()) {
            ImageRequest.Builder(context)
                .data(thumbnailUrl)
                .placeholderMemoryCacheKey(thumbnailLqKey.ifBlank { null })
                .crossfade(true)
                .build()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(AppBarTeal),
    ) {
        // Image layer — shrinks and fades as the user scrolls
        ShimmerAsyncImage(
            model = imageModel,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            noImageIconSize = 48.dp,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(expandedHeight * (1f - fraction))
                .graphicsLayer { alpha = 1f - fraction },
        )

        // Collapsed title — fades in during the second half of collapse
        Box(
            modifier = Modifier
                .statusBarsPadding()
                .height(collapsedHeight)
                .fillMaxWidth()
                .padding(start = 56.dp, end = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                color = OnAppBarTeal,
                modifier = Modifier.graphicsLayer {
                    alpha = ((fraction - 0.5f) * 2f).coerceIn(0f, 1f)
                },
            )
        }

        // Invisible LargeTopAppBar — drives the scroll behavior
        LargeTopAppBar(
            title = {},
            navigationIcon = {
                if (onNavigateBack != null) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = OnAppBarTeal,
                        )
                    }
                }
            },
            expandedHeight = expandedHeight,
            scrollBehavior = scrollBehavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                navigationIconContentColor = Color.Unspecified,
                titleContentColor = Color.Unspecified,
                actionIconContentColor = Color.Unspecified,
            ),
        )
    }
}

@Composable
internal fun PackDetailHeader(
    name: String,
    identifier: String,
    preferEnglish: Boolean,
    originLo: String,
    originEn: String,
    originEmail: String,
    uploaderId: String,
    uploaderName: String?,
    uploaderHomepage: String,
    packHomepage: String,
    timestamp: Long,
    viewCount: String?,
    downloadCount: String?,
    platformBadges: List<Pair<GamePlatform, BadgeStatus>>,
    effectivePlatform: GamePlatform?,
    onUploaderClick: ((String) -> Unit)?,
    onExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // ── Author avatar row ───────────────────────────────
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            val hasOrigin = originLo.isNotBlank() || originEn.isNotBlank()
            val originName = if (preferEnglish && originEn.isNotBlank()) originEn else originLo

            if (hasOrigin) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AuthorAvatarChip(
                        name = originName,
                        role = stringResource(R.string.role_original_author),
                    )
                    Spacer(Modifier.width(16.dp))
                    if (uploaderName != null) {
                        AuthorAvatarChip(
                            name = uploaderName,
                            role = stringResource(R.string.role_repost_uploader),
                            onClick = onUploaderClick?.let { click ->
                                { click(uploaderId) }
                            },
                        )
                    }
                }
            } else if (uploaderName != null) {
                AuthorAvatarChip(
                    name = uploaderName,
                    role = stringResource(R.string.role_original_author),
                    onClick = onUploaderClick?.let { click ->
                        { click(uploaderId) }
                    },
                )
            }
        }

        // ── Title / badges / metadata ───────────────────────
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(8.dp))
            Text(
                name,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (viewCount != null && downloadCount != null) {
                    Icon(
                        Icons.Default.Visibility,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(" $viewCount", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Default.Download,
                        null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(" $downloadCount", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(12.dp))
                }

                if (timestamp > 0) {
                    val date = remember(timestamp) {
                        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                            .format(Date(timestamp * 1000))
                    }
                    Text(
                        date,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(12.dp))
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((platform, status) in platformBadges) {
                        PlatformBadge(
                            platform = platform,
                            status = status,
                            isEffective = platform == effectivePlatform,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            MetadataRow(stringResource(R.string.detail_label_id), identifier)
            if (originEmail.isNotBlank()) {
                MetadataRow(stringResource(R.string.detail_label_origin_contact), originEmail)
                if (uploaderId.isNotBlank()) {
                    MetadataRow(stringResource(R.string.detail_label_repost_contact), uploaderId)
                }
            } else if (uploaderId.isNotBlank()) {
                MetadataRow(stringResource(R.string.detail_label_contact), uploaderId)
            }
            if (packHomepage.isNotBlank()) {
                ClickableMetadataRow(
                    label = stringResource(R.string.detail_label_homepage),
                    value = packHomepage,
                    onClick = { onExternalUrl(packHomepage) },
                )
            }
            if (uploaderHomepage.isNotBlank() && uploaderHomepage != packHomepage) {
                ClickableMetadataRow(
                    label = stringResource(R.string.detail_label_uploader_homepage),
                    value = uploaderHomepage,
                    onClick = { onExternalUrl(uploaderHomepage) },
                )
            }
        }
    }
}
