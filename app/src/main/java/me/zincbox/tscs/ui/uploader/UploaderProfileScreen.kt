package me.zincbox.tscs.ui.uploader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LeadingIconTab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import me.zincbox.tscs.R
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.ui.component.AVATAR_PALETTE
import me.zincbox.tscs.ui.component.PackCard
import me.zincbox.tscs.ui.component.ZoomImageDialog
import me.zincbox.tscs.ui.component.avatarColorIndex
import me.zincbox.tscs.ui.component.deriveInitials
import me.zincbox.tscs.ui.component.richtext.HtmlRichText
import androidx.compose.foundation.text.selection.SelectionContainer
import me.zincbox.tscs.ui.theme.AppBarTeal
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import androidx.core.net.toUri

@Composable
fun UploaderProfileScreen(
    email: String,
    configurator: WebViewConfigurator,
    onExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    onPackClick: ((String) -> Unit)? = null,
    viewModel: UploaderProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(email) { viewModel.loadUploader(email) }
    val state by viewModel.state.collectAsState()

    val uploader = state.uploader
    val displayName = if (uploader != null) {
        if (state.preferEnglish && uploader.nameEn.isNotBlank()) uploader.nameEn else uploader.nameLo
    } else {
        email
    }

    var zoomMediaUrl by remember { mutableStateOf<String?>(null) }
    zoomMediaUrl?.let { url ->
        ZoomImageDialog(url = url, onDismiss = { zoomMediaUrl = null })
    }

    val listState = rememberLazyListState()
    var heroEndPx by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = displayName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer {
                            alpha = when {
                                listState.firstVisibleItemIndex > 0 -> 1f
                                heroEndPx <= 0 -> 0f
                                else -> {
                                    val fadeStart = heroEndPx * 0.5f
                                    val fadeRange = (heroEndPx - fadeStart).coerceAtLeast(1f)
                                    ((listState.firstVisibleItemScrollOffset - fadeStart) / fadeRange)
                                        .coerceIn(0f, 1f)
                                }
                            }
                        },
                    )
                },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_cd_back),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AppBarTeal,
                    titleContentColor = OnAppBarTeal,
                    navigationIconContentColor = OnAppBarTeal,
                ),
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            // ── Header: Hero (avatar + name) & Utility block ────────
            item(key = "header", contentType = "header") {
                val homepage = uploader?.homepage.orEmpty()
                val showHomepage = homepage.isNotBlank()
                val showEmail = email.isNotBlank()

                Column(modifier = Modifier.fillMaxWidth()) {
                    // Hero row: compact 56dp avatar + full displayName
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                            .onGloballyPositioned { coords ->
                                heroEndPx = (coords.positionInParent().y + coords.size.height).toInt()
                            },
                    ) {
                        val initials = remember(displayName) { deriveInitials(displayName) }
                        val bgColor = remember(displayName) {
                            AVATAR_PALETTE[avatarColorIndex(displayName)]
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(bgColor),
                        ) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }

                        Spacer(Modifier.width(14.dp))

                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 30.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Utility block: Homepage + Copyable Email (aligned with PackDetailHeader)
                    if (showHomepage || showEmail) {
                        Spacer(Modifier.height(10.dp))
                        if (showHomepage) {
                            ProfileExternalLinkRow(
                                url = homepage,
                                roleLabel = stringResource(R.string.uploader_label_homepage),
                                onClick = { onExternalUrl(homepage) },
                            )
                        }
                        if (showEmail) {
                            ProfileCopyRow(
                                icon = if ('@' in email) {
                                    Icons.Outlined.Email
                                } else {
                                    Icons.Default.AlternateEmail
                                },
                                value = email,
                                roleLabel = stringResource(R.string.uploader_label_email),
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

            // ── Description (rich HTML) ────────────────────────────
            item(key = "description", contentType = "description") {
                if (state.isLoading && state.descriptionHtml == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                        )
                    }
                } else if (!state.descriptionHtml.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        SelectionContainer {
                            HtmlRichText(
                                html = state.descriptionHtml!!,
                                onLinkClick = onExternalUrl,
                                onImageClick = { zoomMediaUrl = it },
                            )
                        }
                    }
                }
            }

            // ── Sticky section header (honest section bar, no fake tab) ──
            stickyHeader(key = "works_header", contentType = "works_header") {
                WorksSectionHeader(
                    count = if (state.worksCount > 0 || !state.isLoading) state.worksCount else null,
                )
            }

            // ── Works list ─────────────────────────────────────────
            if (state.works.isEmpty() && !state.isLoading) {
                item(key = "empty", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.uploader_empty_no_works),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            itemsIndexed(
                items = state.works,
                key = { _, pack -> pack.catalog.identifier },
                contentType = { _, _ -> "pack" },
            ) { index, pack ->
                PackCard(
                    pack = pack,
                    effectivePlatform = state.effectivePlatform,
                    preferEnglish = state.preferEnglish,
                    onClick = { onPackClick?.invoke(pack.catalog.identifier) },
                    modifier = Modifier.padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (index == 0) 8.dp else 4.dp,
                        bottom = 4.dp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ProfileExternalLinkRow(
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
private fun ProfileCopyRow(
    icon: ImageVector,
    value: String,
    roleLabel: String,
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
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = mutedColor,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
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

@Composable
private fun WorksSectionHeader(
    count: Int?,
) {
    val countText = count?.toString()
    Box(modifier = Modifier.fillMaxWidth()) {
        SecondaryScrollableTabRow(
            selectedTabIndex = 0,
            edgePadding = 16.dp,
            modifier = Modifier.fillMaxWidth(),
            indicator = {
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(
                        selectedTabIndex = 0,
                        matchContentSize = true,
                    ),
                    height = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        ) {
            LeadingIconTab(
                selected = true,
                onClick = { },
                icon = {
                    Icon(
                        Icons.Default.Inventory2,
                        stringResource(R.string.uploader_tab_works),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                text = { Text(stringResource(R.string.uploader_tab_works)) },
            )
        }

        if (countText != null) {
            Text(
                text = countText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 32.dp),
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

// 可按需抽到 ui/component 与 PackDetailHeader 共用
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
