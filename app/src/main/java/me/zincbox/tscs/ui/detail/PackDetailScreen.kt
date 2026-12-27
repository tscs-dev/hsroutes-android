package me.zincbox.tscs.ui.detail

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.launch
import me.zincbox.tscs.R
import me.zincbox.tscs.core.common.GamePlatform
import me.zincbox.tscs.core.common.chooseBilingual
import me.zincbox.tscs.core.database.DownloadStatus
import me.zincbox.tscs.core.database.InstallMode
import me.zincbox.tscs.core.log.AppLog
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.domain.model.DownloadStep
import me.zincbox.tscs.ui.component.BadgeStatus
import me.zincbox.tscs.ui.component.MessageBanner
import me.zincbox.tscs.ui.component.ZoomImageDialog
import me.zincbox.tscs.ui.component.richtext.HtmlRichText
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun PackDetailScreen(
    identifier: String,
    configurator: WebViewConfigurator,
    onExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    onUploaderClick: ((String) -> Unit)? = null,
    onNavigateToTrainSwitch: (() -> Unit)? = null,
    onRequestFullReload: (() -> Unit)? = null,
    viewModel: PackDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(identifier) { viewModel.loadPack(identifier) }
    val state by viewModel.state.collectAsState()
    val downloadOverlay by viewModel.downloadOverlay.collectAsState()
    val uninstallConfirm by viewModel.uninstallConfirm.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val storagePermissionPrompt by viewModel.storagePermissionPrompt.collectAsState()
    val storagePermissionMessage = stringResource(R.string.splash_permission_storage_desc)
    val openSettingsLabel = stringResource(R.string.common_btn_open_settings)

    LaunchedEffect(storagePermissionPrompt) {
        if (!storagePermissionPrompt) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = storagePermissionMessage,
            actionLabel = openSettingsLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        viewModel.consumeStoragePermissionPrompt()
        if (result == SnackbarResult.ActionPerformed) {
            openStoragePermissionSettings(context)
        }
    }

    val currentState = state
    val detailError = currentState.detailError
    var versionPickerPlatform by remember { mutableStateOf<GamePlatform?>(null) }
    var zoomMediaUrl by remember { mutableStateOf<String?>(null) }
    var showComments by rememberSaveable { mutableStateOf(false) }

    val isBatteryRestricted = remember(context) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    // Zoom image dialog (lightbox)
    zoomMediaUrl?.let { url ->
        ZoomImageDialog(url = url, onDismiss = { zoomMediaUrl = null })
    }

    // Uninstall confirmation dialog
    uninstallConfirm?.let { (packId, platform) ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissUninstallConfirm() },
            title = { Text(stringResource(R.string.detail_dialog_uninstall_title)) },
            text = {
                Text(stringResource(R.string.detail_dialog_uninstall_message, packId, platform.badge))
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmUninstall(packId, platform) }) {
                    Text(stringResource(R.string.detail_btn_confirm_uninstall))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissUninstallConfirm() }) {
                    Text(stringResource(R.string.common_btn_cancel))
                }
            },
        )
    }

    // Version change confirmation dialog
    (downloadOverlay as? DownloadOverlayState.VersionConfirm)?.let { overlay ->
        val action = overlay.confirmation
        AlertDialog(
            onDismissRequest = { viewModel.dismissVersionChangeConfirm(overlay) },
            title = { Text(stringResource(R.string.detail_dialog_version_change_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.detail_dialog_version_change_message,
                        action.installedVersion.toString(),
                        action.targetVersion,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmVersionChange(overlay) }) {
                    Text(stringResource(R.string.detail_btn_confirm_version_change))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissVersionChangeConfirm(overlay) }) {
                    Text(stringResource(R.string.common_btn_cancel))
                }
            },
        )
    }

    when (val overlay = downloadOverlay) {
        is DownloadOverlayState.WebStep -> {
            val step = overlay.step
            key(overlay.plan, overlay.stepIndex) {
                val onDownloadIntercepted:
                    ((String, String?, String?, String?) -> Unit)? =
                    if (step.acceptsDownloadTriggers) {
                        { url, cookie, referer, userAgent ->
                            viewModel.onWebDownloadIntercepted(
                                overlay, url, cookie, referer, userAgent,
                            )
                        }
                    } else {
                        null
                    }
                val onContinueRequested: (() -> Unit)? =
                    if (step.acceptsContinueLink) {
                        { viewModel.continueDownloadFlow(overlay) }
                    } else {
                        null
                    }
                PreDownloadWebSheet(
                    url = step.url,
                    configurator = configurator,
                    presentation = step.presentation,
                    onDownloadIntercepted = onDownloadIntercepted,
                    showContinueButton = (step as? DownloadStep.Notice)?.showContinueButton == true,
                    onContinueRequested = onContinueRequested,
                    onDismiss = { viewModel.dismissDownloadOverlay(overlay) },
                    onExternalUrl = onExternalUrl,
                )
            }
        }
        is DownloadOverlayState.BrowseOnly -> {
            key(overlay.url) {
                PreDownloadWebSheet(
                    url = overlay.url,
                    configurator = configurator,
                    onDismiss = { viewModel.dismissDownloadOverlay(overlay) },
                    onExternalUrl = onExternalUrl,
                )
            }
        }
        else -> Unit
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
        chooseBilingual(pack.nameLo, pack.nameEn, currentState.preferEnglish)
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
    val ugcWebUrl = currentState.ugcWebUrl
    if (showComments && ugcWebUrl != null) {
        UgcCommentsScreen(
            packName = name,
            url = ugcWebUrl,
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
                Text(stringResource(R.string.detail_empty_not_found), style = MaterialTheme.typography.bodyLarge)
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
    val ugcAvailable = ugcWebUrl != null

    val uploaderName = uploader?.let {
        chooseBilingual(it.nameLo, it.nameEn, currentState.preferEnglish)
    }
    val platformBadges = remember(currentState.platformStates) {
        currentState.platformStates.map { (platform, ps) ->
            val status = when {
                ps.downloadTask?.status in setOf(
                    DownloadStatus.PENDING,
                    DownloadStatus.QUEUED,
                    DownloadStatus.RUNNING,
                    DownloadStatus.VERIFYING,
                ) -> BadgeStatus.DOWNLOADING
                ps.hasUpdate -> BadgeStatus.HAS_UPDATE
                ps.installedVersion != null -> BadgeStatus.INSTALLED_LATEST
                else -> BadgeStatus.NOT_INSTALLED
            }
            platform to status
        }
    }
    val sortedPlatforms = remember(currentState.platformStates, currentState.effectivePlatform) {
        currentState.platformStates.keys.sortedByDescending {
            if (it == currentState.effectivePlatform) 1 else 0
        }
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            PackDetailTopBar(
                title = name,
                thumbnailUrl = pack.thumbnail,
                thumbnailLqKey = pack.thumbnailLq,
                expandedHeight = expandedHeight,
                collapsedHeight = collapsedHeight,
                scrollBehavior = scrollBehavior,
                onNavigateBack = onNavigateBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        var viewportHeightPx by remember { mutableIntStateOf(0) }
        var downloadContentTopY by remember { mutableIntStateOf(-1) }
        var tabRowHeightPx by remember { mutableIntStateOf(0) }
        val topSpacerPx = with(density) { DownloadSectionTopSpacer.roundToPx() }

        val showBottomSticky by remember {
            derivedStateOf {
                (viewportHeightPx == 0 || tabRowHeightPx == 0 || downloadContentTopY < 0)
                        || (downloadContentTopY + topSpacerPx + tabRowHeightPx > scrollState.value + viewportHeightPx)
            }
        }

        fun doScrollToBottom() {
            if (downloadContentTopY < 0) return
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
                // ── Header (author / title / badges / metadata) ─────
                PackDetailHeader(
                    name = name,
                    identifier = pack.identifier,
                    preferEnglish = currentState.preferEnglish,
                    originLo = pack.originLo,
                    originEn = pack.originEn,
                    originEmail = currentState.detailResponse?.originEmail ?: "",
                    uploaderId = pack.uploader,
                    uploaderName = uploaderName,
                    uploaderHomepage = uploader?.homepage ?: "",
                    originHomepage = currentState.detailResponse?.originHomepage ?: "",
                    packHomepage = currentState.homepage,
                    timestamp = pack.timestamp,
                    viewCount = ugcPop?.view?.toString(),
                    downloadCount = ugcPop?.download?.toString(),
                    platformBadges = platformBadges,
                    effectivePlatform = currentState.effectivePlatform,
                    onUploaderClick = onUploaderClick,
                    onExternalUrl = onExternalUrl,
                )

                // ── Description content ─────────────────────────────
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(24.dp))
                    if (currentState.isDetailLoading && currentState.descriptionHtml == null) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (detailError != null) {
                        MessageBanner(
                            icon = Icons.Outlined.ErrorOutline,
                            message = detailError,
                            action = {
                                TextButton(onClick = { viewModel.retryDetail() }) {
                                    Text(stringResource(R.string.common_btn_retry))
                                }
                            },
                        )
                    } else if (!currentState.descriptionHtml.isNullOrBlank()) {
                        SelectionContainer {
                            HtmlRichText(
                                html = currentState.descriptionHtml,
                                onLinkClick = onExternalUrl,
                                onImageClick = { zoomMediaUrl = it },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // ── Download content ────────────────────────────────
                PackDetailDownloadSection(
                    minHeight = downloadSectionMinHeight,
                    ugcAvailable = ugcAvailable,
                    isOffline = currentState.isOffline,
                    onDownloadClick = { doScrollToBottom() },
                    onCommentsClick = { showComments = true },
                    onRequestFullReload = onRequestFullReload,
                    onTabRowHeightChanged = { tabRowHeightPx = it },
                    modifier = Modifier.onGloballyPositioned {
                        downloadContentTopY = it.positionInParent().y.roundToInt()
                    },
                ) {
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

            // ── Bottom overlay tab row ──────────────────────────────
            if (showBottomSticky) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    DetailTabRow(
                        ugcAvailable = ugcAvailable,
                        onDownloadClick = { doScrollToBottom() },
                        onCommentsClick = { showComments = true },
                        isDownloadSelected = false,
                        modifier = Modifier.onSizeChanged {
                            if (it.height > 0) tabRowHeightPx = it.height
                        },
                    )
                }
            }
        }
    }
}

private fun openStoragePermissionSettings(context: Context) {
    val packageUri = "package:${context.packageName}".toUri()
    val primaryIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
    }
    try {
        context.startActivity(primaryIntent)
    } catch (e: Exception) {
        AppLog.logger("PackDetailScreen").warn("Failed to open storage settings", e)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
            } catch (fallback: Exception) {
                AppLog.logger("PackDetailScreen").warn("Failed to open app details settings", fallback)
            }
        }
    }
}
