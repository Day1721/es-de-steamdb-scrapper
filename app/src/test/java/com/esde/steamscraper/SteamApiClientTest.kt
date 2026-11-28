package com.esde.steamscraper

import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.ScrapeSettings
import com.esde.steamscraper.data.remote.SteamApiClient
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class SteamApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: SteamApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val baseUrl = server.url("").toString().trimEnd('/')
        client = SteamApiClient(
            httpClient = OkHttpClient(),
            apiBaseUrl = baseUrl,
            storeBaseUrl = baseUrl,
            assetCdnBaseUrl = "https://shared.akamai.steamstatic.com/store_item_assets",
            videoCdnBaseUrl = "https://video.akamai.steamstatic.com/store_trailers"
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `parses IStoreBrowseService response including hashed assets and microtrailer`() = runTest {
        val sampleJson = """
            {
              "response": {
                "store_items": [
                  {
                    "id": 2358720,
                    "appid": 2358720,
                    "success": 1,
                    "name": "Black Myth: Wukong",
                    "tagids": [19, 122, 21],
                    "categories": {
                      "supported_player_categoryids": [2]
                    },
                    "reviews": {
                      "summary_filtered": {
                        "review_count": 750000,
                        "percent_positive": 96,
                        "review_score": 9
                      }
                    },
                    "basic_info": {
                      "short_description": "An action RPG rooted in Chinese mythology &amp; lore.",
                      "developers": [{"name": "Game Science"}],
                      "publishers": [{"name": "Game Science"}]
                    },
                    "assets": {
                      "asset_url_format": "steam/apps/2358720/${'$'}{FILENAME}?t=1760601605",
                      "header": "header.jpg",
                      "header_2x": "header_2x.jpg",
                      "library_capsule": "library_600x900.jpg",
                      "library_capsule_2x": "abc123/library_600x900_2x.jpg",
                      "library_hero": "library_hero.jpg",
                      "library_hero_2x": "library_hero_2x.jpg"
                    },
                    "release": {
                      "steam_release_date": 1724119200
                    },
                    "screenshots": {
                      "all_ages_screenshots": [
                        {"filename": "steam/apps/2358720/ss_one.jpg?t=1", "ordinal": 1},
                        {"filename": "steam/apps/2358720/ss_two.jpg?t=1", "ordinal": 2}
                      ]
                    },
                    "trailers": {
                      "highlights": [
                        {
                          "trailer_name": "Launch Trailer",
                          "microtrailer": [
                            {"filename": "2358720/743632/hash/1750812851/microtrailer.webm", "type": "video/webm"},
                            {"filename": "2358720/743632/hash/1750812851/microtrailer.mp4", "type": "video/mp4"}
                          ],
                          "adaptive_trailers": [
                            {"cdn_path": "2358720/743632/hash/1750812851/hls_264_master.m3u8", "encoding": "hls_h264"}
                          ],
                          "screenshot_medium": "256999111/movie.293x165.jpg",
                          "screenshot_full": "256999111/movie_full.jpg"
                        }
                      ],
                      "other_trailers": [
                        {
                          "trailer_name": "Gameplay Showcase",
                          "microtrailer": [
                            {"filename": "2358720/743633/hash/1750812852/microtrailer.mp4", "type": "video/mp4"}
                          ],
                          "screenshot_medium": "256999112/movie.293x165.jpg"
                        }
                      ]
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(sampleJson))

        val result = client.fetchBatchMetadata(listOf(2358720L))

        // Verify outgoing request actually serialized default context & data_request flags
        val recorded = server.takeRequest()
        val sentInputJson = recorded.requestUrl?.queryParameter("input_json").orEmpty()
        assert(sentInputJson.contains(""""country_code":"US"""")) { "Missing country_code in $sentInputJson" }
        assert(sentInputJson.contains(""""language":"english"""")) { "Missing language in $sentInputJson" }
        assert(sentInputJson.contains(""""include_assets":true""")) { "Missing include_assets in $sentInputJson" }
        assert(sentInputJson.contains(""""include_trailers":true""")) { "Missing include_trailers in $sentInputJson" }

        val meta = result[2358720L]
        assertNotNull(meta)
        meta!!

        assertEquals("Black Myth: Wukong", meta.name)
        assertEquals("An action RPG rooted in Chinese mythology & lore.", meta.description)
        assertEquals(0.96, meta.rating!!, 0.0001)
        assertEquals("20240820T000000", meta.releaseDateIso)
        assertEquals("Game Science", meta.developer)
        assertEquals("Game Science", meta.publisher)
        assertEquals("Action, RPG, Adventure", meta.genre)
        assertEquals("1", meta.players)
        assertEquals(256999111L, meta.trailerMovieId)
        assertEquals(
            "https://video.akamai.steamstatic.com/store_trailers/2358720/743632/hash/1750812851/hls_264_master.m3u8",
            meta.adaptiveTrailerHlsUrl
        )

        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/2358720/abc123/library_600x900_2x.jpg?t=1760601605",
            meta.mediaCandidates[MediaType.COVER]?.first()?.url
        )
        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/2358720/logo_2x.png",
            meta.mediaCandidates[MediaType.MARQUEE]?.first()?.url
        )
        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/2358720/ss_one.jpg?t=1",
            meta.mediaCandidates[MediaType.SCREENSHOT]?.first()?.url
        )
        assertEquals(
            "https://video.akamai.steamstatic.com/store_trailers/2358720/743632/hash/1750812851/microtrailer.mp4",
            meta.mediaCandidates[MediaType.VIDEO]?.first()?.url
        )

        // Verify selectable screenshot gallery & trailer picker options
        assertEquals(2, meta.screenshots.size)
        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/2358720/ss_two.600x338.jpg?t=1",
            meta.screenshots[1].thumbnailUrl
        )
        assertEquals(2, meta.trailers.size)
        assertEquals("Launch Trailer", meta.trailers[0].name)
        assertEquals("Gameplay Showcase", meta.trailers[1].name)
        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/256999112/movie.293x165.jpg",
            meta.trailers[1].thumbnailUrl
        )
    }

    @Test
    fun `fetches official genres from appdetails and returns null cleanly on HTTP error`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"1145360":{"success":true,"data":{"genres":[{"id":"1","description":"Action"},{"id":"23","description":"Indie"},{"id":"3","description":"RPG"}]}}}"""
            )
        )
        assertEquals("Action, Indie, RPG", client.fetchOfficialGenres(1145360L))

        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(client.fetchOfficialGenres(1145360L))
    }

    @Test
    fun `maps player category ids cleanly`() {
        assertEquals("1", client.mapPlayerCategories(listOf(2)))
        assertEquals("1-2+", client.mapPlayerCategories(listOf(2, 1, 38)))
        assertEquals("2+", client.mapPlayerCategories(listOf(1, 36)))
        assertNull(client.mapPlayerCategories(emptyList()))
    }

    @Test
    fun `sends per-game region country_code and language and prioritizes localized logos`() = runTest {
        val jpJson = """
            {
              "response": {
                "store_items": [
                  {
                    "id": 883710,
                    "appid": 883710,
                    "success": 1,
                    "name": "BIOHAZARD RE:2",
                    "assets": {
                      "asset_url_format": "steam/apps/883710/${'$'}{FILENAME}",
                      "library_capsule_2x": "library_600x900_japanese_2x.jpg",
                      "header": "header_japanese.jpg"
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(jpJson))
        val batch = client.fetchBatchMetadata(listOf(883710L), language = "japanese", countryCode = "JP")
        val browseReq = server.takeRequest()
        val sentJson = browseReq.requestUrl?.queryParameter("input_json").orEmpty()
        assert(sentJson.contains(""""country_code":"JP"""")) { "Expected JP in $sentJson" }
        assert(sentJson.contains(""""language":"japanese"""")) { "Expected japanese in $sentJson" }

        val meta = batch[883710L]!!
        assertEquals("BIOHAZARD RE:2", meta.name)
        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/883710/library_600x900_japanese_2x.jpg",
            meta.mediaCandidates[MediaType.COVER]?.first()?.url
        )
        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/883710/logo_japanese_2x.png",
            meta.mediaCandidates[MediaType.MARQUEE]?.first()?.url
        )

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"883710":{"success":true,"data":{"genres":[{"id":"1","description":"アクション"}]}}}"""
            )
        )
        assertEquals("アクション", client.fetchOfficialGenres(883710L, language = "japanese", countryCode = "JP"))
        val detailsReq = server.takeRequest()
        assertEquals("JP", detailsReq.requestUrl?.queryParameter("cc"))
        assertEquals("japanese", detailsReq.requestUrl?.queryParameter("l"))

        val settings = ScrapeSettings(
            language = "english",
            defaultRegion = "PL",
            perGameRegions = mapOf("RE2.steam" to "jp")
        )
        assertEquals("JP", settings.regionFor("RE2.steam"))
        assertEquals("japanese", settings.languageFor("RE2.steam"))
        assertEquals("PL", settings.regionFor("Valheim.steam"))
        assertEquals("english", settings.languageFor("Valheim.steam"))
    }
}
