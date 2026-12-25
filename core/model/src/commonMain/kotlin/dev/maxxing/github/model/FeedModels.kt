package dev.maxxing.github.model

import kotlinx.serialization.Serializable

/**
 * Which tab a [FeedSourceOption] is configured for on the Discover page.
 * Kept in the model layer so preferences and networking can share it without UI dependencies.
 */
@Serializable
enum class FeedTab {
    TRENDING,
    FEATURED,
    FOLLOWING
}

/**
 * Built-in information sources for the Discover tabs.
 *
 * Every option has a stable [id] persisted in preferences and a [defaultBaseUrl].
 * Sources with [urlModifiable] can be pointed at a custom/mirror endpoint.
 * [supportsTrendingFilters] declares whether the language / time-range chips apply.
 */
@Serializable
enum class FeedSourceOption(
    val id: String,
    val defaultBaseUrl: String,
    val urlModifiable: Boolean = false,
    val supportsTrendingFilters: Boolean = false
) {
    GITHUB_SEARCH(
        id = "GITHUB_SEARCH",
        defaultBaseUrl = "https://api.github.com/",
        urlModifiable = false,
        supportsTrendingFilters = true
    ),
    GITHUB_TRENDING_API(
        id = "GITHUB_TRENDING_API",
        defaultBaseUrl = "",
        urlModifiable = true,
        supportsTrendingFilters = true
    ),
    /**
     * GitHub's own Trending page (github.com/trending). It is the canonical ranking with real
     * "stars today/week/month" deltas, read from the public HTML since GitHub exposes no JSON API.
     */
    GITHUB_TRENDING_WEB(
        id = "GITHUB_TRENDING_WEB",
        defaultBaseUrl = "https://github.com/",
        urlModifiable = true,
        supportsTrendingFilters = true
    ),
    KOMI_TOP_CHARTS(
        id = "KOMI_TOP_CHARTS",
        defaultBaseUrl = "https://api.github-store.org/v1/"
    ),
    KOMI_DISCOVER(
        id = "KOMI_DISCOVER",
        defaultBaseUrl = "https://api.github-store.org/v1/"
    ),
    HACKER_NEWS_SHOWHN(
        id = "HACKER_NEWS_SHOWHN",
        defaultBaseUrl = "https://hacker-news.firebaseio.com/v0/"
    ),
    NPM_REGISTRY(
        id = "NPM_REGISTRY",
        defaultBaseUrl = "https://registry.npmjs.org/",
        urlModifiable = true
    ),
    LOBSTERS(
        id = "LOBSTERS",
        defaultBaseUrl = "https://lobste.rs/",
        urlModifiable = true
    ),
    REDDIT_TOP(
        id = "REDDIT_TOP",
        defaultBaseUrl = "https://www.reddit.com/",
        urlModifiable = true
    ),
    GITHUB_EVENTS(
        id = "GITHUB_EVENTS",
        defaultBaseUrl = "https://api.github.com/"
    );

    companion object {
        fun fromId(value: String?): FeedSourceOption =
            entries.firstOrNull { it.id == value } ?: defaultsFor(FeedTab.TRENDING)

        fun defaultsFor(tab: FeedTab): FeedSourceOption = when (tab) {
            FeedTab.TRENDING -> GITHUB_TRENDING_WEB
            FeedTab.FEATURED -> GITHUB_TRENDING_WEB
            FeedTab.FOLLOWING -> GITHUB_EVENTS
        }

        /** All selectable sources for the tab, including PocketHub's formerly hidden sources. */
        fun optionsFor(tab: FeedTab): List<FeedSourceOption> = when (tab) {
            FeedTab.TRENDING -> listOf(
                GITHUB_SEARCH,
                GITHUB_TRENDING_WEB,
                GITHUB_TRENDING_API,
                KOMI_TOP_CHARTS,
                KOMI_DISCOVER
            )
            FeedTab.FEATURED -> listOf(
                GITHUB_TRENDING_WEB,
                HACKER_NEWS_SHOWHN,
                NPM_REGISTRY,
                LOBSTERS,
                REDDIT_TOP
            )
            FeedTab.FOLLOWING -> listOf(GITHUB_EVENTS)
        }
    }
}

/**
 * Persisted user configuration for a single Discover tab.
 */
@Serializable
data class FeedSourceConfig(
    val sourceId: String,
    val customBaseUrl: String = "",
    val trendingLanguage: String = "All",
    val trendingRange: String = "Daily",
    /** GitHub Search sort: stars, forks or updated. */
    val githubSort: String = "stars",
    /** Inclusive star range used by the official GitHub source. */
    val githubMinStars: Int = 50,
    val githubMaxStars: Int = 20_000,
    /** Archived repositories are hidden by default to keep discovery useful. */
    val githubIncludeArchived: Boolean = false,
    /** Komi top charts: trending | new-releases | most-popular. */
    val komiCategory: String = "trending",
    /** Komi top charts / discover feed platform: android | windows | macos | linux | all. */
    val komiPlatform: String = "android"
) {
    val source: FeedSourceOption
        get() = FeedSourceOption.entries.firstOrNull { it.id == sourceId }
            ?: FeedSourceOption.GITHUB_SEARCH

    companion object {
        fun defaultFor(tab: FeedTab): FeedSourceConfig =
            FeedSourceConfig(sourceId = FeedSourceOption.defaultsFor(tab).id)
    }
}

/**
 * Device-wide Discover feed preferences. Not account-scoped, matching the
 * feed-source settings model.
 */
@Serializable
data class FeedPreferences(
    val trending: FeedSourceConfig = FeedSourceConfig.defaultFor(FeedTab.TRENDING),
    val featured: FeedSourceConfig = FeedSourceConfig.defaultFor(FeedTab.FEATURED),
    val following: FeedSourceConfig = FeedSourceConfig.defaultFor(FeedTab.FOLLOWING)
) {
    fun configFor(tab: FeedTab): FeedSourceConfig = when (tab) {
        FeedTab.TRENDING -> trending
        FeedTab.FEATURED -> featured
        FeedTab.FOLLOWING -> following
    }

    fun withConfig(tab: FeedTab, config: FeedSourceConfig): FeedPreferences = when (tab) {
        FeedTab.TRENDING -> copy(trending = config)
        FeedTab.FEATURED -> copy(featured = config)
        FeedTab.FOLLOWING -> copy(following = config)
    }

    /**
     * Normalizes configs that reference a source pruned from that tab (e.g. a
     * hand-edited file) back to the tab default so users are never stuck on an
     * unavailable source.
     */
    fun normalized(): FeedPreferences = FeedPreferences(
        trending = normalize(trending, FeedTab.TRENDING),
        featured = normalize(featured, FeedTab.FEATURED),
        following = normalize(following, FeedTab.FOLLOWING)
    )

    private fun normalize(config: FeedSourceConfig, tab: FeedTab): FeedSourceConfig {
        val allowed = FeedSourceOption.optionsFor(tab)
        val resolved = FeedSourceOption.entries.firstOrNull { it.id == config.sourceId }
        return if (resolved != null && resolved in allowed) {
            config.copy(sourceId = resolved.id)
        } else {
            config.copy(
                sourceId = FeedSourceOption.defaultsFor(tab).id,
                customBaseUrl = ""
            )
        }
    }
}

/**
 * Unified item surfaced by a Discover feed regardless of which source produced it.
 */
@Serializable
data class DiscoverItem(
    /** Stable synthetic id for LazyColumn keys — derived from owner/repo. */
    val id: String,
    val source: FeedSourceOption,
    val owner: String,
    val repo: String,
    /** Canonical repo URL (always github.com/owner/repo regardless of source). */
    val htmlUrl: String,
    val description: String? = null,
    val language: String? = null,
    val stars: Int = 0,
    val forks: Int = 0,
    val topics: List<String> = emptyList(),
    val ownerAvatarUrl: String? = null,
    /** Momentum metric provided by the GitHub Trending sources / Komi. */
    val starDelta: StarDelta? = null,
    /** Community or package signal for HN / Reddit / npm / Lobsters. */
    val communitySignal: CommunitySignal? = null
) {
    val fullName: String get() = "$owner/$repo"

    companion object {
        fun stableId(owner: String, repo: String): String = "$owner/$repo"
    }
}

@Serializable
data class StarDelta(
    val delta: Int,
    /** Period label, e.g. "day", "week", "month" — only used for UI copy. */
    val periodLabel: String
)

@Serializable
data class CommunitySignal(
    val platform: Platform,
    val postTitle: String? = null,
    val postUrl: String,
    val score: Int = 0,
    val author: String? = null,
    val subreddit: String? = null
) {
    @Serializable
    enum class Platform { HACKER_NEWS, REDDIT, NPM, LOBSTERS }
}
