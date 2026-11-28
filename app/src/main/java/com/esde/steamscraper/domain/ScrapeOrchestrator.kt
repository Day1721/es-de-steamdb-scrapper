package com.esde.steamscraper.domain

import com.esde.steamscraper.data.esde.EsDeMiximageGenerator
import com.esde.steamscraper.data.esde.EsDePathResolver
import com.esde.steamscraper.data.esde.GamelistXmlManager
import com.esde.steamscraper.data.esde.SteamRomScanner
import com.esde.steamscraper.data.model.GameScrapeResult
import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.ResolvedEsDePaths
import com.esde.steamscraper.data.model.ScrapeProgress
import com.esde.steamscraper.data.model.ScrapeSettings
import com.esde.steamscraper.data.model.SteamGameMetadata
import com.esde.steamscraper.data.model.SteamRomEntry
import com.esde.steamscraper.data.remote.DownloadOutcome
import com.esde.steamscraper.data.remote.MediaDownloader
import com.esde.steamscraper.data.remote.SteamApiClient
import com.esde.steamscraper.data.remote.SteamGridDbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

import java.io.File

class ScrapeOrchestrator(
    private val steamApiClient: SteamApiClient,
    private val steamGridDbClient: SteamGridDbClient,
    private val mediaDownloader: MediaDownloader,
    private val gamelistXmlManager: GamelistXmlManager,
    private val romScanner: SteamRomScanner,
    private val pathResolver: EsDePathResolver = EsDePathResolver(),
    private val miximageGenerator: EsDeMiximageGenerator = EsDeMiximageGenerator()
) {
    fun scrape(
        entries: List<SteamRomEntry>,
        paths: ResolvedEsDePaths,
        settings: ScrapeSettings
    ): Flow<ScrapeProgress> = flow {
        val validEntries = entries.filter { it.appId != null }
        val total = validEntries.size
        if (total == 0) {
            emit(
                ScrapeProgress(
                    completedGames = 0,
                    totalGames = 0,
                    currentGameName = "",
                    currentAction = "No valid .steam files selected",
                    logMessage = "Nothing to scrape: no selected files contained a valid numeric AppID.",
                    isFinished = true
                )
            )
            return@flow
        }

        val enabledMedia = settings.enabledMediaTypes()
        val networkMedia = enabledMedia.filterNot { it.isLocallyGenerated }
        val generateMiximage = MediaType.MIXIMAGE in enabledMedia
        val miximageConfig = if (generateMiximage) {
            pathResolver.parseMiximageConfig(File(paths.esDeDir, "settings/es_settings.xml"))
        } else null

        if (!settings.scrapeMetadata && enabledMedia.isEmpty()) {
            emit(
                ScrapeProgress(
                    completedGames = 0,
                    totalGames = total,
                    currentGameName = "",
                    currentAction = "Enable at least one metadata or media toggle",
                    logMessage = "Skipped: all metadata and media toggles are turned off.",
                    isFinished = true
                )
            )
            return@flow
        }

        val entriesByLocale = validEntries.groupBy {
            settings.regionFor(it.relativePath) to settings.languageFor(it.relativePath)
        }
        val metadataByLocaleAndAppId = LinkedHashMap<Triple<String, String, Long>, SteamGameMetadata>()

        emit(
            ScrapeProgress(
                completedGames = 0,
                totalGames = total,
                currentGameName = "Steam API",
                currentAction = "Fetching metadata for $total games across ${entriesByLocale.size} region(s)...",
                logMessage = "Querying Steam IStoreBrowseService for $total games (${entriesByLocale.keys.joinToString(", ") { "${it.first}/${it.second}" }})..."
            )
        )

        try {
            for ((locale, localeEntries) in entriesByLocale) {
                currentCoroutineContext().ensureActive()
                val (region, language) = locale
                val localeAppIds = localeEntries.mapNotNull { it.appId }.distinct()
                val batch = steamApiClient.fetchBatchMetadata(
                    appIds = localeAppIds,
                    language = language,
                    countryCode = region
                )
                for ((id, meta) in batch) {
                    metadataByLocaleAndAppId[Triple(region, language, id)] = meta
                }
                emit(
                    ScrapeProgress(
                        completedGames = 0,
                        totalGames = total,
                        currentGameName = "Steam API [$region/$language]",
                        currentAction = "Resolved ${batch.size}/${localeAppIds.size} games for $region ($language)",
                        logMessage = "Steam [$region/$language] returned metadata for ${batch.size} of ${localeAppIds.size} unique AppIDs."
                    )
                )
            }
        } catch (e: Exception) {
            emit(
                ScrapeProgress(
                    completedGames = 0,
                    totalGames = total,
                    currentGameName = "",
                    currentAction = "Failed to reach Steam API",
                    logMessage = "Steam API batch request failed: ${e.message}",
                    isFinished = true
                )
            )
            return@flow
        }

        val pendingXmlUpdates = LinkedHashMap<String, SteamGameMetadata>()
        val results = mutableListOf<GameScrapeResult>()
        var completed = 0

        try {
            for (entry in validEntries) {
                currentCoroutineContext().ensureActive()
                val appId = entry.appId!!
                val region = settings.regionFor(entry.relativePath)
                val language = settings.languageFor(entry.relativePath)
                val baseMeta = metadataByLocaleAndAppId[Triple(region, language, appId)]

                if (baseMeta == null) {
                    // AppID may be delisted/private/region-locked on Steam Store; try SteamGridDB fallback if key is set
                    if (settings.steamGridDbApiKey.isNotBlank() && networkMedia.isNotEmpty()) {
                        val downloaded = mutableSetOf<MediaType>()
                        val skipped = mutableSetOf<MediaType>()
                        val failed = mutableMapOf<MediaType, String>()
                        for (mediaType in networkMedia) {
                            currentCoroutineContext().ensureActive()
                            if (!settings.overwriteExisting &&
                                romScanner.findExistingMediaFile(paths.mediaSteamDir, mediaType, entry.stem) != null
                            ) {
                                skipped.add(mediaType)
                                continue
                            }
                            val fallbackCandidates = steamGridDbClient.fetchFallbackCandidates(
                                appId = appId,
                                mediaType = mediaType,
                                apiKey = settings.steamGridDbApiKey
                            )
                            if (fallbackCandidates.isNotEmpty()) {
                                when (val out = mediaDownloader.downloadFirstAvailable(
                                    fallbackCandidates, paths.mediaSteamDir, mediaType, entry.stem
                                )) {
                                    is DownloadOutcome.Success -> downloaded.add(mediaType)
                                    is DownloadOutcome.Failed -> failed[mediaType] = out.reason
                                }
                            } else {
                                failed[mediaType] = "Not found on Steam or SteamGridDB"
                            }
                        }
                        results.add(
                            GameScrapeResult(
                                entry = entry,
                                downloadedMedia = downloaded,
                                skippedMedia = skipped,
                                failedMedia = failed,
                                error = "AppID $appId not returned by Steam Store [$region]"
                            )
                        )
                    } else {
                        results.add(
                            GameScrapeResult(
                                entry = entry,
                                error = "AppID $appId not found on Steam Store [$region]"
                            )
                        )
                    }
                    completed++
                    emit(
                        ScrapeProgress(
                            completedGames = completed,
                            totalGames = total,
                            currentGameName = entry.displayName,
                            currentAction = "Not found on Steam Store [$region] (AppID $appId)",
                            logMessage = "[WARN] ${entry.displayName} ($appId) [$region]: not returned by Steam Store",
                            results = results.toList()
                        )
                    )
                    continue
                }

                var effectiveMeta = baseMeta
                var metadataUpdated = false

                // 1. Metadata XML
                if (settings.scrapeMetadata && (settings.overwriteExisting || !entry.hasMetadata)) {
                    emit(
                        ScrapeProgress(
                            completedGames = completed,
                            totalGames = total,
                            currentGameName = entry.displayName,
                            currentAction = "Fetching genres & metadata [$region]..."
                        )
                    )
                    val officialGenres = steamApiClient.fetchOfficialGenres(appId, language, region)
                    if (!officialGenres.isNullOrBlank()) {
                        effectiveMeta = effectiveMeta.copy(genre = officialGenres)
                    }
                    pendingXmlUpdates[entry.gamelistPath] = effectiveMeta
                    metadataUpdated = true
                    delay(200L) // Polite spacing for store.steampowered.com/api/appdetails
                }

                // 2. Network media downloads
                val downloaded = mutableSetOf<MediaType>()
                val skipped = mutableSetOf<MediaType>()
                val failed = mutableMapOf<MediaType, String>()

                for (mediaType in networkMedia) {
                    currentCoroutineContext().ensureActive()
                    val existingFile = romScanner.findExistingMediaFile(
                        mediaSteamDir = paths.mediaSteamDir,
                        mediaType = mediaType,
                        stem = entry.stem
                    )
                    if (existingFile != null && !settings.overwriteExisting) {
                        skipped.add(mediaType)
                        continue
                    }

                    emit(
                        ScrapeProgress(
                            completedGames = completed,
                            totalGames = total,
                            currentGameName = entry.displayName,
                            currentAction = "Downloading ${mediaType.label}..."
                        )
                    )

                    val primaryCandidates = effectiveMeta.mediaCandidates[mediaType].orEmpty()
                    var outcome = mediaDownloader.downloadFirstAvailable(
                        candidates = primaryCandidates,
                        mediaSteamDir = paths.mediaSteamDir,
                        mediaType = mediaType,
                        stem = entry.stem
                    )

                    if (outcome is DownloadOutcome.Failed && settings.steamGridDbApiKey.isNotBlank()) {
                        val sgdbCandidates = steamGridDbClient.fetchFallbackCandidates(
                            appId = appId,
                            mediaType = mediaType,
                            apiKey = settings.steamGridDbApiKey
                        )
                        if (sgdbCandidates.isNotEmpty()) {
                            outcome = mediaDownloader.downloadFirstAvailable(
                                candidates = sgdbCandidates,
                                mediaSteamDir = paths.mediaSteamDir,
                                mediaType = mediaType,
                                stem = entry.stem
                            )
                        }
                    }

                    when (outcome) {
                        is DownloadOutcome.Success -> downloaded.add(mediaType)
                        is DownloadOutcome.Failed -> failed[mediaType] = outcome.reason
                    }
                }

                // 3. Locally generated ES-DE Miximage (after screenshot/cover/marquee are available)
                if (generateMiximage && miximageConfig != null) {
                    currentCoroutineContext().ensureActive()
                    val existingMix = romScanner.findExistingMediaFile(
                        mediaSteamDir = paths.mediaSteamDir,
                        mediaType = MediaType.MIXIMAGE,
                        stem = entry.stem
                    )
                    val inputsUpdated = (MediaType.SCREENSHOT in downloaded) ||
                        (MediaType.COVER in downloaded) ||
                        (MediaType.MARQUEE in downloaded)
                    if (existingMix != null && !settings.overwriteExisting && !inputsUpdated) {
                        skipped.add(MediaType.MIXIMAGE)
                    } else {
                        emit(
                            ScrapeProgress(
                                completedGames = completed,
                                totalGames = total,
                                currentGameName = entry.displayName,
                                currentAction = "Generating ES-DE miximage..."
                            )
                        )
                        when (val mixResult = miximageGenerator.generate(
                            mediaSteamDir = paths.mediaSteamDir,
                            stem = entry.stem,
                            config = miximageConfig
                        )) {
                            is EsDeMiximageGenerator.Result.Success -> downloaded.add(MediaType.MIXIMAGE)
                            is EsDeMiximageGenerator.Result.Skipped -> failed[MediaType.MIXIMAGE] = mixResult.reason
                            is EsDeMiximageGenerator.Result.Failed -> failed[MediaType.MIXIMAGE] = mixResult.reason
                        }
                    }
                }

                val gameResult = GameScrapeResult(
                    entry = entry,
                    metadataUpdated = metadataUpdated,
                    downloadedMedia = downloaded,
                    skippedMedia = skipped,
                    failedMedia = failed
                )
                results.add(gameResult)
                completed++

                // Periodically flush gamelist.xml so progress is durable
                if (pendingXmlUpdates.size >= 10) {
                    flushGamelist(paths, pendingXmlUpdates, settings)
                }

                val summaryParts = buildList {
                    if (metadataUpdated) add("XML")
                    if (downloaded.isNotEmpty()) add("DL:${downloaded.joinToString(",") { it.badge }}")
                    if (skipped.isNotEmpty()) add("Skip:${skipped.joinToString(",") { it.badge }}")
                    if (failed.isNotEmpty()) add("Miss:${failed.keys.joinToString(",") { it.badge }}")
                }.joinToString(" | ").ifEmpty { "Up to date" }

                emit(
                    ScrapeProgress(
                        completedGames = completed,
                        totalGames = total,
                        currentGameName = entry.displayName,
                        currentAction = summaryParts,
                        logMessage = "[OK] ${entry.displayName} ($appId) [$region/$language]: $summaryParts",
                        results = results.toList()
                    )
                )
            }
        } finally {
            if (pendingXmlUpdates.isNotEmpty()) {
                withContext(NonCancellable) {
                    flushGamelist(paths, pendingXmlUpdates, settings)
                }
            }
        }

        val totalXml = results.count { it.metadataUpdated }
        val totalMediaDl = results.sumOf { it.downloadedMedia.size }
        val totalErrors = results.count { it.error != null }

        emit(
            ScrapeProgress(
                completedGames = completed,
                totalGames = total,
                currentGameName = "",
                currentAction = "Done: $totalXml XML updated, $totalMediaDl media downloaded" +
                    if (totalErrors > 0) ", $totalErrors missing on Steam" else "",
                logMessage = "Finished scraping $completed/$total games ($totalXml metadata entries written, $totalMediaDl media files downloaded).",
                isFinished = true,
                results = results.toList()
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun flushGamelist(
        paths: ResolvedEsDePaths,
        pendingXmlUpdates: MutableMap<String, SteamGameMetadata>,
        settings: ScrapeSettings
    ) {
        if (pendingXmlUpdates.isEmpty()) return
        gamelistXmlManager.mergeAndWrite(
            gamelistFile = paths.gamelistFile,
            updates = pendingXmlUpdates.toMap(),
            preserveUserMetadata = settings.preserveUserMetadata,
            overwriteExistingFields = settings.overwriteExisting
        )
        pendingXmlUpdates.clear()
    }
}
