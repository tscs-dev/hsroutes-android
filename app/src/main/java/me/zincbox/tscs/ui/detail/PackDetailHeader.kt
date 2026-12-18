package me.zincbox.tscs.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import kotlinx.coroutines.time.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.ShimmerAsyncImage
import me.zincbox.tscs.ui.theme.AppBarTeal
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import androidx.core.net.toUri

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
                            contentDescription = stringResource(R.string.common_cd_back),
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
    originHomepage: String,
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
    val hasOrigin = originLo.isNotBlank() || originEn.isNotBlank()
    val originName = if (preferEnglish && originEn.isNotBlank()) {
        originEn
    } else {
        originLo.ifBlank { originEn }
    }
    val showPackHomepage = packHomepage.isNotBlank()
    val showOriginHomepage = originHomepage.isNotBlank() &&
            originHomepage != packHomepage
    val showUploaderHomepage = uploaderHomepage.isNotBlank() &&
            uploaderHomepage != packHomepage &&
            uploaderHomepage != originHomepage
    val hasContact = originEmail.isNotBlank() || uploaderId.isNotBlank()

    Column(modifier = modifier.fillMaxWidth()) {
        // ── Author eyebrow + Title + Stats/Platforms ────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        ) {
            if (hasOrigin || uploaderName != null) {
                AuthorEyebrow(
                    hasOrigin = hasOrigin,
                    originName = originName,
                    uploaderName = uploaderName,
                    onUploaderClick = onUploaderClick?.let { click -> { click(uploaderId) } },
                )
                Spacer(Modifier.height(4.dp))
            }

            Text(
                text = name,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 30.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )

            val hasStatsRow = downloadCount != null ||
                    viewCount != null ||
                    timestamp > 0 ||
                    platformBadges.isNotEmpty()

            if (hasStatsRow) {
                Spacer(Modifier.height(8.dp))
                StatsAndPlatformFlow(
                    downloadCount = downloadCount,
                    viewCount = viewCount,
                    timestamp = timestamp,
                    platformBadges = platformBadges,
                    effectivePlatform = effectivePlatform,
                )
            }
        }

        // ── Utility block: External links + In-game ID accordion ──
        if (showPackHomepage || showOriginHomepage || showUploaderHomepage || identifier.isNotBlank() || hasContact) {
            Spacer(Modifier.height(8.dp))
            if (showPackHomepage) {
                ExternalLinkRow(
                    url = packHomepage,
                    roleLabel = stringResource(R.string.detail_link_pack_homepage),
                    onClick = { onExternalUrl(packHomepage) },
                )
            }
            if (showOriginHomepage) {
                ExternalLinkRow(
                    url = originHomepage,
                    roleLabel = stringResource(R.string.detail_link_origin_homepage),
                    onClick = { onExternalUrl(originHomepage) },
                )
            }
            if (showUploaderHomepage) {
                val uploaderLinkLabel = if (hasOrigin) {
                    stringResource(R.string.detail_link_uploader_homepage)
                } else {
                    stringResource(R.string.detail_link_author_homepage)
                }
                ExternalLinkRow(
                    url = uploaderHomepage,
                    roleLabel = uploaderLinkLabel,
                    onClick = { onExternalUrl(uploaderHomepage) },
                )
            }
            if (identifier.isNotBlank() || hasContact) {
                IdentifierContactAccordion(
                    identifier = identifier,
                    originEmail = originEmail,
                    uploaderId = uploaderId,
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}

@Composable
private fun AuthorEyebrow(
    hasOrigin: Boolean,
    originName: String,
    uploaderName: String?,
    onUploaderClick: (() -> Unit)?,
) {
    if (hasOrigin && uploaderName != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 原作者：最多占一半宽度，超长自动换行；较短时只占自身宽度
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false),
            ) {
                AuthorInitialBadge(name = originName)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = originName,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            // 搬运者：最多占一半宽度，超长自动换行
            val clickModifier = if (onUploaderClick != null) {
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onUploaderClick)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            } else {
                Modifier.padding(vertical = 2.dp)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .then(clickModifier),
            ) {
                Text(
                    text = stringResource(R.string.detail_reposted_by, uploaderName),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onUploaderClick != null) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else {
        val displayName = if (hasOrigin) originName else uploaderName.orEmpty()
        val clickable = !hasOrigin && onUploaderClick != null
        val clickModifier = if (clickable) {
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onUploaderClick!!)
                .padding(end = 2.dp, top = 2.dp, bottom = 2.dp)
        } else {
            Modifier.padding(vertical = 2.dp)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = clickModifier,
        ) {
            AuthorInitialBadge(name = displayName)
            Spacer(Modifier.width(8.dp))
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (clickable) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AuthorInitialBadge(name: String) {
    val initial = remember(name) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            "?"
        } else {
            val cp = trimmed.codePointAt(0)
            String(Character.toChars(cp)).uppercase(Locale.ROOT)
        }
    }
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun StatsAndPlatformFlow(
    downloadCount: String?,
    viewCount: String?,
    timestamp: Long,
    platformBadges: List<Pair<GamePlatform, BadgeStatus>>,
    effectivePlatform: GamePlatform?,
) {
    val metricStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 13.sp,
        fontFeatureSettings = "tnum",
    )
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (downloadCount != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterVertically),
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = mutedColor,
                )
                Spacer(Modifier.width(3.dp))
                Text(text = downloadCount, style = metricStyle, color = mutedColor)
            }
        }

        if (viewCount != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterVertically),
            ) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = mutedColor,
                )
                Spacer(Modifier.width(3.dp))
                Text(text = viewCount, style = metricStyle, color = mutedColor)
            }
        }

        if (timestamp > 0) {
            val date = remember(timestamp) {
                SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                    .format(Date(timestamp * 1000))
            }
            Text(
                text = date,
                style = metricStyle,
                color = mutedColor,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }

        if (platformBadges.isNotEmpty()) {
            // Kept understated since platform badges are already highlighted on the list screen.
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .graphicsLayer { alpha = 0.78f },
            ) {
                for ((platform, status) in platformBadges) {
                    PlatformBadge(
                        platform = platform,
                        status = status,
                        isEffective = platform == effectivePlatform,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExternalLinkRow(
    url: String,
    roleLabel: String,
    onClick: () -> Unit,
) {
    val displayUrl = remember(url) { formatDisplayUrl(url) }
    val linkColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Language,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = linkColor,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = displayUrl,
            style = MaterialTheme.typography.bodyMedium,
            color = linkColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = roleLabel,
            style = MaterialTheme.typography.labelMedium,
            color = mutedColor,
            maxLines = 1,
        )
        Spacer(Modifier.width(2.dp))
        // 与下方风琴的 18.dp 箭头占用相同宽度，实现右列文字与图标双重垂直对齐
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.NorthEast,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = mutedColor,
            )
        }
    }
}

@Composable
private fun IdentifierContactAccordion(
    identifier: String,
    originEmail: String,
    uploaderId: String,
) {
    val hasOriginEmail = originEmail.isNotBlank()
    val hasUploaderId = uploaderId.isNotBlank()
    val hasContact = hasOriginEmail || hasUploaderId

    var expanded by rememberSaveable(identifier) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "contactChevronRotation",
    )
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (hasContact) {
                        Modifier.clickable { expanded = !expanded }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            if (identifier.isNotBlank()) {
                Icon(
                    imageVector = Icons.Default.Tag,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = mutedColor,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = identifier,
                    style = MaterialTheme.typography.bodyMedium,
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }

            if (hasContact) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.detail_contact_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = mutedColor,
                    maxLines = 1,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                    tint = mutedColor,
                )
            }
        }

        AnimatedVisibility(
            visible = hasContact && expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 2.dp),
            ) {
                if (hasOriginEmail && hasUploaderId) {
                    ContactDetailLine(
                        icon = Icons.Outlined.Email,
                        value = originEmail,
                        roleTag = stringResource(R.string.detail_contact_role_origin),
                    )
                    ContactDetailLine(
                        icon = Icons.Default.AlternateEmail,
                        value = uploaderId,
                        roleTag = stringResource(R.string.detail_contact_role_repost),
                    )
                } else if (hasOriginEmail) {
                    ContactDetailLine(
                        icon = Icons.Outlined.Email,
                        value = originEmail,
                        roleTag = null,
                    )
                } else if (hasUploaderId) {
                    ContactDetailLine(
                        icon = Icons.Default.AlternateEmail,
                        value = uploaderId,
                        roleTag = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactDetailLine(
    icon: ImageVector,
    value: String,
    roleTag: String?,
) {
    val context = LocalContext.current
    var copied by remember(value) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500.milliseconds)
            copied = false
        }
    }

    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                val clipboard =
                    context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText(value, value))
                copied = true
            }
            // 42.dp = 16.dp 外边距 + 18.dp Tag 图标 + 8.dp 间距，与上方 identifier 文字首字母对齐
            .padding(start = 42.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = mutedColor,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (roleTag != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = roleTag,
                style = MaterialTheme.typography.labelMedium,
                color = mutedColor,
                maxLines = 1,
            )
            Spacer(Modifier.width(2.dp))
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (copied) Icons.Default.Check else Icons.Outlined.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (copied) MaterialTheme.colorScheme.primary else mutedColor,
            )
        }
    }
}

private val TRACKING_QUERY_PARAMS = setOf(
    "spm",
    "spm_id_from",
    "vd_source",
    "fbclid",
    "gclid",
    "from",
    "ref",
)

private fun formatDisplayUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return ""
    val normalized = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    val uri = runCatching { normalized.toUri() }.getOrNull()
    val rawHost = uri?.host?.takeIf { it.isNotBlank() }
        ?: return trimmed
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')

    // Strip leading "www." only when a real domain remains (keeps subdomains like alice.mysxl.cn intact)
    val host = if (rawHost.startsWith("www.", ignoreCase = true) && rawHost.count { it == '.' } >= 2) {
        rawHost.substring(4)
    } else {
        rawHost
    }

    val path = uri.path.orEmpty().trimEnd('/')
    val keptQuery = if (uri.isHierarchical) {
        runCatching {
            uri.queryParameterNames
                .filterNot { key ->
                    val lower = key.lowercase(Locale.ROOT)
                    lower.startsWith("utm_") ||
                            lower.startsWith("share_") ||
                            lower in TRACKING_QUERY_PARAMS
                }
                .mapNotNull { key ->
                    uri.getQueryParameter(key)?.let { value ->
                        if (value.isEmpty()) key else "$key=$value"
                    }
                }
                .joinToString("&")
        }.getOrDefault("")
    } else {
        ""
    }

    return buildString {
        append(host)
        if (path.isNotEmpty()) append(path)
        if (keptQuery.isNotEmpty()) {
            append('?')
            append(keptQuery)
        }
    }
}
