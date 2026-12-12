package me.zincbox.tscs.ui.uploader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LeadingIconTab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import me.zincbox.tscs.R
import me.zincbox.tscs.core.webview.WebViewConfigurator
import me.zincbox.tscs.ui.component.AVATAR_PALETTE
import me.zincbox.tscs.ui.component.ClickableMetadataRow
import me.zincbox.tscs.ui.component.MetadataRow
import me.zincbox.tscs.ui.component.PackCard
import me.zincbox.tscs.ui.component.RichContentRenderer
import me.zincbox.tscs.ui.component.avatarColorIndex
import me.zincbox.tscs.ui.component.deriveInitials
import me.zincbox.tscs.ui.theme.AppBarTeal
import me.zincbox.tscs.ui.theme.OnAppBarTeal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploaderProfilePane(
    email: String,
    configurator: WebViewConfigurator,
    onExternalUrl: (String) -> Unit,
    onNavigateBack: (() -> Unit)? = null,
    onPackClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: UploaderProfileViewModel = hiltViewModel(),
) {
    LaunchedEffect(email) { viewModel.loadUploader(email) }
    val state by viewModel.state.collectAsState()

    val uploader = state.uploader
    val displayName = if (uploader != null) {
        if (state.preferEnglish && uploader.nameEn.isNotBlank()) uploader.nameEn else uploader.nameLo
    } else email

    var zoomMediaUrl by remember { mutableStateOf<String?>(null) }

    zoomMediaUrl?.let { url ->
        me.zincbox.tscs.ui.detail.ZoomMediaDialog(url = url, onDismiss = { zoomMediaUrl = null })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        displayName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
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
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            // ── Header: avatar row + name + metadata ───────────────
            item(key = "header", contentType = "header") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    // Row 1: Avatar (left) ←→ works count (right, bottom-aligned)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        val initials = remember(displayName) { deriveInitials(displayName) }
                        val bgColor = remember(displayName) { AVATAR_PALETTE[avatarColorIndex(displayName)] }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(bgColor),
                        ) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        Text(
                            text = stringResource(R.string.uploader_works_count, state.worksCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }

                    // Row 2: Name
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    // Row 3: Metadata table
                    Spacer(Modifier.height(8.dp))
                    MetadataRow(
                        label = stringResource(R.string.uploader_label_email),
                        value = email,
                    )
                    val homepage = uploader?.homepage ?: ""
                    if (homepage.isNotBlank()) {
                        ClickableMetadataRow(
                            label = stringResource(R.string.uploader_label_homepage),
                            value = homepage,
                            onClick = { onExternalUrl(homepage) },
                        )
                    }
                }
            }

            // ── Description (rich HTML) ────────────────────────────
            item(key = "description", contentType = "description") {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    if (state.isLoading && state.descriptionHtml == null) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    } else {
                        RichContentRenderer(
                            html = state.descriptionHtml,
                            configurator = configurator,
                            onExternalUrl = onExternalUrl,
                            onZoomMedia = { zoomMediaUrl = it },
                        )
                    }
                }
            }

            // ── Sticky tab row (visual pin) ────────────────────────
            stickyHeader(key = "tab", contentType = "tab") {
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
                        icon = { Icon(
                            Icons.Default.Inventory2,
                            stringResource(R.string.tab_works),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) },
                        text = { Text(stringResource(R.string.tab_works)) },
                    )
                }
            }

            // ── Works list ─────────────────────────────────────────
            if (state.works.isEmpty() && !state.isLoading) {
                item(key = "empty", contentType = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.uploader_no_works),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(
                items = state.works,
                key = { it.catalog.identifier },
                contentType = { "pack" },
            ) { pack ->
                PackCard(
                    pack = pack,
                    effectivePlatform = state.effectivePlatform,
                    preferEnglish = state.preferEnglish,
                    onClick = { onPackClick?.invoke(pack.catalog.identifier) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }
}
