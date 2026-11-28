package com.esde.steamscraper.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.ScrapeSettings
import com.esde.steamscraper.data.model.SteamRegions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "steam_scraper_prefs")

class PreferencesRepository(private val context: Context) {

    val settingsFlow: Flow<ScrapeSettings> = context.dataStore.data.map { prefs ->
        ScrapeSettings(
            scrapeMetadata = prefs[KEY_SCRAPE_METADATA] ?: true,
            scrapeCovers = prefs[KEY_SCRAPE_COVERS] ?: true,
            scrapeMarquees = prefs[KEY_SCRAPE_MARQUEES] ?: true,
            scrapeScreenshots = prefs[KEY_SCRAPE_SCREENSHOTS] ?: true,
            scrapeVideos = prefs[KEY_SCRAPE_VIDEOS] ?: true,
            scrapeFanart = prefs[KEY_SCRAPE_FANART] ?: false,
            scrapeTitlescreens = prefs[KEY_SCRAPE_TITLESCREENS] ?: false,
            scrapeMiximages = prefs[KEY_SCRAPE_MIXIMAGES] ?: true,
            overwriteExisting = prefs[KEY_OVERWRITE_EXISTING] ?: false,
            preserveUserMetadata = prefs[KEY_PRESERVE_USER_METADATA] ?: true,
            language = prefs[KEY_LANGUAGE] ?: "english",
            defaultRegion = SteamRegions.normalize(prefs[KEY_DEFAULT_REGION]) ?: SteamRegions.DEFAULT_CODE,
            perGameRegions = decodeRegionsMap(prefs[KEY_PER_GAME_REGIONS]),
            steamGridDbApiKey = prefs[KEY_SGDB_API_KEY] ?: "",
            customRomsSteamPath = prefs[KEY_CUSTOM_ROMS_STEAM_PATH] ?: "",
            customEsDeDirPath = prefs[KEY_CUSTOM_ESDE_DIR_PATH] ?: "",
            customMediaDirPath = prefs[KEY_CUSTOM_MEDIA_DIR_PATH] ?: ""
        )
    }

    suspend fun setScrapeMetadata(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SCRAPE_METADATA] = enabled }
    }

    suspend fun setMediaEnabled(mediaType: MediaType, enabled: Boolean) {
        val key = when (mediaType) {
            MediaType.COVER -> KEY_SCRAPE_COVERS
            MediaType.MARQUEE -> KEY_SCRAPE_MARQUEES
            MediaType.SCREENSHOT -> KEY_SCRAPE_SCREENSHOTS
            MediaType.VIDEO -> KEY_SCRAPE_VIDEOS
            MediaType.FANART -> KEY_SCRAPE_FANART
            MediaType.TITLESCREEN -> KEY_SCRAPE_TITLESCREENS
            MediaType.MIXIMAGE -> KEY_SCRAPE_MIXIMAGES
        }
        context.dataStore.edit { it[key] = enabled }
    }

    suspend fun setOverwriteExisting(enabled: Boolean) {
        context.dataStore.edit { it[KEY_OVERWRITE_EXISTING] = enabled }
    }

    suspend fun setPreserveUserMetadata(enabled: Boolean) {
        context.dataStore.edit { it[KEY_PRESERVE_USER_METADATA] = enabled }
    }

    suspend fun setLanguage(language: String) {
        context.dataStore.edit { it[KEY_LANGUAGE] = language.trim().ifEmpty { "english" } }
    }

    suspend fun setDefaultRegion(regionCode: String) {
        val normalized = SteamRegions.normalize(regionCode) ?: SteamRegions.DEFAULT_CODE
        context.dataStore.edit { it[KEY_DEFAULT_REGION] = normalized }
    }

    suspend fun setGameRegion(relativePath: String, regionCode: String?) {
        val normalized = SteamRegions.normalize(regionCode)
        context.dataStore.edit { prefs ->
            val current = decodeRegionsMap(prefs[KEY_PER_GAME_REGIONS]).toMutableMap()
            if (normalized == null) {
                current.remove(relativePath)
            } else {
                current[relativePath] = normalized
            }
            prefs[KEY_PER_GAME_REGIONS] = Json.encodeToString(current)
        }
    }

    private fun decodeRegionsMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            Json.decodeFromString<Map<String, String>>(raw)
                .mapNotNull { (k, v) -> SteamRegions.normalize(v)?.let { k to it } }
                .toMap()
        }.getOrDefault(emptyMap())
    }

    suspend fun setSteamGridDbApiKey(apiKey: String) {
        context.dataStore.edit { it[KEY_SGDB_API_KEY] = apiKey.trim() }
    }

    suspend fun setCustomPaths(romsSteam: String, esDeDir: String, mediaDir: String) {
        context.dataStore.edit {
            it[KEY_CUSTOM_ROMS_STEAM_PATH] = romsSteam.trim()
            it[KEY_CUSTOM_ESDE_DIR_PATH] = esDeDir.trim()
            it[KEY_CUSTOM_MEDIA_DIR_PATH] = mediaDir.trim()
        }
    }

    suspend fun clearCustomPaths() {
        setCustomPaths("", "", "")
    }

    companion object {
        private val KEY_SCRAPE_METADATA = booleanPreferencesKey("scrape_metadata")
        private val KEY_SCRAPE_COVERS = booleanPreferencesKey("scrape_covers")
        private val KEY_SCRAPE_MARQUEES = booleanPreferencesKey("scrape_marquees")
        private val KEY_SCRAPE_SCREENSHOTS = booleanPreferencesKey("scrape_screenshots")
        private val KEY_SCRAPE_VIDEOS = booleanPreferencesKey("scrape_videos")
        private val KEY_SCRAPE_FANART = booleanPreferencesKey("scrape_fanart")
        private val KEY_SCRAPE_TITLESCREENS = booleanPreferencesKey("scrape_titlescreens")
        private val KEY_SCRAPE_MIXIMAGES = booleanPreferencesKey("scrape_miximages")
        private val KEY_OVERWRITE_EXISTING = booleanPreferencesKey("overwrite_existing")
        private val KEY_PRESERVE_USER_METADATA = booleanPreferencesKey("preserve_user_metadata")
        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_DEFAULT_REGION = stringPreferencesKey("default_region")
        private val KEY_PER_GAME_REGIONS = stringPreferencesKey("per_game_regions")
        private val KEY_SGDB_API_KEY = stringPreferencesKey("sgdb_api_key")
        private val KEY_CUSTOM_ROMS_STEAM_PATH = stringPreferencesKey("custom_roms_steam_path")
        private val KEY_CUSTOM_ESDE_DIR_PATH = stringPreferencesKey("custom_esde_dir_path")
        private val KEY_CUSTOM_MEDIA_DIR_PATH = stringPreferencesKey("custom_media_dir_path")
    }
}
