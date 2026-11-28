package com.esde.steamscraper.data.esde

import com.esde.steamscraper.data.model.MiximageConfig
import com.esde.steamscraper.data.model.ResolvedEsDePaths
import com.esde.steamscraper.data.model.ScrapeSettings
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class EsDePathResolver(
    private val storageRootsProvider: () -> List<File> = ::defaultAndroidStorageRoots
) {
    fun resolve(settings: ScrapeSettings): ResolvedEsDePaths {
        val detectedEsDeDir = findEsDeDirectory()
        val esDeDir = if (settings.customEsDeDirPath.isNotBlank()) {
            File(settings.customEsDeDirPath.trim())
        } else {
            detectedEsDeDir ?: File(DEFAULT_INTERNAL_STORAGE, "ES-DE")
        }

        val esSettings = parseEsSettings(File(esDeDir, "settings/es_settings.xml"))
        val romRootDir = esSettings.romDirectory?.takeIf { it.isNotBlank() }?.let { File(it) }
            ?: File(esDeDir.parentFile ?: File(DEFAULT_INTERNAL_STORAGE), "ROMs")

        val customSteamPath = parseCustomSteamSystemPath(
            File(esDeDir, "custom_systems/es_systems.xml"),
            romRootDir
        )

        val romsSteamDir = when {
            settings.customRomsSteamPath.isNotBlank() -> File(settings.customRomsSteamPath.trim())
            customSteamPath != null -> customSteamPath
            else -> File(romRootDir, "steam")
        }

        val mediaRootDir = when {
            settings.customMediaDirPath.isNotBlank() -> File(settings.customMediaDirPath.trim())
            !esSettings.mediaDirectory.isNullOrBlank() -> File(esSettings.mediaDirectory)
            else -> File(esDeDir, "downloaded_media")
        }

        val mediaSteamDir = if (mediaRootDir.name.equals("steam", ignoreCase = true)) {
            mediaRootDir
        } else {
            File(mediaRootDir, "steam")
        }

        val gamelistFile = File(esDeDir, "gamelists/steam/gamelist.xml")
        val autoDetected = detectedEsDeDir != null && settings.customEsDeDirPath.isBlank()
        val note = buildString {
            if (settings.customEsDeDirPath.isNotBlank() || settings.customRomsSteamPath.isNotBlank()) {
                append("Using custom path overrides")
            } else if (detectedEsDeDir != null) {
                append("Auto-detected from ${File(detectedEsDeDir, "settings/es_settings.xml").path}")
            } else {
                append("ES-DE settings not found; using default Android paths")
            }
        }

        return ResolvedEsDePaths(
            esDeDir = esDeDir,
            romsSteamDir = romsSteamDir,
            gamelistFile = gamelistFile,
            mediaSteamDir = mediaSteamDir,
            autoDetected = autoDetected,
            detectionNote = note
        )
    }

    private fun findEsDeDirectory(): File? {
        val roots = storageRootsProvider()
        // First prefer a root that actually contains ES-DE/settings/es_settings.xml
        roots.firstNotNullOfOrNull { root ->
            val candidate = File(root, "ES-DE")
            if (File(candidate, "settings/es_settings.xml").isFile) candidate else null
        }?.let { return it }

        // Next accept any existing ES-DE directory
        return roots.firstNotNullOfOrNull { root ->
            val candidate = File(root, "ES-DE")
            if (candidate.isDirectory) candidate else null
        }
    }

    internal data class EsSettingsValues(
        val romDirectory: String? = null,
        val mediaDirectory: String? = null
    )

    internal fun parseEsSettings(file: File): EsSettingsValues {
        if (!file.isFile) return EsSettingsValues()
        return runCatching {
            // ES-DE writes es_settings.xml as top-level <bool>/<int>/<string> elements without a single XML root.
            // Strip any XML declaration and wrap in a synthetic <root> element so DOM parsing handles both formats.
            val raw = file.readText(Charsets.UTF_8)
                .removePrefix("\uFEFF")
                .replace(Regex("""<\?xml[^>]*\?>"""), "")
            val wrapped = "<root>\n$raw\n</root>"
            val doc = newSafeDocumentBuilder().parse(wrapped.byteInputStream(Charsets.UTF_8))
            val strings = doc.getElementsByTagName("string")
            var romDir: String? = null
            var mediaDir: String? = null
            for (i in 0 until strings.length) {
                val el = strings.item(i) as? Element ?: continue
                when (el.getAttribute("name")) {
                    "ROMDirectory" -> romDir = el.getAttribute("value").trim().ifEmpty { null }
                    "MediaDirectory" -> mediaDir = el.getAttribute("value").trim().ifEmpty { null }
                }
            }
            EsSettingsValues(romDirectory = romDir, mediaDirectory = mediaDir)
        }.getOrDefault(EsSettingsValues())
    }

    fun parseMiximageConfig(esSettingsFile: File): MiximageConfig {
        if (!esSettingsFile.isFile) return MiximageConfig()
        return runCatching {
            val raw = esSettingsFile.readText(Charsets.UTF_8)
                .removePrefix("\uFEFF")
                .replace(Regex("""<\?xml[^>]*\?>"""), "")
            val wrapped = "<root>\n$raw\n</root>"
            val doc = newSafeDocumentBuilder().parse(wrapped.byteInputStream(Charsets.UTF_8))

            val bools = mutableMapOf<String, Boolean>()
            val boolNodes = doc.getElementsByTagName("bool")
            for (i in 0 until boolNodes.length) {
                val el = boolNodes.item(i) as? Element ?: continue
                val name = el.getAttribute("name")
                val value = el.getAttribute("value").trim()
                if (name.isNotEmpty() && (value.equals("true", true) || value.equals("false", true))) {
                    bools[name] = value.equals("true", true)
                }
            }

            val strings = mutableMapOf<String, String>()
            val stringNodes = doc.getElementsByTagName("string")
            for (i in 0 until stringNodes.length) {
                val el = stringNodes.item(i) as? Element ?: continue
                val name = el.getAttribute("name")
                val value = el.getAttribute("value").trim()
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    strings[name] = value
                }
            }

            val defaults = MiximageConfig()
            MiximageConfig(
                resolution = strings["MiximageResolution"] ?: defaults.resolution,
                boxSize = strings["MiximageBoxSize"] ?: defaults.boxSize,
                physicalMediaSize = strings["MiximagePhysicalMediaSize"] ?: defaults.physicalMediaSize,
                includeMarquee = bools["MiximageIncludeMarquee"] ?: defaults.includeMarquee,
                includeBox = bools["MiximageIncludeBox"] ?: defaults.includeBox,
                coverFallback = bools["MiximageCoverFallback"] ?: defaults.coverFallback,
                includePhysicalMedia = bools["MiximageIncludePhysicalMedia"] ?: defaults.includePhysicalMedia,
                removeLetterboxes = bools["MiximageRemoveLetterboxes"] ?: defaults.removeLetterboxes,
                removePillarboxes = bools["MiximageRemovePillarboxes"] ?: defaults.removePillarboxes,
                rotateHorizontalBoxes = bools["MiximageRotateHorizontalBoxes"] ?: defaults.rotateHorizontalBoxes,
                screenshotHorizontalFit = strings["MiximageScreenshotHorizontalFit"] ?: defaults.screenshotHorizontalFit,
                screenshotVerticalFit = strings["MiximageScreenshotVerticalFit"] ?: defaults.screenshotVerticalFit,
                screenshotAspectThreshold = strings["MiximageScreenshotAspectThreshold"] ?: defaults.screenshotAspectThreshold,
                screenshotBlankAreasColor = strings["MiximageScreenshotBlankAreasColor"] ?: defaults.screenshotBlankAreasColor,
                screenshotScaling = strings["MiximageScreenshotScaling"] ?: defaults.screenshotScaling,
                fileFormat = strings["MiximageFileFormat"] ?: defaults.fileFormat
            )
        }.getOrDefault(MiximageConfig())
    }

    internal fun parseCustomSteamSystemPath(file: File, romRootDir: File): File? {
        if (!file.isFile) return null
        return runCatching {
            val doc = newSafeDocumentBuilder().parse(file)
            val systems = doc.getElementsByTagName("system")
            for (i in 0 until systems.length) {
                val el = systems.item(i) as? Element ?: continue
                val name = el.getElementsByTagName("name").item(0)?.textContent?.trim()
                if (name.equals("steam", ignoreCase = true)) {
                    val rawPath = el.getElementsByTagName("path").item(0)?.textContent?.trim()
                    if (!rawPath.isNullOrEmpty()) {
                        val expanded = rawPath.replace("%ROMPATH%", romRootDir.path)
                        return@runCatching File(expanded)
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun newSafeDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        isExpandEntityReferences = false
    }.newDocumentBuilder()

    companion object {
        const val DEFAULT_INTERNAL_STORAGE = "/storage/emulated/0"

        fun defaultAndroidStorageRoots(): List<File> {
            val roots = mutableListOf<File>()
            val primary = File(DEFAULT_INTERNAL_STORAGE)
            roots.add(primary)
            val storageDir = File("/storage")
            storageDir.listFiles()?.forEach { child ->
                if (child.isDirectory &&
                    child.name != "emulated" &&
                    child.name != "self" &&
                    child.canRead()
                ) {
                    roots.add(child)
                }
            }
            return roots
        }
    }
}
