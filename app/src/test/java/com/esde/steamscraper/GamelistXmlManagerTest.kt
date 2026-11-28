package com.esde.steamscraper

import com.esde.steamscraper.data.esde.GamelistXmlManager
import com.esde.steamscraper.data.model.SteamGameMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GamelistXmlManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `merges scraped metadata while preserving alternativeEmulator and user tags`() {
        val gamelistFile = File(tempFolder.root, "ES-DE/gamelists/steam/gamelist.xml").apply {
            parentFile?.mkdirs()
            writeText(
                """
                <?xml version="1.0"?>
                <gameList>
                	<alternativeEmulator>
                		<label>GameNative (Standalone)</label>
                	</alternativeEmulator>
                	<game>
                		<path>./Hades.steam</path>
                		<name>Old Hades Name</name>
                		<favorite>true</favorite>
                		<playcount>12</playcount>
                		<lastplayed>20261101T183000</lastplayed>
                	</game>
                	<game>
                		<path>./Unchanged.steam</path>
                		<name>Unchanged Game</name>
                	</game>
                </gameList>
                """.trimIndent()
            )
        }

        val manager = GamelistXmlManager()
        manager.mergeAndWrite(
            gamelistFile = gamelistFile,
            updates = mapOf(
                "./Hades.steam" to SteamGameMetadata(
                    appId = 1145360L,
                    name = "Hades",
                    description = "Defy the god & escape <Underworld>.",
                    rating = 0.97,
                    releaseDateIso = "20200917T000000",
                    developer = "Supergiant Games",
                    publisher = "Supergiant Games",
                    genre = "Action, Indie, RPG",
                    players = "1"
                ),
                "./Portal 2.steam" to SteamGameMetadata(
                    appId = 620L,
                    name = "Portal 2",
                    rating = 0.99,
                    players = "1-2+"
                )
            ),
            preserveUserMetadata = true,
            overwriteExistingFields = true
        )

        val xml = gamelistFile.readText()
        assertTrue(xml.contains("<alternativeEmulator>"))
        assertTrue(xml.contains("<label>GameNative (Standalone)</label>"))
        assertTrue(xml.contains("Defy the god &amp; escape &lt;Underworld&gt;."))

        val parsed = manager.parseGamelist(gamelistFile)
        assertEquals(3, parsed.games.size)

        val hades = parsed.games["./Hades.steam"]!!
        assertEquals("Hades", hades.tags["name"])
        assertEquals("0.97", hades.tags["rating"])
        assertEquals("20200917T000000", hades.tags["releasedate"])
        assertEquals("Action, Indie, RPG", hades.tags["genre"])
        assertEquals("1", hades.tags["players"])
        // Preserved user metadata
        assertEquals("true", hades.tags["favorite"])
        assertEquals("12", hades.tags["playcount"])
        assertEquals("20261101T183000", hades.tags["lastplayed"])

        // Preserved untouched game
        assertEquals("Unchanged Game", parsed.games["./Unchanged.steam"]?.tags?.get("name"))

        // Newly added game
        assertEquals("Portal 2", parsed.games["./Portal 2.steam"]?.tags?.get("name"))
        assertEquals("1-2+", parsed.games["./Portal 2.steam"]?.tags?.get("players"))
    }
}
