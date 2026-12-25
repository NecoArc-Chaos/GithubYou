package dev.maxxing.github.app.ui

import dev.maxxing.github.model.FeedSourceOption
import dev.maxxing.github.ui.i18n.AppStrings

internal fun feedSourceLabel(strings: AppStrings, source: FeedSourceOption): String = when (source) {
    FeedSourceOption.GITHUB_SEARCH -> strings.feedSourceGithubSearch
    FeedSourceOption.GITHUB_TRENDING_API -> strings.feedSourceGithubTrendingApi
    FeedSourceOption.KOMI_TOP_CHARTS -> strings.feedSourceKomiTopCharts
    FeedSourceOption.KOMI_DISCOVER -> strings.feedSourceKomiDiscover
    FeedSourceOption.GITHUB_TRENDING_WEB -> strings.feedSourceGithubTrendingWeb
    FeedSourceOption.HACKER_NEWS_SHOWHN -> strings.feedSourceHnShowhn
    FeedSourceOption.NPM_REGISTRY -> strings.feedSourceNpmRegistry
    FeedSourceOption.LOBSTERS -> strings.feedSourceLobsters
    FeedSourceOption.REDDIT_TOP -> strings.feedSourceRedditTop
    FeedSourceOption.GITHUB_EVENTS -> strings.feedSourceGithubEvents
}

internal fun feedSourceDescription(strings: AppStrings, source: FeedSourceOption): String = when (source) {
    FeedSourceOption.GITHUB_SEARCH -> strings.feedSourceDescGithubSearch
    FeedSourceOption.GITHUB_TRENDING_API -> strings.feedSourceDescGithubTrendingApi
    FeedSourceOption.KOMI_TOP_CHARTS -> strings.feedSourceDescKomiTopCharts
    FeedSourceOption.KOMI_DISCOVER -> strings.feedSourceDescKomiDiscover
    FeedSourceOption.GITHUB_TRENDING_WEB -> strings.feedSourceDescGithubTrendingWeb
    FeedSourceOption.HACKER_NEWS_SHOWHN -> strings.feedSourceDescHnShowhn
    FeedSourceOption.NPM_REGISTRY -> strings.feedSourceDescNpmRegistry
    FeedSourceOption.LOBSTERS -> strings.feedSourceDescLobsters
    FeedSourceOption.REDDIT_TOP -> strings.feedSourceDescRedditTop
    FeedSourceOption.GITHUB_EVENTS -> strings.feedSourceDescGithubEvents
}

internal fun feedRangeLabel(strings: AppStrings, range: String): String = when (range) {
    "Weekly" -> strings.feedRangeWeekly
    "Monthly" -> strings.feedRangeMonthly
    else -> strings.feedRangeDaily
}

internal fun feedPeriodLabel(strings: AppStrings, periodLabel: String): String = when (periodLabel) {
    "week" -> strings.feedPeriodWeek
    "month" -> strings.feedPeriodMonth
    else -> strings.feedPeriodDay
}

internal fun feedCommunityPlatformLabel(strings: AppStrings, platform: String): String = when (platform) {
    "HACKER_NEWS" -> strings.feedSignalHackerNews
    "REDDIT" -> strings.feedSignalReddit
    "NPM" -> strings.feedSignalNpm
    else -> strings.feedSignalLobsters
}
