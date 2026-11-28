package com.esde.steamscraper.data.remote

import com.esde.steamscraper.data.model.AssetCandidate
import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.SelectableScreenshot
import com.esde.steamscraper.data.model.SelectableTrailer
import com.esde.steamscraper.data.model.SteamGameMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class SteamApiClient(
    private val httpClient: OkHttpClient,
    private val apiBaseUrl: String = DEFAULT_API_BASE_URL,
    private val storeBaseUrl: String = DEFAULT_STORE_BASE_URL,
    private val assetCdnBaseUrl: String = DEFAULT_ASSET_CDN_BASE_URL,
    private val videoCdnBaseUrl: String = DEFAULT_VIDEO_CDN_BASE_URL,
    private val json: Json = defaultJson
) {
    suspend fun fetchBatchMetadata(
        appIds: List<Long>,
        language: String = "english",
        countryCode: String = "US"
    ): Map<Long, SteamGameMetadata> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<Long, SteamGameMetadata>()
        val uniqueIds = appIds.distinct()
        if (uniqueIds.isEmpty()) return@withContext result

        for (chunk in uniqueIds.chunked(BATCH_CHUNK_SIZE)) {
            val payload = StoreBrowseRequest(
                ids = chunk.map { StoreBrowseAppId(it) },
                context = StoreBrowseContext(language = language, countryCode = countryCode),
                dataRequest = StoreBrowseDataRequest()
            )
            val inputJson = json.encodeToString(payload)
            val url = "$apiBaseUrl/IStoreBrowseService/GetItems/v1/".toHttpUrl()
                .newBuilder()
                .addQueryParameter("input_json", inputJson)
                .build()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Steam IStoreBrowseService returned HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                val envelope = json.decodeFromString<StoreBrowseResponseEnvelope>(body)
                val items = envelope.response?.storeItems.orEmpty()
                for (item in items) {
                    val itemAppId = item.appid ?: item.id ?: continue
                    if (item.success != null && item.success != 1) continue
                    val mapped = mapStoreItem(itemAppId, item, language)
                    if (mapped != null) {
                        result[itemAppId] = mapped
                    }
                }
            }
        }
        result
    }

    suspend fun fetchOfficialGenres(
        appId: Long,
        language: String = "english",
        countryCode: String = "US"
    ): String? = withContext(Dispatchers.IO) {
        val url = "$storeBaseUrl/api/appdetails".toHttpUrl()
            .newBuilder()
            .addQueryParameter("appids", appId.toString())
            .addQueryParameter("filters", "genres")
            .addQueryParameter("l", language)
            .addQueryParameter("cc", countryCode)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        var attempt = 0
        while (attempt < 2) {
            attempt++
            val response = runCatching { httpClient.newCall(request).execute() }.getOrNull()
                ?: return@withContext null
            response.use { resp ->
                if (resp.code == 429) {
                    if (attempt < 2) {
                        delay(1500L)
                        return@use
                    }
                    return@withContext null
                }
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                val parsed = runCatching {
                    json.decodeFromString<Map<String, AppDetailsEntryDto>>(body)
                }.getOrNull() ?: return@withContext null

                val genres = parsed[appId.toString()]
                    ?.takeIf { it.success }
                    ?.data
                    ?.genres
                    ?.mapNotNull { it.description?.trim()?.takeIf(String::isNotEmpty) }
                    ?.distinct()
                    .orEmpty()

                return@withContext genres.takeIf { it.isNotEmpty() }?.joinToString(", ")
            }
        }
        null
    }

    internal fun mapStoreItem(
        appId: Long,
        item: StoreItemDto,
        language: String = "english"
    ): SteamGameMetadata? {
        val title = item.name?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        val description = item.basicInfo?.shortDescription
            ?.let(::cleanSteamText)
            ?.takeIf { it.isNotEmpty() }

        val developer = item.basicInfo?.developers
            ?.mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?.joinToString(", ")

        val publisher = item.basicInfo?.publishers
            ?.mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?.joinToString(", ")

        val reviewSummary = item.reviews?.summaryFiltered
            ?.takeIf { it.reviewCount > 0 && it.percentPositive != null }
            ?: item.reviews?.summaryLanguageSpecific
                ?.takeIf { it.reviewCount > 0 && it.percentPositive != null }
        val rating = reviewSummary?.percentPositive?.let { (it.coerceIn(0, 100)) / 100.0 }

        val releaseTimestamp = item.release?.originalSteamReleaseDate
            ?.takeIf { it > 0 }
            ?: item.release?.steamReleaseDate?.takeIf { it > 0 }
        val releaseDateIso = releaseTimestamp?.let(::formatUnixTimestampForEsDe)

        val fallbackGenre = mapTagIdsToGenres(item.tagids)
        val players = mapPlayerCategories(item.categories?.supportedPlayerCategoryIds.orEmpty())

        val mediaCandidates = buildMediaCandidates(appId, item, language)
        val selectableScreenshots = buildSelectableScreenshots(item)
        val selectableTrailers = buildSelectableTrailers(item)

        val firstTrailer = item.trailers?.highlights?.firstOrNull()
            ?: item.trailers?.otherTrailers?.firstOrNull()
        val adaptiveHlsUrl = firstTrailer?.adaptiveTrailers
            ?.firstOrNull { it.encoding.equals("hls_h264", ignoreCase = true) }
            ?.cdnPath
            ?.takeIf { it.isNotBlank() }
            ?.let { "$videoCdnBaseUrl/${it.trimStart('/')}" }
        val trailerMovieId = firstTrailer?.screenshotFull
            ?.substringBefore('/')
            ?.toLongOrNull()

        return SteamGameMetadata(
            appId = appId,
            name = title,
            description = description,
            rating = rating,
            releaseDateIso = releaseDateIso,
            developer = developer,
            publisher = publisher,
            genre = fallbackGenre,
            players = players,
            mediaCandidates = mediaCandidates,
            screenshots = selectableScreenshots,
            trailers = selectableTrailers,
            adaptiveTrailerHlsUrl = adaptiveHlsUrl,
            trailerMovieId = trailerMovieId
        )
    }

    private fun buildSelectableScreenshots(item: StoreItemDto): List<SelectableScreenshot> {
        val combined = (item.screenshots?.allAgesScreenshots.orEmpty() +
            item.screenshots?.matureContentScreenshots.orEmpty())
            .distinctBy { it.filename }
            .sortedBy { it.ordinal }

        return combined.mapIndexedNotNull { idx, shot ->
            val raw = shot.filename?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            val fullUrl = if (raw.startsWith("http://") || raw.startsWith("https://")) {
                raw
            } else {
                "$assetCdnBaseUrl/${raw.trimStart('/')}"
            }
            val noQuery = fullUrl.substringBefore('?')
            val query = fullUrl.substringAfter('?', "")
            val ext = noQuery.substringAfterLast('.', "jpg").lowercase().ifEmpty { "jpg" }
            val thumbUrl = if (noQuery.endsWith(".jpg", ignoreCase = true) && !noQuery.endsWith(".600x338.jpg", ignoreCase = true)) {
                val base = noQuery.removeSuffix(".jpg") + ".600x338.jpg"
                if (query.isNotEmpty()) "$base?$query" else base
            } else {
                fullUrl
            }
            SelectableScreenshot(
                ordinal = if (shot.ordinal > 0) shot.ordinal else idx + 1,
                fullUrl = fullUrl,
                thumbnailUrl = thumbUrl,
                extension = ext
            )
        }
    }

    private fun buildSelectableTrailers(item: StoreItemDto): List<SelectableTrailer> {
        val all = item.trailers?.highlights.orEmpty() + item.trailers?.otherTrailers.orEmpty()
        return all.mapIndexedNotNull { idx, trailer ->
            val candidates = buildList {
                val mp4 = trailer.microtrailer.firstOrNull {
                    it.type.equals("video/mp4", ignoreCase = true) ||
                        it.filename.orEmpty().endsWith(".mp4", ignoreCase = true)
                }
                mp4?.filename?.trim()?.takeIf { it.isNotEmpty() }?.let { fn ->
                    add(AssetCandidate("$videoCdnBaseUrl/${fn.trimStart('/')}", "mp4"))
                }
                val webm = trailer.microtrailer.firstOrNull {
                    it.type.equals("video/webm", ignoreCase = true) ||
                        it.filename.orEmpty().endsWith(".webm", ignoreCase = true)
                }
                webm?.filename?.trim()?.takeIf { it.isNotEmpty() }?.let { fn ->
                    add(AssetCandidate("$videoCdnBaseUrl/${fn.trimStart('/')}", "webm"))
                }
            }.distinctBy { it.url }

            if (candidates.isEmpty()) return@mapIndexedNotNull null

            val rawThumb = trailer.screenshotMedium?.trim()?.takeIf { it.isNotEmpty() }
                ?: trailer.screenshotFull?.trim()?.takeIf { it.isNotEmpty() }
            val thumbUrl = rawThumb?.let { raw ->
                when {
                    raw.startsWith("http://") || raw.startsWith("https://") -> raw
                    raw.startsWith("steam/") -> "$assetCdnBaseUrl/$raw"
                    else -> "$assetCdnBaseUrl/steam/apps/${raw.trimStart('/')}"
                }
            }

            SelectableTrailer(
                name = trailer.trailerName?.trim()?.takeIf { it.isNotEmpty() } ?: "Trailer ${idx + 1}",
                thumbnailUrl = thumbUrl,
                candidates = candidates
            )
        }
    }

    private fun buildMediaCandidates(
        appId: Long,
        item: StoreItemDto,
        language: String
    ): Map<MediaType, List<AssetCandidate>> {
        val cleanLang = language.trim().lowercase().ifEmpty { "english" }
        val assets = item.assets
        val urlFormat = assets?.assetUrlFormat?.takeIf { it.contains(FILENAME_TOKEN) }
            ?: "steam/apps/$appId/$FILENAME_TOKEN"

        fun resolveAssetUrl(filename: String?): String? {
            val clean = filename?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val path = urlFormat.replace(FILENAME_TOKEN, clean.trimStart('/'))
            return "$assetCdnBaseUrl/${path.trimStart('/')}"
        }

        fun extensionFromFilename(filename: String?, fallback: String): String {
            val noQuery = filename.orEmpty().substringBefore('?')
            val ext = noQuery.substringAfterLast('.', "").lowercase()
            return ext.ifEmpty { fallback }
        }

        val map = LinkedHashMap<MediaType, List<AssetCandidate>>()

        // Covers (vertical 600x900)
        val coverCandidates = buildList {
            resolveAssetUrl(assets?.libraryCapsule2x)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.libraryCapsule2x, "jpg")))
            }
            resolveAssetUrl(assets?.libraryCapsule)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.libraryCapsule, "jpg")))
            }
            if (cleanLang != "english") {
                add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/library_600x900_${cleanLang}_2x.jpg", "jpg"))
                add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/library_600x900_${cleanLang}.jpg", "jpg"))
            }
            // Fallback static paths if assets block omitted library_capsule
            add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/library_600x900_2x.jpg", "jpg"))
            add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/library_600x900.jpg", "jpg"))
        }.distinctBy { it.url }
        map[MediaType.COVER] = coverCandidates

        // Logos / Marquees (transparent PNG; try localized logo first for non-English regions)
        val marqueeCandidates = buildList {
            if (cleanLang != "english") {
                add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/logo_${cleanLang}_2x.png", "png"))
                add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/logo_${cleanLang}.png", "png"))
            }
            add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/logo_2x.png", "png"))
            add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/logo.png", "png"))
        }.distinctBy { it.url }
        map[MediaType.MARQUEE] = marqueeCandidates

        // Screenshots (first store screenshot)
        val screenshotList = item.screenshots?.allAgesScreenshots.orEmpty()
            .ifEmpty { item.screenshots?.matureContentScreenshots.orEmpty() }
        val screenshotCandidates = screenshotList
            .sortedBy { it.ordinal }
            .take(3)
            .mapNotNull { shot ->
                val raw = shot.filename?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val fullUrl = if (raw.startsWith("http://") || raw.startsWith("https://")) {
                    raw
                } else {
                    "$assetCdnBaseUrl/${raw.trimStart('/')}"
                }
                AssetCandidate(fullUrl, extensionFromFilename(raw, "jpg"))
            }
        map[MediaType.SCREENSHOT] = screenshotCandidates

        // Video trailers (v1: compact microtrailer.mp4, fallback microtrailer.webm)
        val videoCandidates = buildList {
            val trailers = item.trailers?.highlights.orEmpty()
            for (trailer in trailers.take(2)) {
                val mp4 = trailer.microtrailer.firstOrNull {
                    it.type.equals("video/mp4", ignoreCase = true) ||
                        it.filename.orEmpty().endsWith(".mp4", ignoreCase = true)
                }
                mp4?.filename?.trim()?.takeIf { it.isNotEmpty() }?.let { fn ->
                    add(AssetCandidate("$videoCdnBaseUrl/${fn.trimStart('/')}", "mp4"))
                }
                val webm = trailer.microtrailer.firstOrNull {
                    it.type.equals("video/webm", ignoreCase = true) ||
                        it.filename.orEmpty().endsWith(".webm", ignoreCase = true)
                }
                webm?.filename?.trim()?.takeIf { it.isNotEmpty() }?.let { fn ->
                    add(AssetCandidate("$videoCdnBaseUrl/${fn.trimStart('/')}", "webm"))
                }
            }
        }.distinctBy { it.url }
        map[MediaType.VIDEO] = videoCandidates

        // Fanart / Hero (wide library banner)
        val fanartCandidates = buildList {
            resolveAssetUrl(assets?.libraryHero2x)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.libraryHero2x, "jpg")))
            }
            resolveAssetUrl(assets?.libraryHero)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.libraryHero, "jpg")))
            }
            resolveAssetUrl(assets?.rawPageBackground)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.rawPageBackground, "jpg")))
            }
            add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/library_hero_2x.jpg", "jpg"))
            add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/library_hero.jpg", "jpg"))
        }.distinctBy { it.url }
        map[MediaType.FANART] = fanartCandidates

        // Titlescreens / Header (store header capsule)
        val titleCandidates = buildList {
            resolveAssetUrl(assets?.header2x)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.header2x, "jpg")))
            }
            resolveAssetUrl(assets?.header)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.header, "jpg")))
            }
            resolveAssetUrl(assets?.mainCapsule2x)?.let {
                add(AssetCandidate(it, extensionFromFilename(assets?.mainCapsule2x, "jpg")))
            }
            add(AssetCandidate("$assetCdnBaseUrl/steam/apps/$appId/header.jpg", "jpg"))
        }.distinctBy { it.url }
        map[MediaType.TITLESCREEN] = titleCandidates

        return map
    }

    internal fun formatUnixTimestampForEsDe(epochSeconds: Long): String {
        val date = Instant.ofEpochSecond(epochSeconds).atZone(ZoneOffset.UTC).toLocalDate()
        return ES_DE_DATE_FORMATTER.format(date) + "T000000"
    }

    internal fun mapPlayerCategories(categoryIds: List<Int>): String? {
        if (categoryIds.isEmpty()) return null
        val ids = categoryIds.toSet()
        val hasSingle = 2 in ids
        val hasMulti = (1 in ids) || (9 in ids) || (20 in ids) || (36 in ids) ||
            (37 in ids) || (38 in ids) || (39 in ids) || (49 in ids)
        return when {
            hasSingle && hasMulti -> "1-2+"
            hasSingle -> "1"
            hasMulti -> "2+"
            else -> null
        }
    }

    internal fun mapTagIdsToGenres(tagIds: List<Int>): String? {
        val matched = tagIds.mapNotNull { STEAM_GENRE_TAG_MAP[it] }.distinct()
        return matched.take(3).takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    private fun cleanSteamText(input: String): String {
        return input
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(HTML_TAG_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    companion object {
        const val DEFAULT_API_BASE_URL = "https://api.steampowered.com"
        const val DEFAULT_STORE_BASE_URL = "https://store.steampowered.com"
        const val DEFAULT_ASSET_CDN_BASE_URL = "https://shared.akamai.steamstatic.com/store_item_assets"
        const val DEFAULT_VIDEO_CDN_BASE_URL = "https://video.akamai.steamstatic.com/store_trailers"
        private const val FILENAME_TOKEN = "\${FILENAME}"
        private const val BATCH_CHUNK_SIZE = 25
        private const val USER_AGENT = "ES-DE-Steam-Scraper/0.1 (Android)"

        private val ES_DE_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd")
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val MULTI_SPACE_REGEX = Regex("[ \\t\\r\\n]+")

        val defaultJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            encodeDefaults = true
        }

        // Standard Steam Genre Tag IDs used as offline fallback when appdetails is rate-limited
        private val STEAM_GENRE_TAG_MAP = mapOf(
            19 to "Action",
            21 to "Adventure",
            122 to "RPG",
            9 to "Strategy",
            492 to "Indie",
            599 to "Simulation",
            597 to "Casual",
            699 to "Racing",
            701 to "Sports",
            128 to "Massively Multiplayer",
            113 to "Free To Play",
            1664 to "Puzzle",
            1625 to "Platformer",
            1774 to "Shooter",
            1743 to "Fighting",
            1667 to "Horror",
            1716 to "Roguelike",
            3959 to "Roguelite"
        )
    }
}
