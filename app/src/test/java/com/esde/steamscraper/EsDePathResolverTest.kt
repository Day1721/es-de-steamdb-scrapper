package com.esde.steamscraper

import com.esde.steamscraper.data.esde.EsDePathResolver
import com.esde.steamscraper.data.model.ScrapeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EsDePathResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `auto detects ROMDirectory and MediaDirectory from es_settings xml`() {
        val storageRoot = tempFolder.newFolder("internal")
        val sdRoot = tempFolder.newFolder("sdcard")
        val esDeDir = File(storageRoot, "ES-DE").apply { mkdirs() }
        val settingsFile = File(esDeDir, "settings/es_settings.xml").apply {
            parentFile?.mkdirs()
            writeText(
                """
                <?xml version="1.0"?>
                <string name="MediaDirectory" value="${sdRoot.path}/CustomMedia" />
                <string name="ROMDirectory" value="${sdRoot.path}/ROMs" />
                """.trimIndent()
            )
        }
        assertTrue(settingsFile.isFile)

        val resolver = EsDePathResolver(storageRootsProvider = { listOf(storageRoot, sdRoot) })
        val resolved = resolver.resolve(ScrapeSettings())

        assertTrue(resolved.autoDetected)
        assertEquals(esDeDir.path, resolved.esDeDir.path)
        assertEquals(File(sdRoot, "ROMs/steam").path, resolved.romsSteamDir.path)
        assertEquals(File(sdRoot, "CustomMedia/steam").path, resolved.mediaSteamDir.path)
        assertEquals(File(esDeDir, "gamelists/steam/gamelist.xml").path, resolved.gamelistFile.path)
    }

    @Test
    fun `respects custom_systems es_systems xml steam path override`() {
        val storageRoot = tempFolder.newFolder("internal")
        val esDeDir = File(storageRoot, "ES-DE").apply { mkdirs() }
        File(esDeDir, "settings/es_settings.xml").apply {
            parentFile?.mkdirs()
            writeText("""<string name="ROMDirectory" value="${storageRoot.path}/ROMs" />""")
        }
        val customSteamDir = File(storageRoot, "SteamShortcuts")
        File(esDeDir, "custom_systems/es_systems.xml").apply {
            parentFile?.mkdirs()
            writeText(
                """
                <?xml version="1.0"?>
                <systemList>
                    <system>
                        <name>steam</name>
                        <path>${customSteamDir.path}</path>
                    </system>
                </systemList>
                """.trimIndent()
            )
        }

        val resolver = EsDePathResolver(storageRootsProvider = { listOf(storageRoot) })
        val resolved = resolver.resolve(ScrapeSettings())

        assertEquals(customSteamDir.path, resolved.romsSteamDir.path)
    }

    @Test
    fun `user custom path overrides take precedence over auto-detected paths`() {
        val storageRoot = tempFolder.newFolder("internal")
        val esDeDir = File(storageRoot, "ES-DE").apply { mkdirs() }
        File(esDeDir, "settings/es_settings.xml").apply {
            parentFile?.mkdirs()
            writeText("""<string name="ROMDirectory" value="${storageRoot.path}/ROMs" />""")
        }

        val overrideRoms = File(storageRoot, "MySteamRoms")
        val resolver = EsDePathResolver(storageRootsProvider = { listOf(storageRoot) })
        val resolved = resolver.resolve(
            ScrapeSettings(customRomsSteamPath = overrideRoms.path)
        )

        assertEquals(overrideRoms.path, resolved.romsSteamDir.path)
    }
}
