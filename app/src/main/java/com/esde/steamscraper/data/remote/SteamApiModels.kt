package com.esde.steamscraper.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StoreBrowseRequest(
    val ids: List<StoreBrowseAppId>,
    val context: StoreBrowseContext,
    @SerialName("data_request") val dataRequest: StoreBrowseDataRequest
)

@Serializable
data class StoreBrowseAppId(
    val appid: Long
)

@Serializable
data class StoreBrowseContext(
    val language: String = "english",
    @SerialName("country_code") val countryCode: String = "US"
)

@Serializable
data class StoreBrowseDataRequest(
    @SerialName("include_assets") val includeAssets: Boolean = true,
    @SerialName("include_assets_without_overrides") val includeAssetsWithoutOverrides: Boolean = true,
    @SerialName("include_basic_info") val includeBasicInfo: Boolean = true,
    @SerialName("include_release") val includeRelease: Boolean = true,
    @SerialName("include_screenshots") val includeScreenshots: Boolean = true,
    @SerialName("include_trailers") val includeTrailers: Boolean = true,
    @SerialName("include_reviews") val includeReviews: Boolean = true
)

@Serializable
data class StoreBrowseResponseEnvelope(
    val response: StoreBrowseResponseBody? = null
)

@Serializable
data class StoreBrowseResponseBody(
    @SerialName("store_items") val storeItems: List<StoreItemDto> = emptyList()
)

@Serializable
data class StoreItemDto(
    val id: Long? = null,
    val appid: Long? = null,
    val success: Int? = null,
    val name: String? = null,
    val tagids: List<Int> = emptyList(),
    val categories: StoreCategoriesDto? = null,
    val reviews: StoreReviewsDto? = null,
    @SerialName("basic_info") val basicInfo: StoreBasicInfoDto? = null,
    val assets: StoreAssetsDto? = null,
    val release: StoreReleaseDto? = null,
    val screenshots: StoreScreenshotsDto? = null,
    val trailers: StoreTrailersDto? = null
)

@Serializable
data class StoreCategoriesDto(
    @SerialName("supported_player_categoryids") val supportedPlayerCategoryIds: List<Int> = emptyList(),
    @SerialName("feature_categoryids") val featureCategoryIds: List<Int> = emptyList(),
    @SerialName("controller_categoryids") val controllerCategoryIds: List<Int> = emptyList()
)

@Serializable
data class StoreReviewsDto(
    @SerialName("summary_filtered") val summaryFiltered: StoreReviewSummaryDto? = null,
    @SerialName("summary_language_specific") val summaryLanguageSpecific: StoreReviewSummaryDto? = null
)

@Serializable
data class StoreReviewSummaryDto(
    @SerialName("review_count") val reviewCount: Int = 0,
    @SerialName("percent_positive") val percentPositive: Int? = null,
    @SerialName("review_score") val reviewScore: Int? = null
)

@Serializable
data class StoreBasicInfoDto(
    @SerialName("short_description") val shortDescription: String? = null,
    val developers: List<StoreCreatorDto> = emptyList(),
    val publishers: List<StoreCreatorDto> = emptyList()
)

@Serializable
data class StoreCreatorDto(
    val name: String? = null
)

@Serializable
data class StoreAssetsDto(
    @SerialName("asset_url_format") val assetUrlFormat: String? = null,
    @SerialName("library_capsule_2x") val libraryCapsule2x: String? = null,
    @SerialName("library_capsule") val libraryCapsule: String? = null,
    @SerialName("library_hero_2x") val libraryHero2x: String? = null,
    @SerialName("library_hero") val libraryHero: String? = null,
    @SerialName("raw_page_background") val rawPageBackground: String? = null,
    @SerialName("page_background") val pageBackground: String? = null,
    @SerialName("header_2x") val header2x: String? = null,
    val header: String? = null,
    @SerialName("main_capsule_2x") val mainCapsule2x: String? = null,
    @SerialName("main_capsule") val mainCapsule: String? = null,
    @SerialName("hero_capsule_2x") val heroCapsule2x: String? = null,
    @SerialName("hero_capsule") val heroCapsule: String? = null
)

@Serializable
data class StoreReleaseDto(
    @SerialName("steam_release_date") val steamReleaseDate: Long? = null,
    @SerialName("original_steam_release_date") val originalSteamReleaseDate: Long? = null
)

@Serializable
data class StoreScreenshotsDto(
    @SerialName("all_ages_screenshots") val allAgesScreenshots: List<StoreScreenshotItemDto> = emptyList(),
    @SerialName("mature_content_screenshots") val matureContentScreenshots: List<StoreScreenshotItemDto> = emptyList()
)

@Serializable
data class StoreScreenshotItemDto(
    val filename: String? = null,
    val ordinal: Int = 0
)

@Serializable
data class StoreTrailersDto(
    val highlights: List<StoreTrailerItemDto> = emptyList(),
    @SerialName("other_trailers") val otherTrailers: List<StoreTrailerItemDto> = emptyList()
)

@Serializable
data class StoreTrailerItemDto(
    @SerialName("trailer_name") val trailerName: String? = null,
    val microtrailer: List<StoreMicrotrailerDto> = emptyList(),
    @SerialName("adaptive_trailers") val adaptiveTrailers: List<StoreAdaptiveTrailerDto> = emptyList(),
    @SerialName("screenshot_medium") val screenshotMedium: String? = null,
    @SerialName("screenshot_full") val screenshotFull: String? = null
)

@Serializable
data class StoreMicrotrailerDto(
    val filename: String? = null,
    val type: String? = null
)

@Serializable
data class StoreAdaptiveTrailerDto(
    @SerialName("cdn_path") val cdnPath: String? = null,
    val encoding: String? = null
)

// --- Steam Store appdetails (genres enrichment) ---

@Serializable
data class AppDetailsEntryDto(
    val success: Boolean = false,
    val data: AppDetailsDataDto? = null
)

@Serializable
data class AppDetailsDataDto(
    val genres: List<AppDetailsGenreDto> = emptyList()
)

@Serializable
data class AppDetailsGenreDto(
    val id: String? = null,
    val description: String? = null
)
