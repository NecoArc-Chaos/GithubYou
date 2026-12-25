package dev.maxxing.github.auth

import dev.maxxing.github.model.FeedPreferences
import dev.maxxing.github.model.FeedSourceConfig
import dev.maxxing.github.model.FeedSourceOption
import dev.maxxing.github.model.FeedTab
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedPreferencesTest {
    private class FakeTokenStore : TokenStore {
        var savedFeed: FeedPreferences? = null
        override suspend fun saveSession(session: dev.maxxing.github.model.AuthSession) {}
        override suspend fun loadSession(): dev.maxxing.github.model.AuthSession? = null
        override suspend fun clearSession() {}
        override suspend fun saveClientId(clientId: String) {}
        override suspend fun loadClientId(): String? = null
        override suspend fun saveThemePreferences(prefs: ThemePreferences) {}
        override suspend fun loadThemePreferences(): ThemePreferences = ThemePreferences()
        override suspend fun saveNotificationPreferences(prefs: NotificationPreferences) {}
        override suspend fun loadNotificationPreferences(): NotificationPreferences = NotificationPreferences()
        override suspend fun saveSeenNotificationMarkers(markers: Map<String, String>) {}
        override suspend fun loadSeenNotificationMarkers(): Map<String, String> = emptyMap()
        override suspend fun saveFeedPreferences(prefs: FeedPreferences) { savedFeed = prefs }
        override suspend fun loadFeedPreferences(): FeedPreferences = savedFeed ?: FeedPreferences()
    }

    @Test
    fun feedPreferencesRoundTripAndNormalizeInvalidSources() {
        val prefs = FeedPreferences(
            trending = FeedSourceConfig(
                sourceId = FeedSourceOption.KOMI_TOP_CHARTS.id,
                trendingLanguage = "Kotlin",
                trendingRange = "Monthly",
                komiCategory = "new-releases",
                komiPlatform = "windows"
            ),
            featured = FeedSourceConfig(
                sourceId = FeedSourceOption.REDDIT_TOP.id,
                customBaseUrl = "https://reddit.example/"
            ),
            following = FeedSourceConfig(sourceId = FeedSourceOption.GITHUB_SEARCH.id)
        )
        val encoded = TokenStoreJson.encodeToString(prefs)
        val decoded = TokenStoreJson.decodeFromString<FeedPreferences>(encoded).normalized()
        assertEquals(FeedSourceOption.KOMI_TOP_CHARTS.id, decoded.trending.sourceId)
        assertEquals("Kotlin", decoded.trending.trendingLanguage)
        assertEquals("new-releases", decoded.trending.komiCategory)
        assertEquals("windows", decoded.trending.komiPlatform)
        assertEquals(FeedSourceOption.REDDIT_TOP.id, decoded.featured.sourceId)
        assertEquals(FeedSourceOption.GITHUB_EVENTS.id, decoded.following.sourceId)
        assertEquals("", decoded.following.customBaseUrl)
    }

    @Test
    fun sessionManagerLoadsAndPersistsNormalizedFeedPreferences() = runTest {
        val store = FakeTokenStore().apply {
            savedFeed = FeedPreferences(
                trending = FeedSourceConfig(sourceId = FeedSourceOption.REDDIT_TOP.id)
            )
        }
        val manager = SessionManager(tokenStore = store)
        manager.initialize()
        assertEquals(FeedSourceOption.GITHUB_TRENDING_WEB.id, manager.feedPreferences.value.trending.sourceId)

        val updated = FeedPreferences(
            trending = FeedSourceConfig(
                sourceId = FeedSourceOption.GITHUB_TRENDING_API.id,
                customBaseUrl = "https://trend.example/",
                trendingRange = "Weekly"
            )
        )
        manager.updateFeedPreferences(updated)
        assertEquals(updated, manager.feedPreferences.value)
        assertEquals(updated, store.savedFeed)
    }
}
