package dev.maxxing.github.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedModelsTest {
    @Test
    fun defaultsAndPerTabOptionsIncludeFormerlyHiddenSources() {
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB, FeedSourceOption.defaultsFor(FeedTab.TRENDING))
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB, FeedSourceOption.defaultsFor(FeedTab.FEATURED))
        assertEquals(FeedSourceOption.GITHUB_EVENTS, FeedSourceOption.defaultsFor(FeedTab.FOLLOWING))

        val trending = FeedSourceOption.optionsFor(FeedTab.TRENDING)
        assertTrue(FeedSourceOption.GITHUB_SEARCH in trending)
        assertTrue(FeedSourceOption.GITHUB_TRENDING_WEB in trending)
        assertTrue(FeedSourceOption.GITHUB_TRENDING_API in trending)
        assertTrue(FeedSourceOption.KOMI_TOP_CHARTS in trending)
        assertTrue(FeedSourceOption.KOMI_DISCOVER in trending)
        assertFalse(FeedSourceOption.GITHUB_EVENTS in trending)

        val featured = FeedSourceOption.optionsFor(FeedTab.FEATURED)
        assertTrue(FeedSourceOption.GITHUB_TRENDING_WEB in featured)
        assertTrue(FeedSourceOption.HACKER_NEWS_SHOWHN in featured)
        assertTrue(FeedSourceOption.NPM_REGISTRY in featured)
        assertTrue(FeedSourceOption.LOBSTERS in featured)
        assertTrue(FeedSourceOption.REDDIT_TOP in featured)

        assertEquals(listOf(FeedSourceOption.GITHUB_EVENTS), FeedSourceOption.optionsFor(FeedTab.FOLLOWING))
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB, FeedSourceOption.fromId("missing"))
        assertEquals(FeedSourceOption.LOBSTERS, FeedSourceOption.fromId(FeedSourceOption.LOBSTERS.id))
    }

    @Test
    fun configsDefaultAndRoundTripPerTab() {
        val prefs = FeedPreferences()
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB.id, prefs.trending.sourceId)
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB.id, prefs.featured.sourceId)
        assertEquals(FeedSourceOption.GITHUB_EVENTS.id, prefs.following.sourceId)

        val updated = prefs.withConfig(
            FeedTab.TRENDING,
            prefs.trending.copy(
                sourceId = FeedSourceOption.GITHUB_TRENDING_API.id,
                customBaseUrl = "https://trend.example/",
                trendingLanguage = "Kotlin",
                trendingRange = "Weekly",
                githubSort = "forks",
                githubMinStars = 100,
                githubMaxStars = 900,
                githubIncludeArchived = true,
                komiCategory = "most-popular",
                komiPlatform = "linux"
            )
        )
        assertEquals(FeedSourceOption.GITHUB_TRENDING_API, updated.configFor(FeedTab.TRENDING).source)
        assertEquals("https://trend.example/", updated.configFor(FeedTab.TRENDING).customBaseUrl)
        assertEquals(prefs.featured, updated.featured)
        assertEquals(prefs.following, updated.following)
    }

    @Test
    fun normalizationResetsSourcesThatAreNotSelectableForTheirTab() {
        val broken = FeedPreferences(
            trending = FeedSourceConfig(
                sourceId = FeedSourceOption.REDDIT_TOP.id,
                customBaseUrl = "https://reddit.example/"
            ),
            featured = FeedSourceConfig(
                sourceId = FeedSourceOption.REDDIT_TOP.id,
                customBaseUrl = "https://reddit.example/"
            ),
            following = FeedSourceConfig(
                sourceId = FeedSourceOption.GITHUB_SEARCH.id
            )
        )
        val normalized = broken.normalized()
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB.id, normalized.trending.sourceId)
        assertEquals("", normalized.trending.customBaseUrl)
        assertEquals(FeedSourceOption.REDDIT_TOP.id, normalized.featured.sourceId)
        assertEquals("https://reddit.example/", normalized.featured.customBaseUrl)
        assertEquals(FeedSourceOption.GITHUB_EVENTS.id, normalized.following.sourceId)
    }

    @Test
    fun retiredOssInsightSelectionFallsBackToTheCurrentTabDefault() {
        // OSS Insight's API was shut down in December 2026; stored preferences must migrate away.
        val legacy = FeedPreferences(
            trending = FeedSourceConfig(sourceId = "OSS_INSIGHT", customBaseUrl = "https://ossinsight.example/"),
            featured = FeedSourceConfig(sourceId = "OSS_INSIGHT")
        )
        val normalized = legacy.normalized()
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB.id, normalized.trending.sourceId)
        assertEquals("", normalized.trending.customBaseUrl)
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB.id, normalized.featured.sourceId)
    }

    @Test
    fun discoverItemStableIdAndFullNameAreOwnerRepo() {
        val item = DiscoverItem(
            id = DiscoverItem.stableId("octo", "app"),
            source = FeedSourceOption.GITHUB_SEARCH,
            owner = "octo",
            repo = "app",
            htmlUrl = "https://github.com/octo/app"
        )
        assertEquals("octo/app", item.fullName)
        assertEquals("octo/app", item.id)
    }
}
