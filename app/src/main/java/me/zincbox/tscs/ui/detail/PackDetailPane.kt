package me.zincbox.tscs.ui.detail

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import me.zincbox.tscs.R
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.core.webview.WebViewScenario
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.RichContentRenderer
import me.zincbox.tscs.ui.component.TscsTopAppBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PackDetailPane(
    identifier: String,
    configurator: WebViewConfigurator,
    onExternalUrl: (String) -> Unit,
    onNavigateBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: PackDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(identifier) { viewModel.loadPack(identifier) }
    val state by viewModel.state.collectAsState()

    val currentState = state
    var versionPickerPlatform by remember { mutableStateOf<GamePlatform?>(null) }
    var zoomMediaUrl by remember { mutableStateOf<String?>(null) }
    var showComments by rememberSaveable { mutableStateOf(false) }

    // Zoom media dialog
    zoomMediaUrl?.let { url ->
        ZoomMediaDialog(url = url, onDismiss = { zoomMediaUrl = null })
    }

    // Version picker sheet
    versionPickerPlatform?.let { platform ->
        val pState = currentState.platformStates[platform]
        if (pState != null) {
            VersionPickerSheet(
                platform = platform,
                files = pState.allFiles,
                installedVersion = pState.installedVersion,
                onVersionSelected = { file ->
                    versionPickerPlatform = null
                },
                onDismiss = { versionPickerPlatform = null },
            )
        }
    }

    val pack = currentState.catalogPack
    val name = if (pack != null) {
        if (currentState.preferEnglish && pack.nameEn.isNotBlank()) pack.nameEn else pack.nameLo
    } else ""

    // ── Full-screen comments ───────────────────────────────────────
    if (showComments && currentState.ugcWebUrl != null) {
        BackHandler { showComments = false }
        UgcCommentsScreen(
            title = stringResource(R.string.comments_title, name),
            url = currentState.ugcWebUrl!!,
            configurator = configurator,
            onBack = { showComments = false },
        )
        return
    }

    // ── Loading / empty state ──────────────────────────────────────
    if (pack == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (currentState.isDetailLoading) {
                CircularProgressIndicator()
            } else {
                Text(stringResource(R.string.detail_not_found), style = MaterialTheme.typography.bodyLarge)
            }
        }
        return
    }

    val uploader = currentState.uploader
    val ugcPop = currentState.ugcPop

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        // Header image with ghost back button
        Box {
            AsyncImage(
                model = pack.thumbnail,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            if (onNavigateBack != null) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                color = Color.Black.copy(alpha = 0.4f),
                                shape = CircleShape,
                            ),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            // Title + badges
            Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ugcPop != null) {
                    Icon(Icons.Default.Visibility, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(" ${ugcPop.view}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(12.dp))
                    Icon(Icons.Default.Download, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(" ${ugcPop.download}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(12.dp))
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((platform, _) in currentState.platformStates) {
                        val pBadge = currentState.platformStates[platform]?.let { ps ->
                            when {
                                ps.downloadTask?.status in setOf(DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.VERIFYING) -> BadgeStatus.DOWNLOADING
                                ps.hasUpdate -> BadgeStatus.HAS_UPDATE
                                ps.installedVersion != null -> BadgeStatus.INSTALLED_LATEST
                                else -> BadgeStatus.NOT_INSTALLED
                            }
                        } ?: BadgeStatus.NOT_INSTALLED
                        PlatformBadge(
                            platform = platform,
                            status = pBadge,
                            isEffective = platform == currentState.effectivePlatform,
                        )
                    }
                }
            }

            // Metadata table
            Spacer(Modifier.height(8.dp))
            MetadataRow(stringResource(R.string.detail_label_id), pack.identifier)
            if (pack.timestamp > 0) {
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(pack.timestamp * 1000))
                MetadataRow(stringResource(R.string.detail_label_updated), date)
            }
            if (uploader != null) {
                val uName = if (currentState.preferEnglish && uploader.nameEn.isNotBlank())
                    uploader.nameEn else uploader.nameLo
                MetadataRow(stringResource(R.string.detail_label_uploader), uName)
            }
            if (pack.originLo.isNotBlank() || pack.originEn.isNotBlank()) {
                val origin = if (currentState.preferEnglish && pack.originEn.isNotBlank()) pack.originEn else pack.originLo
                MetadataRow(stringResource(R.string.detail_label_origin), origin)
            }

            Spacer(Modifier.height(16.dp))

            // Platform action cards (effective platform first)
            val sortedPlatforms = currentState.platformStates.keys.sortedByDescending {
                if (it == currentState.effectivePlatform) 1 else 0
            }
            for (platform in sortedPlatforms) {
                val pState = currentState.platformStates[platform] ?: continue
                PlatformActionCard(
                    platform = platform,
                    state = pState,
                    isEffective = platform == currentState.effectivePlatform,
                    disallowSwitchTrain = currentState.disallowSwitchTrain,
                    onDownload = { },
                    onUpdate = { },
                    onUninstall = { },
                    onCancel = { },
                    onVersionPicker = { versionPickerPlatform = platform },
                    onSwitchTrain = { },
                )
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(16.dp))

            // Tabs: Description is inline, Comments opens full-screen
            PrimaryTabRow(selectedTabIndex = 0) {
                Tab(selected = true, onClick = {}, text = { Text(stringResource(R.string.tab_description)) })
                Tab(
                    selected = false,
                    onClick = {
                        if (currentState.ugcWebUrl != null) {
                            showComments = true
                        }
                    },
                    text = { Text(stringResource(R.string.tab_comments)) },
                )
            }

            Spacer(Modifier.height(8.dp))

            // Description content (always shown)
            if (currentState.isDetailLoading && currentState.descriptionHtml == null) {
                Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                RichContentRenderer(
                    html = currentState.descriptionHtml,
                    configurator = configurator,
                    onExternalUrl = onExternalUrl,
                    onZoomMedia = { zoomMediaUrl = it },
                )
            }
        }
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Full-screen UGC comments page with its own AppBar. */
@Composable
private fun UgcCommentsScreen(
    title: String,
    url: String,
    configurator: WebViewConfigurator,
    onBack: () -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val extraHeaders = remember { configurator.buildExtraHeaders() }

    Scaffold(
        topBar = {
            TscsTopAppBar(
                title = title,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    configurator.configure(webView = this, scenario = WebViewScenario.UGC_COMMENT)
                    loadUrl(url, extraHeaders)
                    webViewRef = this
                }
            },
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply { stopLoading(); destroy() }
        }
    }
}
