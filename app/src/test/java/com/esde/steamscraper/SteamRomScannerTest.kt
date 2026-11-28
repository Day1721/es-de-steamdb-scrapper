package com.esde.steamscraper

import com.esde.steamscraper.data.esde.GamelistXmlManager
import com.esde.steamscraper.data.esde.SteamRomScanner
import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.ResolvedEsDePaths
import com.esde.steamscraper.data.model.SteamGameMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SteamRomScannerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `scans steam files including nested folders and detects existing media and metadata`() {
        val root = tempFolder.root
        val romsSteam = File(root, "ROMs/steam").apply { mkdirs() }
        val esDeDir = File(root, "ES-DE").apply { mkdirs() }
        val mediaSteam = File(esDeDir, "downloaded_media/steam").apply { mkdirs() }
        val gamelistFile = File(esDeDir, "gamelists/steam/gamelist.xml")

        File(romsSteam, "Hades.steam").writeText("1145360\n")
        File(romsSteam, "Indie/Celeste.STEAM").apply {
            parentFile?.mkdirs()
            writeText("  504230  ")
        }
        File(romsSteam, "Broken.steam").writeText("not-a-number")
        File(romsSteam, "Notes.txt").writeText("ignore me")

        // Pre-populate cover + video for Hades and metadata for Hades
        File(mediaSteam, "covers/Hades.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        File(mediaSteam, "videos/Hades.mp4").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(4, 5, 6))
        }
        File(mediaSteam, "marquees/Indie/Celeste.png").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(7, 8, 9))
        }

        val xmlManager = GamelistXmlManager()
        xmlManager.mergeAndWrite(
            gamelistFile = gamelistFile,
            updates = mapOf("./Hades.steam" to SteamGameMetadata(appId = 1145360L, name = "Hades"))
        )

        val paths = ResolvedEsDePaths(
            esDeDir = esDeDir,
            romsSteamDir = romsSteam,
            gamelistFile = gamelistFile,
            mediaSteamDir = mediaSteam,
            autoDetected = true,
            detectionNote = "test"
        )

        val entries = SteamRomScanner(xmlManager).scan(paths)
        assertEquals(3, entries.size)

        val broken = entries.first { it.displayName == "Broken" }
        assertNull(broken.appId)
        assertNotNull(broken.parseError)

        val hades = entries.first { it.displayName == "Hades" }
        assertEquals(1145360L, hades.appId)
        assertEquals("Hades.steam", hades.relativePath)
        assertEquals("./Hades.steam", hades.gamelistPath)
        assertTrue(hades.hasMetadata)
        assertEquals(setOf(MediaType.COVER, MediaType.VIDEO), hades.existingMedia)
        assertNotNull(hades.coverFile)

        val celeste = entries.first { it.displayName == "Celeste" }
        assertEquals(504230L, celeste.appId)
        assertEquals("Indie/Celeste.STEAM", celeste.relativePath)
        assertEquals("Indie/Celeste", celeste.stem)
        assertFalse(celeste.hasMetadata)
        assertEquals(setOf(MediaType.MARQUEE), celeste.existingMedia)
    }

    @Test
    fun `parses fallback steam url and key value formats`() {
        val scanner = SteamRomScanner()
        val urlFile = tempFolder.newFile("Portal2.steam").apply {
            writeText("steam://rungameid/620\n")
        }
        val kvFile = tempFolder.newFile("HalfLife2.steam").apply {
            writeText("appid=220")
        }

        assertEquals(620L, scanner.parseAppId(urlFile).first)
        assertEquals(220L, scanner.parseAppId(kvFile).first)
    }
}
