package com.esde.steamscraper.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.ScrapeSettings
import com.esde.steamscraper.data.model.SelectableScreenshot
import com.esde.steamscraper.data.model.SelectableTrailer
import com.esde.steamscraper.data.model.SteamRegions
import com.esde.steamscraper.data.model.SteamRomEntry
import com.esde.steamscraper.ui.theme.SteamAmber
import com.esde.steamscraper.ui.theme.SteamBlue
import com.esde.steamscraper.ui.theme.SteamGreen
import com.esde.steamscraper.ui.theme.SteamRed
import com.esde.steamscraper.ui.theme.SteamSurfaceHigh
import com.esde.steamscraper.ui.theme.SteamTextMuted

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: ScraperUiState,
    onRequestStoragePermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onToggleMetadata: (Boolean) -> Unit,
    onToggleMedia: (MediaType, Boolean) -> Unit,
    onToggleOverwrite: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleGame: (String) -> Unit,
    onSetGameRegion: (relativePath: String, regionCode: String?) -> Unit,
    onOpenMediaPicker: (SteamRomEntry) -> Unit,
    onDismissMediaPicker: () -> Unit,
    onApplyPickedScreenshot: (SelectableScreenshot) -> Unit,
    onApplyPickedTrailer: (SelectableTrailer) -> Unit,
    onSelectAll: () -> Unit,
    onSelectMissing: () -> Unit,
    onClearSelection: () -> Unit,
    onStartScrape: () -> Unit,
    onCancelScrape: () -> Unit
) {
    var togglesExpanded by rememberSaveable { mutableStateOf(true) }
    var showLogDialog by rememberSaveable { mutableStateOf(false) }
    var regionPickerEntry by remember { mutableStateOf<SteamRomEntry?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "ES-DE Steam Scraper",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${state.roms.size} .steam games · ${state.validSelectedCount} selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = SteamTextMuted
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    if (state.logs.isNotEmpty()) {
                        IconButton(onClick = { showLogDialog = true }) {
                            Icon(Icons.AutoMirrored.Filled.ListAlt, contentDescription = "Scrape log")
                        }
                    }
                    IconButton(onClick = onRefresh, enabled = !state.isScraping) {
                        Icon(Icons.Default.Refresh, contentDescription = "Rescan ROMs")
                    }
                    IconButton(onClick = onOpenSettings, enabled = !state.isScraping) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        bottomBar = {
            BottomScrapeBar(
                state = state,
                onStartScrape = onStartScrape,
                onCancelScrape = onCancelScrape,
                onOpenLog = { showLogDialog = true }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!state.hasStoragePermission) {
                item(key = "permission_banner") {
                    StoragePermissionCard(onRequestStoragePermission)
                }
            }

            item(key = "paths_card") {
                PathsSummaryCard(
                    state = state,
                    onOpenSettings = onOpenSettings
                )
            }

            item(key = "toggles_card") {
                ScrapeTogglesCard(
                    settings = state.settings,
                    expanded = togglesExpanded,
                    enabled = !state.isScraping,
                    onToggleExpand = { togglesExpanded = !togglesExpanded },
                    onToggleMetadata = onToggleMetadata,
                    onToggleMedia = onToggleMedia,
                    onToggleOverwrite = onToggleOverwrite
                )
            }

            item(key = "selection_controls") {
                SelectionControlsRow(
                    searchQuery = state.searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    onSelectAll = onSelectAll,
                    onSelectMissing = onSelectMissing,
                    onClearSelection = onClearSelection,
                    enabled = !state.isScraping
                )
            }

            if (state.isScanning) {
                item(key = "scanning_indicator") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (state.filteredRoms.isEmpty() && !state.isScanning) {
                item(key = "empty_state") {
                    EmptyGamesCard(
                        romsDirPath = state.resolvedPaths?.romsSteamDir?.path ?: "/storage/emulated/0/ROMs/steam",
                        hasSearchQuery = state.searchQuery.isNotBlank(),
                        onOpenSettings = onOpenSettings
                    )
                }
            } else {
                items(
                    items = state.filteredRoms,
                    key = { it.relativePath }
                ) { entry ->
                    GameRowCard(
                        entry = entry,
                        settings = state.settings,
                        selected = entry.relativePath in state.selectedRelativePaths,
                        enabled = !state.isScraping && entry.appId != null,
                        onToggle = { onToggleGame(entry.relativePath) },
                        onOpenRegionPicker = { regionPickerEntry = entry },
                        onOpenMediaPicker = { onOpenMediaPicker(entry) }
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showLogDialog) {
        ScrapeLogDialog(
            logs = state.logs,
            onDismiss = { showLogDialog = false }
        )
    }

    regionPickerEntry?.let { entry ->
        GameRegionPickerDialog(
            entry = entry,
            defaultRegion = state.settings.defaultRegion,
            currentOverride = state.settings.perGameRegions[entry.relativePath],
            onSelectRegion = { code ->
                onSetGameRegion(entry.relativePath, code)
                regionPickerEntry = null
            },
            onDismiss = { regionPickerEntry = null }
        )
    }

    state.mediaPicker?.let { picker ->
        MediaPickerDialog(
            picker = picker,
            onPickScreenshot = onApplyPickedScreenshot,
            onPickTrailer = onApplyPickedTrailer,
            onDismiss = onDismissMediaPicker
        )
    }
}

@Composable
private fun StoragePermissionCard(onRequest: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF332614)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = SteamAmber)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "All Files Access Required",
                    style = MaterialTheme.typography.titleSmall,
                    color = SteamAmber,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "Grant All Files Access so the scraper can read your ROMs/steam folder and write ES-DE's gamelist.xml and downloaded_media files.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = onRequest) {
                Text("Grant Storage Permission")
            }
        }
    }
}

@Composable
private fun PathsSummaryCard(
    state: ScraperUiState,
    onOpenSettings: () -> Unit
) {
    val paths = state.resolvedPaths
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = SteamBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (paths?.autoDetected == true) "ES-DE Paths (Auto-Detected)" else "ES-DE Paths",
                        style = MaterialTheme.typography.labelLarge,
                        color = SteamBlue
                    )
                }
                TextButton(
                    onClick = onOpenSettings,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("Change")
                }
            }
            Text(
                text = "ROMs: ${paths?.romsSteamDir?.path ?: "..."}",
                style = MaterialTheme.typography.bodySmall,
                color = SteamTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Media: ${paths?.mediaSteamDir?.path ?: "..."}",
                style = MaterialTheme.typography.bodySmall,
                color = SteamTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            state.statusBanner?.let { warning ->
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = SteamAmber
                )
            }
        }
    }
}

@Composable
private fun ScrapeTogglesCard(
    settings: ScrapeSettings,
    expanded: Boolean,
    enabled: Boolean,
    onToggleExpand: () -> Unit,
    onToggleMetadata: (Boolean) -> Unit,
    onToggleMedia: (MediaType, Boolean) -> Unit,
    onToggleOverwrite: (Boolean) -> Unit
) {
    val activeCount = (if (settings.scrapeMetadata) 1 else 0) + settings.enabledMediaTypes().size
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "What to Scrape ($activeCount enabled)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Toggle each metadata & media type individually",
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamTextMuted
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand"
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ToggleRow(
                        title = "Metadata (gamelist.xml)",
                        subtitle = "Name, description, rating, release date, genre, dev/pub, players",
                        checked = settings.scrapeMetadata,
                        enabled = enabled,
                        onCheckedChange = onToggleMetadata
                    )
                    for (mediaType in MediaType.entries) {
                        ToggleRow(
                            title = "${mediaType.label} (${mediaType.esDeFolder}/)",
                            subtitle = mediaType.description,
                            checked = settings.isEnabled(mediaType),
                            enabled = enabled,
                            onCheckedChange = { onToggleMedia(mediaType, it) }
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                    ToggleRow(
                        title = "Overwrite Existing Files",
                        subtitle = "Re-download & replace already scraped metadata/media",
                        checked = settings.overwriteExisting,
                        enabled = enabled,
                        onCheckedChange = onToggleOverwrite
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SteamTextMuted
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionControlsRow(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSelectAll: () -> Unit,
    onSelectMissing: () -> Unit,
    onClearSelection: () -> Unit,
    enabled: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = enabled,
            placeholder = { Text("Filter games by name or AppID...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            }
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalButton(onClick = onSelectMissing, enabled = enabled) {
                Text("Select Missing")
            }
            OutlinedButton(onClick = onSelectAll, enabled = enabled) {
                Text("Select All")
            }
            OutlinedButton(onClick = onClearSelection, enabled = enabled) {
                Text("Select None")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameRowCard(
    entry: SteamRomEntry,
    settings: ScrapeSettings,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onOpenRegionPicker: () -> Unit,
    onOpenMediaPicker: () -> Unit
) {
    val effectiveRegion = settings.regionFor(entry.relativePath)
    val isCustomRegion = settings.hasCustomRegion(entry.relativePath)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected) SteamSurfaceHigh else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onToggle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                enabled = enabled
            )

            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 64.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF0B1117))
                    .clickable(enabled = enabled, onClick = onOpenMediaPicker),
                contentAlignment = Alignment.Center
            ) {
                if (entry.coverFile != null) {
                    AsyncImage(
                        model = entry.coverFile,
                        contentDescription = entry.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Default.SportsEsports,
                        contentDescription = null,
                        tint = SteamTextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    )
                    if (entry.appId != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MediaPickerChip(
                                enabled = enabled,
                                onClick = onOpenMediaPicker
                            )
                            RegionChip(
                                regionCode = effectiveRegion,
                                isCustom = isCustomRegion,
                                enabled = enabled,
                                onClick = onOpenRegionPicker
                            )
                        }
                    }
                }
                if (entry.appId != null) {
                    Text(
                        text = "AppID: ${entry.appId} · ${entry.relativePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = entry.parseError ?: "Invalid .steam file",
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(6.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (settings.scrapeMetadata || entry.hasMetadata) {
                        StatusBadge(label = "XML", present = entry.hasMetadata)
                    }
                    for (mediaType in MediaType.entries) {
                        val present = mediaType in entry.existingMedia
                        if (settings.isEnabled(mediaType) || present) {
                            StatusBadge(label = mediaType.badge, present = present)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaPickerChip(
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Default.PhotoLibrary,
            contentDescription = "Choose screenshot or trailer",
            tint = SteamTextMuted,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = "Media",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = SteamTextMuted
        )
    }
}

@Composable
private fun MediaPickerDialog(
    picker: MediaPickerState,
    onPickScreenshot: (SelectableScreenshot) -> Unit,
    onPickTrailer: (SelectableTrailer) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = { if (!picker.isApplying) onDismiss() },
        title = {
            Column {
                Text("Choose Steam Media")
                Text(
                    text = "${picker.entry.displayName} (${picker.entry.appId}) · ${picker.regionLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SteamTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Screenshots (${picker.screenshots.size})") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Trailers (${picker.trailers.size})") }
                    )
                }

                if (picker.isLoading || picker.isApplying) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                picker.statusMessage?.let { msg ->
                    val isError = msg.contains("failed", ignoreCase = true)
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) SteamRed else SteamGreen
                    )
                }

                picker.error?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamRed
                    )
                }

                if (!picker.isLoading && picker.error == null) {
                    if (selectedTab == 0) {
                        if (picker.screenshots.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("No screenshots available on Steam", color = SteamTextMuted)
                            }
                        } else {
                            Text(
                                text = "Tap a screenshot to download it (automatically updates miximage if enabled).",
                                style = MaterialTheme.typography.bodySmall,
                                color = SteamTextMuted
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(picker.screenshots, key = { it.fullUrl }) { shot ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !picker.isApplying) {
                                                onPickScreenshot(shot)
                                            },
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1117))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                        ) {
                                            AsyncImage(
                                                model = shot.thumbnailUrl,
                                                contentDescription = "Screenshot #${shot.ordinal}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(4.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color.Black.copy(alpha = 0.72f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "#${shot.ordinal}",
                                                    fontSize = 10.sp,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (picker.trailers.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("No microtrailers available on Steam", color = SteamTextMuted)
                            }
                        } else {
                            Text(
                                text = "Tap a trailer to download its microtrailer video.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SteamTextMuted
                            )
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(picker.trailers) { trailer ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !picker.isApplying) {
                                                onPickTrailer(trailer)
                                            },
                                        colors = CardDefaults.cardColors(containerColor = SteamSurfaceHigh)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(96.dp)
                                                    .aspectRatio(16f / 9f)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xFF0B1117)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (trailer.thumbnailUrl != null) {
                                                    AsyncImage(
                                                        model = trailer.thumbnailUrl,
                                                        contentDescription = trailer.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        Icons.Default.Movie,
                                                        contentDescription = null,
                                                        tint = SteamTextMuted
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = trailer.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                val ext = trailer.candidates.firstOrNull()?.extension?.uppercase() ?: "MP4"
                                                Text(
                                                    text = "Microtrailer ($ext)",
                                                    fontSize = 11.sp,
                                                    color = SteamBlue
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !picker.isApplying) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun RegionChip(
    regionCode: String,
    isCustom: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bg = if (isCustom) SteamBlue.copy(alpha = 0.22f) else Color.Transparent
    val borderColor = if (isCustom) SteamBlue else MaterialTheme.colorScheme.outline
    val contentColor = if (isCustom) SteamBlue else SteamTextMuted
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Public,
            contentDescription = "Select region",
            tint = contentColor,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = regionCode,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameRegionPickerDialog(
    entry: SteamRomEntry,
    defaultRegion: String,
    currentOverride: String?,
    onSelectRegion: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var customCode by remember { mutableStateOf(currentOverride ?: "") }
    val normalizedCustom = SteamRegions.normalize(customCode)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Scrape Region")
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = SteamTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Overrides both storefront region & language (artwork + metadata).",
                    style = MaterialTheme.typography.bodySmall,
                    color = SteamTextMuted
                )

                FilterChip(
                    selected = currentOverride == null,
                    onClick = { onSelectRegion(null) },
                    label = { Text("Use Default ($defaultRegion)") }
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (region in SteamRegions.COMMON) {
                        FilterChip(
                            selected = currentOverride.equals(region.code, ignoreCase = true),
                            onClick = { onSelectRegion(region.code) },
                            label = { Text("${region.code} · ${region.label}") }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customCode,
                        onValueChange = { if (it.length <= 2) customCode = it.uppercase() },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Custom ISO code") },
                        placeholder = { Text("e.g. NL, SE, UA") }
                    )
                    FilledTonalButton(
                        onClick = { normalizedCustom?.let(onSelectRegion) },
                        enabled = normalizedCustom != null
                    ) {
                        Text("Apply")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun StatusBadge(label: String, present: Boolean) {
    val bg = if (present) SteamGreen.copy(alpha = 0.2f) else Color.Transparent
    val borderColor = if (present) SteamGreen else MaterialTheme.colorScheme.outline
    val textColor = if (present) SteamGreen else SteamTextMuted
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}

@Composable
private fun EmptyGamesCard(
    romsDirPath: String,
    hasSearchQuery: Boolean,
    onOpenSettings: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Default.SportsEsports,
                contentDescription = null,
                tint = SteamTextMuted,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = if (hasSearchQuery) "No games match your filter" else "No .steam files found",
                style = MaterialTheme.typography.titleSmall
            )
            if (!hasSearchQuery) {
                Text(
                    text = "Looked in: $romsDirPath\nPlace .steam files (containing the numeric Steam AppID) there, or set a custom path in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SteamTextMuted
                )
                OutlinedButton(onClick = onOpenSettings) {
                    Text("Configure Paths")
                }
            }
        }
    }
}

@Composable
private fun BottomScrapeBar(
    state: ScraperUiState,
    onStartScrape: () -> Unit,
    onCancelScrape: () -> Unit,
    onOpenLog: () -> Unit
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.progress?.let { prog ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (prog.currentGameName.isNotEmpty()) {
                                "${prog.currentGameName} — ${prog.currentAction}"
                            } else {
                                prog.currentAction
                            },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${prog.completedGames}/${prog.totalGames}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SteamBlue
                        )
                    }
                    if (prog.totalGames > 0) {
                        LinearProgressIndicator(
                            progress = { (prog.completedGames.toFloat() / prog.totalGames).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.isScraping) {
                    Button(
                        onClick = onCancelScrape,
                        colors = ButtonDefaults.buttonColors(containerColor = SteamRed),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel Scrape")
                    }
                } else {
                    Button(
                        onClick = onStartScrape,
                        enabled = state.hasStoragePermission && state.validSelectedCount > 0,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Scrape Selected (${state.validSelectedCount})")
                    }
                }
                if (state.logs.isNotEmpty()) {
                    OutlinedButton(onClick = onOpenLog) {
                        Text("Log")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrapeLogDialog(
    logs: List<String>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scrape Log") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(logs) { line ->
                    Text(
                        text = line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
