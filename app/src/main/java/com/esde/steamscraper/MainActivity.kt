package com.esde.steamscraper

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.esde.steamscraper.ui.MainScreen
import com.esde.steamscraper.ui.PathTarget
import com.esde.steamscraper.ui.ScraperViewModel
import com.esde.steamscraper.ui.SettingsScreen
import com.esde.steamscraper.ui.theme.EsDeSteamScraperTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScraperViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            EsDeSteamScraperTheme {
                val state by viewModel.uiState.collectAsState()
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var pendingPathTarget by remember { mutableStateOf<PathTarget?>(null) }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshPermissionStatus()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val legacyPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    viewModel.refreshPermissionStatus()
                }

                val folderPickerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { uri: Uri? ->
                    val target = pendingPathTarget ?: return@rememberLauncherForActivityResult
                    pendingPathTarget = null
                    val resolvedPath = uri?.let(::treeUriToFilesystemPath) ?: return@rememberLauncherForActivityResult
                    val s = viewModel.uiState.value.settings
                    when (target) {
                        PathTarget.ROMS_STEAM -> viewModel.updateCustomPaths(
                            romsSteam = resolvedPath,
                            esDeDir = s.customEsDeDirPath,
                            mediaDir = s.customMediaDirPath
                        )
                        PathTarget.ESDE_DIR -> viewModel.updateCustomPaths(
                            romsSteam = s.customRomsSteamPath,
                            esDeDir = resolvedPath,
                            mediaDir = s.customMediaDirPath
                        )
                        PathTarget.MEDIA_DIR -> viewModel.updateCustomPaths(
                            romsSteam = s.customRomsSteamPath,
                            esDeDir = s.customEsDeDirPath,
                            mediaDir = resolvedPath
                        )
                    }
                }

                val requestStoragePermission: () -> Unit = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        runCatching { startActivity(intent) }.onFailure {
                            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    } else {
                        legacyPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_EXTERNAL_STORAGE,
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                            )
                        )
                    }
                }

                if (showSettings) {
                    SettingsScreen(
                        state = state,
                        onBack = { showSettings = false },
                        onSavePaths = { roms, esde, media ->
                            viewModel.updateCustomPaths(roms, esde, media)
                        },
                        onResetAutoDetect = { viewModel.resetToAutoDetectedPaths() },
                        onPickDirectory = { target ->
                            pendingPathTarget = target
                            folderPickerLauncher.launch(null)
                        },
                        onTogglePreserveUserMetadata = viewModel::togglePreserveUserMetadata,
                        onUpdateLanguage = viewModel::updateLanguage,
                        onUpdateDefaultRegion = viewModel::updateDefaultRegion,
                        onUpdateSteamGridDbKey = viewModel::updateSteamGridDbApiKey
                    )
                } else {
                    MainScreen(
                        state = state,
                        onRequestStoragePermission = requestStoragePermission,
                        onOpenSettings = { showSettings = true },
                        onRefresh = { viewModel.rescanRoms(preserveSelection = true) },
                        onToggleMetadata = viewModel::toggleScrapeMetadata,
                        onToggleMedia = viewModel::toggleMediaType,
                        onToggleOverwrite = viewModel::toggleOverwriteExisting,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onToggleGame = viewModel::toggleGameSelection,
                        onSetGameRegion = viewModel::setGameRegion,
                        onOpenMediaPicker = viewModel::openMediaPicker,
                        onDismissMediaPicker = viewModel::dismissMediaPicker,
                        onApplyPickedScreenshot = viewModel::applyPickedScreenshot,
                        onApplyPickedTrailer = viewModel::applyPickedTrailer,
                        onSelectAll = viewModel::selectAllGames,
                        onSelectMissing = viewModel::selectMissingGames,
                        onClearSelection = viewModel::clearSelection,
                        onStartScrape = viewModel::startScraping,
                        onCancelScrape = viewModel::cancelScraping
                    )
                }
            }
        }
    }

    private fun treeUriToFilesystemPath(treeUri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val split = docId.split(":", limit = 2)
            val volume = split.getOrNull(0) ?: return null
            val relPath = split.getOrNull(1).orEmpty().trimStart('/')
            val base = if (volume.equals("primary", ignoreCase = true)) {
                Environment.getExternalStorageDirectory().absolutePath
            } else {
                "/storage/$volume"
            }
            if (relPath.isEmpty()) base else "$base/$relPath"
        }.getOrNull()
    }
}
