package me.zincbox.tscs.ui.splash

import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.domain.model.ChecklistPhase
import me.zincbox.tscs.domain.model.TaskStatus

@Composable
fun SplashChecklistScreen(
    onNavigateToMain: () -> Unit,
    viewModel: SplashChecklistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        viewModel.navigationEvent.collect { target ->
            when (target) {
                is NavigationTarget.Main -> onNavigateToMain()
            }
        }
    }

    LaunchedEffect(state.phase) {
        if (state.phase in setOf(
                ChecklistPhase.FAILED,
                ChecklistPhase.PERMISSION_STORAGE,
                ChecklistPhase.PERMISSION_NOTIFICATION,
                ChecklistPhase.UPDATE_AVAILABLE,
            )
        ) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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
        if (results.values.all { it }) {
            viewModel.onPermissionGranted()
        }
    }

    val activity = context as? android.app.Activity
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldShowRationale = Build.VERSION.SDK_INT >= 33 && activity != null && activity.shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS)
        viewModel.onNotificationPermissionResult(granted, shouldShowRationale)
    }

    val notificationSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            viewModel.onNotificationPermissionResult(granted, shouldShowRationale = false)
        }
    }

    // ── Progress calculation ──────────────────────────────────────

    val completedCount = remember(state.tasks) {
        state.tasks.count { it.status == TaskStatus.SUCCESS || it.status == TaskStatus.WARNING }
    }
    val totalCount = state.tasks.size.coerceAtLeast(1)
    val animatedProgress by animateFloatAsState(
        targetValue = completedCount.toFloat() / totalCount.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "checklist_progress",
    )

    // ── Sheet visibility ──────────────────────────────────────────

    val showSheet = state.phase == ChecklistPhase.PERMISSION_STORAGE
            || state.phase == ChecklistPhase.PERMISSION_NOTIFICATION
            || state.phase == ChecklistPhase.FAILED
            || state.phase == ChecklistPhase.UPDATE_AVAILABLE

    // ── Layout ────────────────────────────────────────────────────

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            AnimatedVisibility(
                visible = showSheet,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
            ) {
                SplashActionBottomSheet(
                    phase = state.phase,
                    hasOfflineSnapshot = state.hasOfflineSnapshot,
                    notificationDeniedPermanently = state.notificationDeniedPermanently,
                    pendingUpdate = state.pendingUpdate,
                    updateNonDismissable = state.updateNonDismissable,
                    onGrantPermission = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (Build.VERSION.SDK_INT >= 30) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                "package:${context.packageName}".toUri()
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
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenNotificationSettings = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        notificationSettingsLauncher.launch(intent)
                    },
                    onSkipNotificationPermission = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onSkipNotificationPermission()
                    },
                    onRetryFailed = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onRetryFailed()
                    },
                    onEnterOffline = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onEnterOffline()
                    },
                    onUpdateDismissed = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onUpdateDismissed()
                    },
                )
            }
        }
    ) { innerPadding ->
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier.padding(bottom = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SplashHeroHeader()
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .padding(end = 24.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(20.dp))
                Spacer(Modifier.height(96.dp))
                SplashHeroHeader()
                Spacer(Modifier.height(28.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChecklistItems(state)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
