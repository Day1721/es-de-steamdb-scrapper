package com.esde.steamscraper.data.esde

import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.ResolvedEsDePaths
import com.esde.steamscraper.data.model.SteamRomEntry
import java.io.File

class SteamRomScanner(
    private val gamelistXmlManager: GamelistXmlManager = GamelistXmlManager()
) {
    fun scan(paths: ResolvedEsDePaths): List<SteamRomEntry> {
        val romDir = paths.romsSteamDir
        if (!romDir.isDirectory) return emptyList()

        val existingMetadataPaths = gamelistXmlManager.readExistingGamePaths(paths.gamelistFile)

        val steamFiles = romDir.walkTopDown()
            .filter { it.isFile && it.extension.equals("steam", ignoreCase = true) }
            .sortedBy { it.relativeTo(romDir).path.lowercase() }
            .toList()

        return steamFiles.map { file ->
            val relativePath = file.relativeTo(romDir).path.replace('\\', '/')
            val stem = relativePath.substringBeforeLast('.')
            val displayName = file.nameWithoutExtension
            val (appId, parseError) = parseAppId(file)
            val existingMedia = mutableSetOf<MediaType>()
            var coverFile: File? = null

            for (mediaType in MediaType.entries) {
                val found = findExistingMediaFile(paths.mediaSteamDir, mediaType, stem)
                if (found != null) {
                    existingMedia.add(mediaType)
                    if (mediaType == MediaType.COVER) {
                        coverFile = found
                    }
                }
            }

            SteamRomEntry(
                file = file,
                relativePath = relativePath,
                stem = stem,
                displayName = displayName,
                appId = appId,
                parseError = parseError,
                hasMetadata = "./$relativePath" in existingMetadataPaths,
                existingMedia = existingMedia,
                coverFile = coverFile
            )
        }
    }

    internal fun parseAppId(file: File): Pair<Long?, String?> {
        val raw = runCatching { file.readText(Charsets.UTF_8) }
            .getOrElse { return null to "Unable to read file: ${it.message}" }
            .removePrefix("\uFEFF")
            .trim()

        if (raw.isEmpty()) {
            return null to "Empty .steam file"
        }

        // Primary format (GameNative / GameHub / Pluvia): file contains only the numeric Steam AppID
        BARE_APP_ID_REGEX.matchEntire(raw)?.let { match ->
            val id = match.groupValues[1].toLongOrNull()
            if (id != null && id > 0) return id to null
        }

        // Friendly fallback for URL or key=value lines inside a .steam file
        STEAM_URL_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { id ->
            if (id > 0) return id to null
        }
        KEY_VALUE_APP_ID_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { id ->
            if (id > 0) return id to null
        }

        // First non-empty line that is strictly digits
        raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && BARE_APP_ID_REGEX.matches(it) }
            ?.toLongOrNull()
            ?.takeIf { it > 0 }
            ?.let { return it to null }

        return null to "No valid numeric Steam AppID found"
    }

    fun findExistingMediaFile(mediaSteamDir: File, mediaType: MediaType, stem: String): File? {
        val typeDir = File(mediaSteamDir, mediaType.esDeFolder)
        if (!typeDir.isDirectory) return null
        for (ext in mediaType.allowedExtensions) {
            val candidate = File(typeDir, "$stem.$ext")
            if (candidate.isFile && candidate.length() > 0L) {
                return candidate
            }
        }
        return null
    }

    companion object {
        private val BARE_APP_ID_REGEX = Regex("""^(\d{1,10})$""")
        private val STEAM_URL_REGEX = Regex("""steam://(?:rungameid|run)/(\d{1,10})""", RegexOption.IGNORE_CASE)
        private val KEY_VALUE_APP_ID_REGEX = Regex("""(?:steam_?appid|appid)\s*[:=]\s*(\d{1,10})""", RegexOption.IGNORE_CASE)
    }
}
