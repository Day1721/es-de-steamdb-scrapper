package com.esde.steamscraper.data.model

import java.io.File

enum class MediaType(
    val esDeFolder: String,
    val badge: String,
    val label: String,
    val description: String,
    val allowedExtensions: List<String>,
    val defaultEnabled: Boolean,
    val isLocallyGenerated: Boolean
) {
    COVER(
        esDeFolder = "covers",
        badge = "COV",
        label = "Covers",
        description = "Vertical box art (Steam library_capsule_2x)",
        allowedExtensions = listOf("jpg", "jpeg", "png", "webp"),
        defaultEnabled = true
    ),
    MARQUEE(
        esDeFolder = "marquees",
        badge = "LOG",
        label = "Logos / Marquees",
        description = "Transparent game logo (Steam logo_2x.png)",
        allowedExtensions = listOf("png", "jpg", "jpeg", "webp"),
        defaultEnabled = true
    ),
    SCREENSHOT(
        esDeFolder = "screenshots",
        badge = "SCR",
        label = "Screenshots",
        description = "In-game store screenshot",
        allowedExtensions = listOf("jpg", "jpeg", "png", "webp"),
        defaultEnabled = true
    ),
    VIDEO(
        esDeFolder = "videos",
        badge = "VID",
        label = "Video Trailers",
        description = "Compact preview clip (Steam microtrailer.mp4)",
        allowedExtensions = listOf("mp4", "webm", "mkv", "avi"),
        defaultEnabled = true
    ),
    FANART(
        esDeFolder = "fanart",
        badge = "FAN",
        label = "Fanart / Hero",
        description = "Wide banner artwork (Steam library_hero_2x)",
        allowedExtensions = listOf("jpg", "jpeg", "png", "webp"),
        defaultEnabled = false
    ),
    TITLESCREEN(
        esDeFolder = "titlescreens",
        badge = "TIT",
        label = "Titlescreens / Header",
        description = "Store header capsule (Steam header_2x)",
        allowedExtensions = listOf("jpg", "jpeg", "png", "webp"),
        defaultEnabled = false
    ),
    MIXIMAGE(
        esDeFolder = "miximages",
        badge = "MIX",
        label = "Miximages",
        description = "ES-DE composite (screenshot + cover + logo, uses ES-DE settings)",
        allowedExtensions = listOf("png", "webp", "jpg", "jpeg"),
        defaultEnabled = true,
        isLocallyGenerated = true
    );

    constructor(
        esDeFolder: String,
        badge: String,
        label: String,
        description: String,
        allowedExtensions: List<String>,
        defaultEnabled: Boolean
    ) : this(esDeFolder, badge, label, description, allowedExtensions, defaultEnabled, false)
}

data class SteamRegionOption(
    val code: String,
    val label: String,
    val steamLanguage: String
)

object SteamRegions {
    const val DEFAULT_CODE = "US"

    val COMMON: List<SteamRegionOption> = listOf(
        SteamRegionOption("US", "United States", "english"),
        SteamRegionOption("GB", "United Kingdom", "english"),
        SteamRegionOption("DE", "Germany", "german"),
        SteamRegionOption("FR", "France", "french"),
        SteamRegionOption("PL", "Poland", "polish"),
        SteamRegionOption("ES", "Spain", "spanish"),
        SteamRegionOption("IT", "Italy", "italian"),
        SteamRegionOption("JP", "Japan", "japanese"),
        SteamRegionOption("KR", "South Korea", "koreana"),
        SteamRegionOption("CN", "China", "schinese"),
        SteamRegionOption("TW", "Taiwan", "tchinese"),
        SteamRegionOption("HK", "Hong Kong", "tchinese"),
        SteamRegionOption("CA", "Canada", "english"),
        SteamRegionOption("AU", "Australia", "english"),
        SteamRegionOption("BR", "Brazil", "brazilian"),
        SteamRegionOption("RU", "Russia", "russian")
    )

    private val EXTRA_LANGUAGE_MAP: Map<String, String> = mapOf(
        "AT" to "german",
        "CH" to "german",
        "CZ" to "czech",
        "DK" to "danish",
        "NL" to "dutch",
        "FI" to "finnish",
        "GR" to "greek",
        "HU" to "hungarian",
        "ID" to "indonesian",
        "MX" to "latam",
        "AR" to "latam",
        "CL" to "latam",
        "CO" to "latam",
        "NO" to "norwegian",
        "PT" to "portuguese",
        "RO" to "romanian",
        "SE" to "swedish",
        "TH" to "thai",
        "TR" to "turkish",
        "UA" to "ukrainian",
        "VN" to "vietnamese",
        "BG" to "bulgarian",
        "NZ" to "english",
        "IE" to "english",
        "SG" to "english"
    )

    fun normalize(code: String?): String? {
        val cleaned = code?.trim()?.uppercase().orEmpty()
        return if (cleaned.length == 2 && cleaned.all { it in 'A'..'Z' }) cleaned else null
    }

    fun languageForRegion(code: String?): String? {
        val norm = normalize(code) ?: return null
        COMMON.firstOrNull { it.code == norm }?.let { return it.steamLanguage }
        return EXTRA_LANGUAGE_MAP[norm]
    }
}

data class ScrapeSettings(
    val scrapeMetadata: Boolean = true,
    val scrapeCovers: Boolean = true,
    val scrapeMarquees: Boolean = true,
    val scrapeScreenshots: Boolean = true,
    val scrapeVideos: Boolean = true,
    val scrapeFanart: Boolean = false,
    val scrapeTitlescreens: Boolean = false,
    val scrapeMiximages: Boolean = true,
    val overwriteExisting: Boolean = false,
    val preserveUserMetadata: Boolean = true,
    val language: String = "english",
    val defaultRegion: String = SteamRegions.DEFAULT_CODE,
    val perGameRegions: Map<String, String> = emptyMap(), // relativePath -> 2-letter ISO code
    val steamGridDbApiKey: String = "",
    val customRomsSteamPath: String = "",
    val customEsDeDirPath: String = "",
    val customMediaDirPath: String = ""
) {
    fun regionFor(relativePath: String): String {
        return SteamRegions.normalize(perGameRegions[relativePath])
            ?: SteamRegions.normalize(defaultRegion)
            ?: SteamRegions.DEFAULT_CODE
    }

    /**
     * When a game has an explicit per-game region override (e.g. JP, CN, DE), switch both
     * artwork and metadata language to that region's Steam language; otherwise use global Settings language.
     */
    fun languageFor(relativePath: String): String {
        val customRegion = SteamRegions.normalize(perGameRegions[relativePath])
        return if (customRegion != null) {
            SteamRegions.languageForRegion(customRegion) ?: language
        } else {
            language
        }
    }

    fun hasCustomRegion(relativePath: String): Boolean {
        return SteamRegions.normalize(perGameRegions[relativePath]) != null
    }

    fun enabledMediaTypes(): Set<MediaType> = buildSet {
        if (scrapeCovers) add(MediaType.COVER)
        if (scrapeMarquees) add(MediaType.MARQUEE)
        if (scrapeScreenshots) add(MediaType.SCREENSHOT)
        if (scrapeVideos) add(MediaType.VIDEO)
        if (scrapeFanart) add(MediaType.FANART)
        if (scrapeTitlescreens) add(MediaType.TITLESCREEN)
        if (scrapeMiximages) add(MediaType.MIXIMAGE)
    }

    fun isEnabled(mediaType: MediaType): Boolean = when (mediaType) {
        MediaType.COVER -> scrapeCovers
        MediaType.MARQUEE -> scrapeMarquees
        MediaType.SCREENSHOT -> scrapeScreenshots
        MediaType.VIDEO -> scrapeVideos
        MediaType.FANART -> scrapeFanart
        MediaType.TITLESCREEN -> scrapeTitlescreens
        MediaType.MIXIMAGE -> scrapeMiximages
    }
}

/**
 * Mirrors ES-DE's Miximage* settings stored in ES-DE/settings/es_settings.xml.
 */
data class MiximageConfig(
    val resolution: String = "1280x960",
    val boxSize: String = "medium",
    val physicalMediaSize: String = "medium",
    val includeMarquee: Boolean = true,
    val includeBox: Boolean = true,
    val coverFallback: Boolean = true,
    val includePhysicalMedia: Boolean = true,
    val removeLetterboxes: Boolean = true,
    val removePillarboxes: Boolean = true,
    val rotateHorizontalBoxes: Boolean = true,
    val screenshotHorizontalFit: String = "crop",
    val screenshotVerticalFit: String = "contain",
    val screenshotAspectThreshold: String = "high",
    val screenshotBlankAreasColor: String = "black",
    val screenshotScaling: String = "sharp",
    val fileFormat: String = "png"
)

data class ResolvedEsDePaths(
    val esDeDir: File,
    val romsSteamDir: File,
    val gamelistFile: File,
    val mediaSteamDir: File,
    val autoDetected: Boolean,
    val detectionNote: String
)

data class SteamRomEntry(
    val file: File,
    val relativePath: String, // e.g. "Hades.steam" or "Indie/Hades.steam"
    val stem: String,         // e.g. "Hades" or "Indie/Hades"
    val displayName: String,  // filename without extension
    val appId: Long?,
    val parseError: String? = null,
    val hasMetadata: Boolean = false,
    val existingMedia: Set<MediaType> = emptySet(),
    val coverFile: File? = null
) {
    val gamelistPath: String
        get() = "./$relativePath"

    fun isMissingAnythingFor(settings: ScrapeSettings): Boolean {
        if (appId == null) return false
        if (settings.scrapeMetadata && !hasMetadata) return true
        return settings.enabledMediaTypes().any { it !in existingMedia }
    }
}

data class AssetCandidate(
    val url: String,
    val extension: String
)

data class SelectableScreenshot(
    val ordinal: Int,
    val fullUrl: String,
    val thumbnailUrl: String,
    val extension: String
)

data class SelectableTrailer(
    val name: String,
    val thumbnailUrl: String?,
    val candidates: List<AssetCandidate>
)

data class SteamGameMetadata(
    val appId: Long,
    val name: String,
    val description: String? = null,
    val rating: Double? = null,          // 0.0..1.0
    val releaseDateIso: String? = null,  // YYYYMMDDT000000
    val developer: String? = null,
    val publisher: String? = null,
    val genre: String? = null,
    val players: String? = null,
    val mediaCandidates: Map<MediaType, List<AssetCandidate>> = emptyMap(),
    val screenshots: List<SelectableScreenshot> = emptyList(),
    val trailers: List<SelectableTrailer> = emptyList(),
    // Reserved for future full-trailer HLS/480p support
    val adaptiveTrailerHlsUrl: String? = null,
    val trailerMovieId: Long? = null
)

data class GameScrapeResult(
    val entry: SteamRomEntry,
    val metadataUpdated: Boolean = false,
    val downloadedMedia: Set<MediaType> = emptySet(),
    val skippedMedia: Set<MediaType> = emptySet(),
    val failedMedia: Map<MediaType, String> = emptyMap(),
    val error: String? = null
)

data class ScrapeProgress(
    val completedGames: Int,
    val totalGames: Int,
    val currentGameName: String,
    val currentAction: String,
    val logMessage: String? = null,
    val isFinished: Boolean = false,
    val results: List<GameScrapeResult> = emptyList()
)
