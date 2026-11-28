package com.esde.steamscraper.ui

import android.app.Application
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.esde.steamscraper.data.esde.EsDePathResolver
import com.esde.steamscraper.data.esde.GamelistXmlManager
import com.esde.steamscraper.data.esde.SteamRomScanner
import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.ResolvedEsDePaths
import com.esde.steamscraper.data.model.ScrapeProgress
import com.esde.steamscraper.data.model.ScrapeSettings
import com.esde.steamscraper.data.model.SteamRomEntry
import com.esde.steamscraper.data.prefs.PreferencesRepository
import com.esde.steamscraper.data.remote.MediaDownloader
import com.esde.steamscraper.data.remote.SteamApiClient
import com.esde.steamscraper.data.remote.SteamGridDbClient
import com.esde.steamscraper.domain.ScrapeOrchestrator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

data class ScraperUiState(
    val hasStoragePermission: Boolean = false,
    val settings: ScrapeSettings = ScrapeSettings(),
    val resolvedPaths: ResolvedEsDePaths? = null,
    val roms: List<SteamRomEntry> = emptyList(),
    val selectedRelativePaths: Set<String> = emptySet(),
    val searchQuery: String = "",
    val isScanning: Boolean = false,
    val isScraping: Boolean = false,
    val progress: ScrapeProgress? = null,
    val logs: List<String> = emptyList(),
    val statusBanner: String? = null
) {
    val filteredRoms: List<SteamRomEntry>
        get() {
            val q = searchQuery.trim()
            if (q.isEmpty()) return roms
            return roms.filter {
                it.displayName.contains(q, ignoreCase = true) ||
                    it.appId?.toString()?.contains(q) == true
            }
        }

    val validSelectedCount: Int
        get() = roms.count { it.relativePath in selectedRelativePaths && it.appId != null }
}

class ScraperViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application)
    private val pathResolver = EsDePathResolver()
    private val gamelistXmlManager = GamelistXmlManager()
    private val romScanner = SteamRomScanner(gamelistXmlManager)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val orchestrator = ScrapeOrchestrator(
        steamApiClient = SteamApiClient(httpClient),
        steamGridDbClient = SteamGridDbClient(httpClient),
        mediaDownloader = MediaDownloader(httpClient),
        gamelistXmlManager = gamelistXmlManager,
        romScanner = romScanner,
        pathResolver = pathResolver
    )

    private val _uiState = MutableStateFlow(ScraperUiState())
    val uiState: StateFlow<ScraperUiState> = _uiState.asStateFlow()

    private var scrapeJob: Job? = null

    init {
        refreshPermissionStatus()
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { newSettings ->
                val prev = _uiState.value.settings
                val pathsChanged = prev.customEsDeDirPath != newSettings.customEsDeDirPath ||
                    prev.customRomsSteamPath != newSettings.customRomsSteamPath ||
                    prev.customMediaDirPath != newSettings.customMediaDirPath ||
                    _uiState.value.resolvedPaths == null

                _uiState.update { it.copy(settings = newSettings) }
                if (pathsChanged) {
                    rescanRoms()
                }
            }
        }
    }

    fun refreshPermissionStatus() {
        val granted = checkStoragePermission()
        val prev = _uiState.value.hasStoragePermission
        _uiState.update { it.copy(hasStoragePermission = granted) }
        if (granted && !prev) {
            rescanRoms()
        }
    }

    private fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val ctx = getApplication<Application>()
            val readOk = ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val writeOk = ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            readOk && writeOk
        }
    }

    fun rescanRoms(preserveSelection: Boolean = false) {
        val currentSettings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val (paths, scanned) = withContext(Dispatchers.IO) {
                val resolved = pathResolver.resolve(currentSettings)
                val list = romScanner.scan(resolved)
                resolved to list
            }

            _uiState.update { state ->
                val newSelection = if (preserveSelection) {
                    val existingKeys = scanned.mapTo(HashSet()) { it.relativePath }
                    state.selectedRelativePaths.intersect(existingKeys)
                } else {
                    // Default selection: select games missing anything for current toggles, or all valid if none missing
                    val missing = scanned
                        .filter { it.isMissingAnythingFor(currentSettings) }
                        .mapTo(LinkedHashSet()) { it.relativePath }
                    if (missing.isNotEmpty()) missing
                    else scanned.filter { it.appId != null }.mapTo(LinkedHashSet()) { it.relativePath }
                }

                state.copy(
                    resolvedPaths = paths,
                    roms = scanned,
                    selectedRelativePaths = newSelection,
                    isScanning = false,
                    statusBanner = if (!paths.romsSteamDir.exists()) {
                        "Folder not found: ${paths.romsSteamDir.path}"
                    } else null
                )
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleGameSelection(relativePath: String) {
        _uiState.update { state ->
            val updated = state.selectedRelativePaths.toMutableSet()
            if (!updated.add(relativePath)) {
                updated.remove(relativePath)
            }
            state.copy(selectedRelativePaths = updated)
        }
    }

    fun selectAllGames() {
        _uiState.update { state ->
            val allValid = state.roms.filter { it.appId != null }.mapTo(LinkedHashSet()) { it.relativePath }
            state.copy(selectedRelativePaths = allValid)
        }
    }

    fun selectMissingGames() {
        _uiState.update { state ->
            val missing = state.roms
                .filter { it.isMissingAnythingFor(state.settings) }
                .mapTo(LinkedHashSet()) { it.relativePath }
            state.copy(selectedRelativePaths = missing)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedRelativePaths = emptySet()) }
    }

    fun toggleScrapeMetadata(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setScrapeMetadata(enabled) }
    }

    fun toggleMediaType(mediaType: MediaType, enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setMediaEnabled(mediaType, enabled) }
    }

    fun toggleOverwriteExisting(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOverwriteExisting(enabled) }
    }

    fun togglePreserveUserMetadata(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPreserveUserMetadata(enabled) }
    }

    fun updateLanguage(language: String) {
        viewModelScope.launch { prefsRepo.setLanguage(language) }
    }

    fun updateDefaultRegion(regionCode: String) {
        viewModelScope.launch { prefsRepo.setDefaultRegion(regionCode) }
    }

    fun setGameRegion(relativePath: String, regionCode: String?) {
        viewModelScope.launch { prefsRepo.setGameRegion(relativePath, regionCode) }
    }

    fun updateSteamGridDbApiKey(key: String) {
        viewModelScope.launch { prefsRepo.setSteamGridDbApiKey(key) }
    }

    fun updateCustomPaths(romsSteam: String, esDeDir: String, mediaDir: String) {
        viewModelScope.launch { prefsRepo.setCustomPaths(romsSteam, esDeDir, mediaDir) }
    }

    fun resetToAutoDetectedPaths() {
        viewModelScope.launch { prefsRepo.clearCustomPaths() }
    }

    fun startScraping() {
        if (_uiState.value.isScraping) return
        val state = _uiState.value
        val paths = state.resolvedPaths ?: return
        val selectedEntries = state.roms.filter {
            it.relativePath in state.selectedRelativePaths && it.appId != null
        }
        if (selectedEntries.isEmpty()) return

        scrapeJob?.cancel()
        scrapeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScraping = true,
                    logs = listOf("Starting scrape for ${selectedEntries.size} games..."),
                    progress = ScrapeProgress(
                        completedGames = 0,
                        totalGames = selectedEntries.size,
                        currentGameName = "",
                        currentAction = "Initializing..."
                    )
                )
            }

            try {
                orchestrator.scrape(selectedEntries, paths, state.settings).collect { prog ->
                    _uiState.update { current ->
                        val updatedLogs = if (prog.logMessage != null) {
                            (current.logs + prog.logMessage).takeLast(300)
                        } else {
                            current.logs
                        }
                        current.copy(
                            progress = prog,
                            logs = updatedLogs,
                            isScraping = !prog.isFinished
                        )
                    }
                }
            } finally {
                _uiState.update { it.copy(isScraping = false) }
                rescanRoms(preserveSelection = true)
            }
        }
    }

    fun cancelScraping() {
        scrapeJob?.cancel()
        scrapeJob = null
        _uiState.update {
            it.copy(
                isScraping = false,
                logs = it.logs + "Scrape cancelled by user (completed metadata saved)."
            )
        }
        rescanRoms(preserveSelection = true)
    }
}
