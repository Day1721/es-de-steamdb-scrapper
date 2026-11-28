package com.esde.steamscraper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.esde.steamscraper.data.model.SteamRegions
import com.esde.steamscraper.ui.theme.SteamBlue
import com.esde.steamscraper.ui.theme.SteamTextMuted

private val STEAM_LANGUAGES = listOf(
    "english" to "English",
    "polish" to "Polski",
    "german" to "Deutsch",
    "french" to "Français",
    "spanish" to "Español",
    "italian" to "Italiano",
    "brazilian" to "Português (BR)",
    "japanese" to "日本語",
    "koreana" to "한국어",
    "schinese" to "简体中文"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: ScraperUiState,
    onBack: () -> Unit,
    onSavePaths: (romsSteam: String, esDeDir: String, mediaDir: String) -> Unit,
    onResetAutoDetect: () -> Unit,
    onPickDirectory: (target: PathTarget) -> Unit,
    onTogglePreserveUserMetadata: (Boolean) -> Unit,
    onUpdateLanguage: (String) -> Unit,
    onUpdateDefaultRegion: (String) -> Unit,
    onUpdateSteamGridDbKey: (String) -> Unit
) {
    var romsSteamInput by remember { mutableStateOf(state.settings.customRomsSteamPath) }
    var esDeDirInput by remember { mutableStateOf(state.settings.customEsDeDirPath) }
    var mediaDirInput by remember { mutableStateOf(state.settings.customMediaDirPath) }
    var sgdbKeyInput by remember { mutableStateOf(state.settings.steamGridDbApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    LaunchedEffect(state.settings) {
        romsSteamInput = state.settings.customRomsSteamPath
        esDeDirInput = state.settings.customEsDeDirPath
        mediaDirInput = state.settings.customMediaDirPath
        sgdbKeyInput = state.settings.steamGridDbApiKey
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Directories card
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "ES-DE Directory Paths",
                        style = MaterialTheme.typography.titleSmall,
                        color = SteamBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Leave fields blank to auto-detect from ES-DE/settings/es_settings.xml.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamTextMuted
                    )

                    PathFieldWithPicker(
                        label = "ROMs/steam Directory",
                        value = romsSteamInput,
                        placeholder = state.resolvedPaths?.romsSteamDir?.path ?: "/storage/emulated/0/ROMs/steam",
                        onValueChange = { romsSteamInput = it },
                        onPick = { onPickDirectory(PathTarget.ROMS_STEAM) }
                    )

                    PathFieldWithPicker(
                        label = "ES-DE Data Directory",
                        value = esDeDirInput,
                        placeholder = state.resolvedPaths?.esDeDir?.path ?: "/storage/emulated/0/ES-DE",
                        onValueChange = { esDeDirInput = it },
                        onPick = { onPickDirectory(PathTarget.ESDE_DIR) }
                    )

                    PathFieldWithPicker(
                        label = "Custom Media Directory (optional)",
                        value = mediaDirInput,
                        placeholder = state.resolvedPaths?.mediaSteamDir?.path ?: "/storage/emulated/0/ES-DE/downloaded_media/steam",
                        onValueChange = { mediaDirInput = it },
                        onPick = { onPickDirectory(PathTarget.MEDIA_DIR) }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSavePaths(romsSteamInput, esDeDirInput, mediaDirInput) }) {
                            Text("Save Paths")
                        }
                        OutlinedButton(onClick = onResetAutoDetect) {
                            Text("Auto-Detect")
                        }
                    }
                }
            }

            // Metadata behavior card
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Metadata & Language",
                        style = MaterialTheme.typography.titleSmall,
                        color = SteamBlue,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Preserve User Metadata", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Keep favorites, play counts, last played dates, hidden flags, and alt emulator tags in gamelist.xml.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SteamTextMuted
                            )
                        }
                        Switch(
                            checked = state.settings.preserveUserMetadata,
                            onCheckedChange = onTogglePreserveUserMetadata
                        )
                    }

                    Text("Steam Store Language", style = MaterialTheme.typography.bodyMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for ((code, label) in STEAM_LANGUAGES) {
                            FilterChip(
                                selected = state.settings.language.equals(code, ignoreCase = true),
                                onClick = { onUpdateLanguage(code) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text("Default Steam Region", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Used for games without a custom per-game region override on the main list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamTextMuted
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (region in SteamRegions.COMMON) {
                            FilterChip(
                                selected = state.settings.defaultRegion.equals(region.code, ignoreCase = true),
                                onClick = { onUpdateDefaultRegion(region.code) },
                                label = { Text("${region.code} · ${region.label}") }
                            )
                        }
                    }
                }
            }

            // Optional SteamGridDB fallback
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Optional SteamGridDB Fallback",
                        style = MaterialTheme.typography.titleSmall,
                        color = SteamBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Used only when Steam CDN is missing a cover, transparent logo, or hero banner (e.g., older or delisted games). Get a free key at steamgriddb.com/profile/preferences/api.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamTextMuted
                    )
                    OutlinedTextField(
                        value = sgdbKeyInput,
                        onValueChange = { sgdbKeyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("SteamGridDB API Key") },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showApiKey) "Hide key" else "Show key"
                                )
                            }
                        }
                    )
                    Button(onClick = { onUpdateSteamGridDbKey(sgdbKeyInput) }) {
                        Text("Save API Key")
                    }
                }
            }

            // ES-DE integration tip
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Launch Directly From ES-DE",
                        style = MaterialTheme.typography.titleSmall,
                        color = SteamBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "1. Open ES-DE -> Main Menu -> Utilities -> Import Android Apps.\n" +
                            "2. Select \"ES-DE Steam Scraper\" under Android Apps.\n" +
                            "3. After scraping, use ES-DE's Main Menu -> Utilities -> Rescan ROM Directory (or restart ES-DE) to load newly scraped artwork and gamelist.xml.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SteamTextMuted
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

enum class PathTarget {
    ROMS_STEAM, ESDE_DIR, MEDIA_DIR
}

@Composable
private fun PathFieldWithPicker(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onPick: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        trailingIcon = {
            IconButton(onClick = onPick) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Pick folder")
            }
        }
    )
}
