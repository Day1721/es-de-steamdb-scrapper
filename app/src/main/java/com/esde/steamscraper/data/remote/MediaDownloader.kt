package com.esde.steamscraper.data.remote

import com.esde.steamscraper.data.model.AssetCandidate
import com.esde.steamscraper.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

sealed class DownloadOutcome {
    data class Success(val file: File, val sourceUrl: String) : DownloadOutcome()
    data class Failed(val reason: String) : DownloadOutcome()
}

class MediaDownloader(
    private val httpClient: OkHttpClient
) {
    suspend fun downloadFirstAvailable(
        candidates: List<AssetCandidate>,
        mediaSteamDir: File,
        mediaType: MediaType,
        stem: String
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        if (candidates.isEmpty()) {
            return@withContext DownloadOutcome.Failed("No URLs available")
        }

        val typeDir = File(mediaSteamDir, mediaType.esDeFolder)
        var lastError = "Not found"

        for (candidate in candidates) {
            val request = Request.Builder()
                .url(candidate.url)
                .header("User-Agent", "ES-DE-Steam-Scraper/0.1 (Android)")
                .get()
                .build()

            val attemptResult = runCatching {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        lastError = "HTTP ${response.code}"
                        return@use null
                    }
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (contentType.startsWith("text/html")) {
                        lastError = "Unexpected HTML response"
                        return@use null
                    }
                    val body = response.body ?: run {
                        lastError = "Empty response body"
                        return@use null
                    }

                    val resolvedExt = resolveExtension(contentType, candidate.extension, mediaType)
                    val targetFile = File(typeDir, "$stem.$resolvedExt")
                    targetFile.parentFile?.mkdirs()

                    val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
                    var bytesWritten = 0L
                    try {
                        body.byteStream().use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                bytesWritten = input.copyTo(output, bufferSize = 16 * 1024)
                            }
                        }
                        if (bytesWritten <= 0L) {
                            tmpFile.delete()
                            lastError = "Downloaded 0 bytes"
                            return@use null
                        }

                        // Remove any existing file for the same stem with a different extension
                        for (oldExt in mediaType.allowedExtensions) {
                            if (!oldExt.equals(resolvedExt, ignoreCase = true)) {
                                val stale = File(typeDir, "$stem.$oldExt")
                                if (stale.isFile) stale.delete()
                            }
                        }

                        if (!tmpFile.renameTo(targetFile)) {
                            if (targetFile.exists()) targetFile.delete()
                            if (!tmpFile.renameTo(targetFile)) {
                                tmpFile.copyTo(targetFile, overwrite = true)
                                tmpFile.delete()
                            }
                        }
                        DownloadOutcome.Success(targetFile, candidate.url)
                    } catch (e: Exception) {
                        tmpFile.delete()
                        throw e
                    }
                }
            }.getOrElse { ex ->
                lastError = ex.message ?: ex.javaClass.simpleName
                null
            }

            if (attemptResult != null) {
                return@withContext attemptResult
            }
        }

        DownloadOutcome.Failed(lastError)
    }

    private fun resolveExtension(
        contentType: String,
        candidateExt: String,
        mediaType: MediaType
    ): String {
        val fromContentType = when {
            contentType.contains("image/png") -> "png"
            contentType.contains("image/jpeg") || contentType.contains("image/jpg") -> "jpg"
            contentType.contains("image/webp") -> "webp"
            contentType.contains("video/mp4") -> "mp4"
            contentType.contains("video/webm") -> "webm"
            else -> null
        }
        if (fromContentType != null && fromContentType in mediaType.allowedExtensions) {
            return fromContentType
        }
        val clean = candidateExt.lowercase()
        return if (clean in mediaType.allowedExtensions) clean else mediaType.allowedExtensions.first()
    }
}
