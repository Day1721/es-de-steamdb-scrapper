package com.esde.steamscraper.data.remote

import com.esde.steamscraper.data.model.AssetCandidate
import com.esde.steamscraper.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class SteamGridDbResponse(
    val success: Boolean = false,
    val data: List<SteamGridDbAsset> = emptyList()
)

@Serializable
private data class SteamGridDbAsset(
    val url: String? = null,
    val mime: String? = null
)

class SteamGridDbClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val json: Json = SteamApiClient.defaultJson
) {
    suspend fun fetchFallbackCandidates(
        appId: Long,
        mediaType: MediaType,
        apiKey: String
    ): List<AssetCandidate> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@withContext emptyList()

        val endpoint = when (mediaType) {
            MediaType.COVER -> "$baseUrl/grids/steam/$appId?dimensions=600x900"
            MediaType.MARQUEE -> "$baseUrl/logos/steam/$appId"
            MediaType.FANART -> "$baseUrl/heroes/steam/$appId"
            else -> return@withContext emptyList()
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $cleanKey")
            .header("User-Agent", "ES-DE-Steam-Scraper/0.1 (Android)")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<SteamGridDbResponse>(body)
                if (!parsed.success) return@use emptyList()
                parsed.data.take(3).mapNotNull { item ->
                    val url = item.url?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val ext = extensionFromMimeOrUrl(item.mime, url, mediaType)
                    AssetCandidate(url = url, extension = ext)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun extensionFromMimeOrUrl(mime: String?, url: String, mediaType: MediaType): String {
        return when (mime?.lowercase()) {
            "image/png" -> "png"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/webp" -> "webp"
            else -> {
                val fromUrl = url.substringBefore('?').substringAfterLast('.', "").lowercase()
                if (fromUrl in mediaType.allowedExtensions) fromUrl
                else if (mediaType == MediaType.MARQUEE) "png" else "jpg"
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.steamgriddb.com/api/v2"
    }
}
