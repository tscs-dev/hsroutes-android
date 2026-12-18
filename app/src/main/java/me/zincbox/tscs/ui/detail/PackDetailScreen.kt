package me.zincbox.tscs.ui.detail

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LeadingIconTab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.request.ImageRequest
import coil3.request.crossfade
import android.os.PowerManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalWindowInfo
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.core.webview.UgcChildWindowCallbacks
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.core.webview.WebViewScenario
import me.zincbox.tscs.ui.component.AuthorAvatarChip
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.ClickableMetadataRow
import me.zincbox.tscs.ui.component.MetadataRow
import me.zincbox.tscs.ui.component.PlatformBadge
import me.zincbox.tscs.ui.component.ShimmerAsyncImage
import me.zincbox.tscs.ui.component.richtext.HtmlRichText
import me.zincbox.tscs.ui.theme.AppBarTeal
import me.zincbox.tscs.ui.theme.OnAppBarTeal
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TAB_DOWNLOAD = 0

@Composable
fun PackDetailScreen(
    identifier: String,
    configurator: WebViewConfigurator,
    onExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    onPackClick: ((String) -> Unit)? = null,
    onUploaderClick: ((String) -> Unit)? = null,
    onNavigateToTrainSwitch: (() -> Unit)? = null,
    onRequestFullReload: (() -> Unit)? = null,
    viewModel: PackDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(identifier) { viewModel.loadPack(identifier) }
    val state by viewModel.state.collectAsState()
    val webSheetAction by viewModel.webSheetAction.collectAsState()
    val uninstallConfirm by viewModel.uninstallConfirm.collectAsState()
    val versionChangeConfirm by viewModel.versionChangeConfirm.collectAsState()

    val currentState = state
    var versionPickerPlatform by remember { mutableStateOf<GamePlatform?>(null) }
    var zoomMediaUrl by remember { mutableStateOf<String?>(null) }
    var showComments by rememberSaveable { mutableStateOf(false) }

    val batteryContext = LocalContext.current
    val isBatteryRestricted = remember(batteryContext) {
        val pm = batteryContext.getSystemService(PowerManager::class.java)
        pm != null && !pm.isIgnoringBatteryOptimizations(batteryContext.packageName)
    }

    // Zoom image dialog (lightbox)
    zoomMediaUrl?.let { url ->
        me.zincbox.tscs.ui.component.ZoomImageDialog(url = url, onDismiss = { zoomMediaUrl = null })
    }

    // Uninstall confirmation dialog
    uninstallConfirm?.let { (packId, platform) ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissUninstallConfirm() },
            title = { Text(stringResource(R.string.dialog_uninstall_title)) },
            text = {
                Text(stringResource(R.string.dialog_uninstall_message, packId, platform.badge))
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmUninstall(packId, platform) }) {
                    Text(stringResource(R.string.btn_confirm_uninstall))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissUninstallConfirm() }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            },
        )
    }

    // Version change confirmation dialog
    versionChangeConfirm?.let { action ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissVersionChangeConfirm() },
            title = { Text(stringResource(R.string.dialog_version_change_title)) },
            text = {
                Text(stringResource(
                    R.string.dialog_version_change_message,
                    action.installedVersion.toString(),
                    action.targetVersion,
                ))
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmVersionChange() }) {
                    Text(stringResource(R.string.btn_confirm_version_change))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissVersionChangeConfirm() }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            },
        )
    }

    // PreDownload WebView sheet
    webSheetAction?.let { action ->
        PreDownloadWebSheet(
            url = action.url,
            mode = action.mode,
            params = action.params,
            showContinueButton = action.showContinueButton,
            configurator = configurator,
            onDownloadIntercepted = { url, cookie, referer, ua ->
                viewModel.enqueueFromWebIntercept(action.params, url, cookie, referer, ua)
            },
            onContinueDownload = { params -> viewModel.enqueueDownload(params) },
            onDismiss = { viewModel.dismissWebSheet() },
            onExternalUrl = onExternalUrl,
        )
    }

    // Version picker sheet
    versionPickerPlatform?.let { platform ->
        val pState = currentState.platformStates[platform]
        if (pState != null) {
            VersionPickerSheet(
                platform = platform,
                files = pState.allFiles,
                installedVersion = pState.installedVersion,
                onSelect = { file ->
                    versionPickerPlatform = null
                    viewModel.startDownload(platform, file, InstallMode.INSTALL)
                },
                onDismiss = { versionPickerPlatform = null },
            )
        }
    }

    val pack = currentState.catalogPack
    val name = if (pack != null) {
        if (currentState.preferEnglish && pack.nameEn.isNotBlank()) pack.nameEn else pack.nameLo
    } else ""

    // Declare scroll-related state BEFORE the showComments early-return so
    // they stay in the composition tree and preserve positions across
    // detail <-> comments transitions.
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val expandedHeight = 220.dp
    val collapsedHeight = TopAppBarDefaults.LargeAppBarCollapsedHeight
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
    )

    // ── Full-screen comments ───────────────────────────────────────
    if (showComments && currentState.ugcWebUrl != null) {
        BackHandler { showComments = false }
        UgcCommentsScreen(
            packName = name,
            url = currentState.ugcWebUrl,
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

    val density = LocalDensity.current
    val screenHeightDp = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val statusBarHeight = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBarHeight = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val downloadSectionMinHeight = screenHeightDp - collapsedHeight - navBarHeight - statusBarHeight
    val ugcAvailable = currentState.ugcWebUrl != null

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val fraction = scrollBehavior.state.collapsedFraction

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppBarTeal),
            ) {
                // Image layer — shrinks and fades as the user scrolls
                val hasImage = pack.thumbnail.isNotBlank()
                val imageModel = if (hasImage) {
                    ImageRequest.Builder(LocalContext.current)
                        .data(pack.thumbnail)
                        .placeholderMemoryCacheKey(pack.thumbnailLq.ifBlank { null })
                        .crossfade(true)
                        .build()
                } else null

                ShimmerAsyncImage(
                    model = imageModel,
                    contentDescription = name,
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
                        name,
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
                        actionIconContentColor = Color.Unspecified
                    ),
                )
            }
        },
    ) { innerPadding ->
        var viewportHeightPx by remember { mutableIntStateOf(0) }
        var downloadContentTopY by remember { mutableIntStateOf(-1) }
        var tabRowHeightPx by remember { mutableIntStateOf(0) }
        val topSpacerPx = with(density) { 8.dp.roundToPx() }

        val showBottomSticky by remember {
            derivedStateOf {
                if (viewportHeightPx == 0 || tabRowHeightPx == 0 || downloadContentTopY < 0) {
                    true
                } else {
                    downloadContentTopY + topSpacerPx + tabRowHeightPx >
                            scrollState.value + viewportHeightPx
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .onSizeChanged { viewportHeightPx = it.height },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
            ) {
                // ── Author avatar row ───────────────────────────────
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                    val hasOrigin = pack.originLo.isNotBlank() || pack.originEn.isNotBlank()
                    val originName = if (currentState.preferEnglish && pack.originEn.isNotBlank())
                        pack.originEn else pack.originLo
                    val uploaderName = uploader?.let {
                        if (currentState.preferEnglish && it.nameEn.isNotBlank()) it.nameEn else it.nameLo
                    }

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
                                        { click(pack.uploader) }
                                    },
                                )
                            }
                        }
                    } else if (uploaderName != null) {
                        AuthorAvatarChip(
                            name = uploaderName,
                            role = stringResource(R.string.role_original_author),
                            onClick = onUploaderClick?.let { click ->
                                { click(pack.uploader) }
                            },
                        )
                    }
                }

                // ── Title / badges / metadata ───────────────────────
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(8.dp))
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

                        if (pack.timestamp > 0) {
                            val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(pack.timestamp * 1000))
                            Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for ((platform, _) in currentState.platformStates) {
                                val pBadge = currentState.platformStates[platform]?.let { ps ->
                                    when {
                                        ps.downloadTask?.status in setOf(DownloadStatus.PENDING, DownloadStatus.QUEUED, DownloadStatus.RUNNING, DownloadStatus.VERIFYING) -> BadgeStatus.DOWNLOADING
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

                    Spacer(Modifier.height(8.dp))
                    MetadataRow(stringResource(R.string.detail_label_id), pack.identifier)
                    val originEmail = currentState.detailResponse?.originEmail ?: ""
                    if (originEmail.isNotBlank()) {
                        MetadataRow(stringResource(R.string.detail_label_origin_contact), originEmail)
                        if (pack.uploader.isNotBlank()) {
                            MetadataRow(stringResource(R.string.detail_label_repost_contact), pack.uploader)
                        }
                    } else if (pack.uploader.isNotBlank()) {
                        MetadataRow(stringResource(R.string.detail_label_contact), pack.uploader)
                    }
                    val packHomepage = currentState.homepage
                    val uploaderHomepage = uploader?.homepage ?: ""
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

                // ── Description content ─────────────────────────────
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(24.dp))
                    if (currentState.isDetailLoading && currentState.descriptionHtml == null) {
                        Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        if (!currentState.descriptionHtml.isNullOrBlank()) {
                            HtmlRichText(
                                html = currentState.descriptionHtml!!,
                                onLinkClick = onExternalUrl,
                                onImageClick = { zoomMediaUrl = it },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // ── Download content ────────────────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = downloadSectionMinHeight)
                        .onGloballyPositioned {
                            downloadContentTopY = it.positionInParent().y.roundToInt()
                        },
                ) {
                    Spacer(Modifier.height(8.dp))

                    DetailTabRow(
                        ugcAvailable = ugcAvailable,
                        onDownloadClick = { },
                        onCommentsClick = { showComments = true },
                        isDownloadSelected = true,
                        modifier = Modifier.onSizeChanged {
                            if (it.height > 0) tabRowHeightPx = it.height
                        },
                    )

                    Spacer(Modifier.height(12.dp))

                    if (currentState.isOffline) {
                        androidx.compose.material3.Card(
                            colors = androidx.compose.material3.CardDefaults.cardColors(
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
                                    stringResource(R.string.detail_offline_no_download),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                if (onRequestFullReload != null) {
                                    TextButton(onClick = onRequestFullReload) {
                                        Text(stringResource(R.string.settings_refresh_data))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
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
                                detectedPlatform = currentState.effectivePlatform,
                                isBatteryRestricted = isBatteryRestricted,
                                onDownload = {
                                    viewModel.startDownload(platform, pState.latestFile, InstallMode.INSTALL)
                                },
                                onUpdate = {
                                    viewModel.startDownload(platform, pState.latestFile, InstallMode.UPDATE)
                                },
                                onUninstall = {
                                    viewModel.requestUninstall(currentState.identifier, platform)
                                },
                                onCancel = {
                                    viewModel.cancelDownload(currentState.identifier, platform)
                                },
                                onPause = {
                                    viewModel.pauseTask(currentState.identifier, platform)
                                },
                                onResume = {
                                    viewModel.resumeTask(currentState.identifier, platform)
                                },
                                onRetry = {
                                    viewModel.retryTask(currentState.identifier, platform)
                                },
                                onVersionPicker = { versionPickerPlatform = platform },
                                onSwitchTrain = { onNavigateToTrainSwitch?.invoke() },
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }

            // ── Bottom overlay tab row ──────────────────────────────
            if (showBottomSticky) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    DetailTabRow(
                        ugcAvailable = ugcAvailable,
                        onDownloadClick = {
                            if (downloadContentTopY < 0) return@DetailTabRow
                            coroutineScope.launch {
                                val targetY = (downloadContentTopY + topSpacerPx)
                                    .coerceIn(0, scrollState.maxValue.coerceAtLeast(0))
                                val speedPxPerSec = with(density) { 1800.dp.toPx() }
                                val durationMs = (abs(targetY - scrollState.value) / speedPxPerSec * 1000f)
                                    .roundToInt()
                                    .coerceIn(450, 900)

                                // Collapse the top app bar smoothly alongside the scroll
                                launch {
                                    animate(
                                        initialValue = scrollBehavior.state.heightOffset,
                                        targetValue = scrollBehavior.state.heightOffsetLimit,
                                        animationSpec = tween(
                                            durationMillis = durationMs.coerceAtMost(600),
                                            easing = FastOutSlowInEasing,
                                        ),
                                    ) { value, _ ->
                                        scrollBehavior.state.heightOffset = value
                                    }
                                }
                                scrollState.animateScrollTo(
                                    value = targetY,
                                    animationSpec = tween(
                                        durationMillis = durationMs,
                                        easing = FastOutSlowInEasing,
                                    ),
                                )
                            }
                        },
                        onCommentsClick = { showComments = true },
                        isDownloadSelected = false,
                        modifier = Modifier.onSizeChanged {
                            if (it.height > 0) tabRowHeightPx = it.height
                        },
                    )
                }
            }
        }
    } // Scaffold content
}


/** Full-screen UGC comments page with two-line AppBar. */
@Composable
private fun UgcCommentsScreen(
    packName: String,
    url: String,
    configurator: WebViewConfigurator,
    onBack: () -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var oauthChildWebView by remember { mutableStateOf<WebView?>(null) }
    val extraHeaders = remember { configurator.buildExtraHeaders() }
    val childCallbacks = remember {
        object : UgcChildWindowCallbacks {
            override fun onChildWindowCreated(childWebView: WebView) {
                oauthChildWebView = childWebView
            }
            override fun onChildWindowClosed(childWebView: WebView) {
                oauthChildWebView = null
                childWebView.stopLoading()
                childWebView.destroy()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            stringResource(R.string.comments_header),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            packName,
                            style = MaterialTheme.typography.bodySmall,
                            color = OnAppBarTeal.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AppBarTeal,
                    titleContentColor = OnAppBarTeal,
                    navigationIconContentColor = OnAppBarTeal,
                ),
            )
        },
    ) { innerPadding ->
        AndroidView(
            factory = { context ->
                val webView = WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    configurator.configure(
                        webView = this,
                        scenario = WebViewScenario.UGC_COMMENT,
                        ugcChildWindowCallbacks = childCallbacks,
                    )
                    webViewRef = this
                }
                androidx.swiperefreshlayout.widget.SwipeRefreshLayout(context).apply {
                    webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                        isEnabled = scrollY == 0
                    }
                    setOnRefreshListener {
                        webView.reload()
                        isRefreshing = false
                    }
                    addView(webView)
                }.also {
                    webView.loadUrl(url, extraHeaders)
                }
            },
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        )
    }

    // OAuth child window dialog
    val child = oauthChildWebView
    if (child != null) {
        OAuthChildDialog(
            childWebView = child,
            onDismiss = {
                oauthChildWebView = null
                child.stopLoading()
                child.destroy()
                webViewRef?.reload()
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            oauthChildWebView?.apply { stopLoading(); destroy() }
            webViewRef?.apply { stopLoading(); destroy() }
        }
    }
}

/** Shared tab row used both inline and as the bottom-sticky overlay. */
@Composable
private fun DetailTabRow(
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
            icon = { Icon(
                Icons.Default.Inventory2,
                stringResource(R.string.tab_download),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            ) },
            text = { Text(stringResource(R.string.tab_download)) },
        )
        if (ugcAvailable) {
            LeadingIconTab(
                selected = false,
                onClick = onCommentsClick,
                icon = { Icon(
                    Icons.AutoMirrored.Default.Comment,
                    stringResource(R.string.tab_comments),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                ) },
                text = { Text(stringResource(R.string.tab_comments)) },
            )
        }
    }
}

/** Full-screen dialog hosting the OAuth child WebView (e.g. GitHub login via Utterances). */
@Composable
private fun OAuthChildDialog(
    childWebView: WebView,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.oauth_dialog_title)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
                        }
                    },
                )
            },
        ) { innerPadding ->
            AndroidView(
                factory = { childWebView },
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize(),
            )
        }
    }
}
