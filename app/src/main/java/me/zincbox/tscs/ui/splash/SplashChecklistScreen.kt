package me.zincbox.tscs.ui.splash

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.zincbox.tscs.domain.model.ChecklistPhase

@Composable
fun SplashChecklistScreen(
    onNavigateToMain: () -> Unit,
    viewModel: SplashChecklistViewModel = hiltViewModel(),
) {
    // 若项目中未引入 lifecycle-runtime-compose，可换回 collectAsState()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity

    LaunchedEffect(Unit) {
        viewModel.navigationEvent.collect { target ->
            when (target) {
                is NavigationTarget.Main -> onNavigateToMain()
            }
        }
    }

    // ── Permission launchers ──────────────────────────────────────

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            viewModel.onPermissionGranted()
        }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.isEmpty()) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.onStoragePermissionResult(granted = true, shouldShowRationale = false)
            }
            return@rememberLauncherForActivityResult
        }
        if (results.values.all { it }) {
            viewModel.onStoragePermissionResult(granted = true, shouldShowRationale = false)
        } else if (activity != null) {
            val shouldShowRationale =
                activity.shouldShowRequestPermissionRationale(Manifest.permission.READ_EXTERNAL_STORAGE) ||
                    activity.shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            viewModel.onStoragePermissionResult(granted = false, shouldShowRationale = shouldShowRationale)
        }
    }

    val storageSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.onPermissionGranted()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldShowRationale = Build.VERSION.SDK_INT >= 33 &&
                activity != null &&
                activity.shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS)
        viewModel.onNotificationPermissionResult(granted, shouldShowRationale)
    }

    val notificationSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            viewModel.onNotificationPermissionResult(granted, shouldShowRationale = false)
        }
    }

    // ── Sheet visibility & ambient daylight glow ──────────────────

    val showSheet = state.phase == ChecklistPhase.PERMISSION_STORAGE ||
            state.phase == ChecklistPhase.PERMISSION_NOTIFICATION ||
            state.phase == ChecklistPhase.FAILED ||
            state.phase == ChecklistPhase.UPDATE_AVAILABLE

    val ambientGlowColor by animateColorAsState(
        targetValue = when (state.phase) {
            ChecklistPhase.FAILED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.16f)
            ChecklistPhase.UPDATE_AVAILABLE -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.16f)
            else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f)
        },
        animationSpec = tween(durationMillis = 600),
        label = "ambient_daylight_glow",
    )

    val topSpacer by animateDpAsState(
        targetValue = if (showSheet) 24.dp else 72.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "elastic_top_spacer",
    )

    // ── Layout ────────────────────────────────────────────────────

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            AnimatedVisibility(
                visible = showSheet,
                enter = fadeIn(tween(220)) + expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    expandFrom = Alignment.Bottom,
                ),
                exit = fadeOut(tween(180)) + shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    shrinkTowards = Alignment.Bottom,
                ),
            ) {
                SplashActionBottomSheet(
                    phase = state.phase,
                    hasOfflineSnapshot = state.hasOfflineSnapshot,
                    notificationDeniedPermanently = state.notificationDeniedPermanently,
                    storageDeniedPermanently = state.storageDeniedPermanently,
                    pendingUpdate = state.pendingUpdate,
                    updateNonDismissable = state.updateNonDismissable,
                    onGrantPermission = {
                        if (Build.VERSION.SDK_INT >= 30) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                "package:${context.packageName}".toUri(),
                            )
                            permissionLauncher.launch(intent)
                        } else {
                            legacyPermissionLauncher.launch(
                                arrayOf(
                                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                )
                            )
                        }
                    },
                    onGrantNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenNotificationSettings = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        notificationSettingsLauncher.launch(intent)
                    },
                    onOpenStorageSettings = {
                        if (Build.VERSION.SDK_INT < 30) {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                "package:${context.packageName}".toUri(),
                            )
                            storageSettingsLauncher.launch(intent)
                        }
                    },
                    onSkipNotificationPermission = {
                        viewModel.onSkipNotificationPermission()
                    },
                    onRetryFailed = {
                        viewModel.onRetryFailed()
                    },
                    onEnterOffline = {
                        viewModel.onEnterOffline()
                    },
                    onUpdateDismissed = {
                        viewModel.onUpdateDismissed()
                    },
                )
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(ambientGlowColor, Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.10f),
                            radius = size.maxDimension * 0.85f,
                        )
                    )
                }
                .padding(innerPadding),
        ) {
            val isWideAspect = maxWidth > maxHeight
            val scrollState = rememberScrollState()

            if (isWideAspect) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier.padding(bottom = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            SplashHeroHeader(centered = true)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .padding(end = 28.dp)
                            .verticalFadingEdge(scrollState)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        Spacer(Modifier.height(16.dp))
                        ChecklistItems(state)
                        Spacer(Modifier.height(16.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                ) {
                    Spacer(Modifier.height(topSpacer))
                    SplashHeroHeader(centered = false)
                    Spacer(Modifier.height(28.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .verticalFadingEdge(scrollState)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        ChecklistItems(state)
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

/**
 * 仅在列表实际溢出可滚动的方向上，呈现极轻柔的上下边缘渐隐，
 * 避免底部 Sheet 弹出或错误日志展开时卡片被生硬截断。
 */
private fun Modifier.verticalFadingEdge(
    scrollState: ScrollState,
    fadeHeight: Dp = 14.dp,
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()

        val fadePx = fadeHeight.toPx().coerceAtMost(size.height / 2f)
        if (fadePx <= 0f) return@drawWithContent

        val topAlpha = (scrollState.value / fadePx).coerceIn(0f, 1f)
        if (topAlpha > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black.copy(alpha = 1f - topAlpha), Color.Black),
                    startY = 0f,
                    endY = fadePx,
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, fadePx),
                blendMode = BlendMode.DstIn,
            )
        }

        val remaining = (scrollState.maxValue - scrollState.value).coerceAtLeast(0)
        val bottomAlpha = (remaining / fadePx).coerceIn(0f, 1f)
        if (bottomAlpha > 0f) {
            val startY = size.height - fadePx
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - bottomAlpha)),
                    startY = startY,
                    endY = size.height,
                ),
                topLeft = Offset(0f, startY),
                size = Size(size.width, fadePx),
                blendMode = BlendMode.DstIn,
            )
        }
    }