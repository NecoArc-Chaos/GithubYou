package dev.maxxing.github.network

import dev.maxxing.github.model.AppBranding
import dev.maxxing.github.model.CommunitySignal
import dev.maxxing.github.model.DiscoverItem
import dev.maxxing.github.model.FeedSourceConfig
import dev.maxxing.github.model.FeedSourceOption
import dev.maxxing.github.model.RepoSummary
import dev.maxxing.github.model.StarDelta
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Loads Discover feed items for each tab from its configured [FeedSourceOption]
 * and normalizes every source's response to a unified [DiscoverItem] list.
 *
 * Third-party hosts are reached through a dedicated client that never installs
 * GitHub authorization headers, so a user's token can never leak to them.
 * Individual third-party failures degrade to an empty list for that load;
 * the official GitHub Search source surfaces its failure so the UI can show it.
 */
class FeedSourceService(
    private val githubSearch: suspend (query: String, sort: String, forceFresh: Boolean) -> Result<List<RepoSummary>>,
    httpClient: HttpClient? = null,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }
) {
    private val client: HttpClient by lazy {
        httpClient ?: createDefaultPlatformHttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000L
                socketTimeoutMillis = 20_000L
                requestTimeoutMillis = 25_000L
            }
        }
    }

    private data class CacheEntry(val value: List<DiscoverItem>, val at: TimeMark)

    private val cacheMutex = Mutex()
    private val cache = mutableMapOf<String, CacheEntry>()

    /** Max wait for a third-party primary host before falling back to mirrors. */
    private val primaryDeadlineMs = 3_500L

    fun baseUrlFor(source: FeedSourceOption, customBaseUrl: String): String {
        val custom = customBaseUrl.trim()
        val raw = if (custom.isNotEmpty()) {
            // User-supplied endpoints must stay on HTTPS; silently treat anything else as unconfigured.
            if (!custom.startsWith("https://", ignoreCase = true)) return ""
            custom
        } else {
            source.defaultBaseUrl
        }
        if (raw.isEmpty()) return ""
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    fun isConfigured(source: FeedSourceOption, customBaseUrl: String): Boolean =
        baseUrlFor(source, customBaseUrl).isNotEmpty()

    suspend fun loadTrending(config: FeedSourceConfig, forceFresh: Boolean = false): Result<List<DiscoverItem>> =
        runFeedResult {
            cached(cacheKey("trending", config), forceFresh) {
                when (config.source) {
                    FeedSourceOption.GITHUB_TRENDING_API -> {
                        if (!isConfigured(FeedSourceOption.GITHUB_TRENDING_API, config.customBaseUrl)) emptyList()
                        else fetchGitHubTrendingApi(config, forceFresh)
                    }
                    FeedSourceOption.OSS_INSIGHT -> fetchOssInsight(config, forceFresh)
                    FeedSourceOption.KOMI_TOP_CHARTS -> fetchKomiTopCharts(config, forceFresh)
                    FeedSourceOption.KOMI_DISCOVER -> fetchKomiDiscoverFeed(config, forceFresh)
                    FeedSourceOption.GITHUB_SEARCH -> searchGitHub(config, forceFresh)
                    else -> searchGitHub(config, forceFresh)
                }
            }
        }

    suspend fun loadFeatured(config: FeedSourceConfig, forceFresh: Boolean = false): Result<List<DiscoverItem>> =
        runFeedResult {
            cached(cacheKey("featured", config), forceFresh) {
                when (config.source) {
                    FeedSourceOption.GITHUB_SEARCH -> searchGitHub(config, forceFresh)
                    FeedSourceOption.OSS_INSIGHT -> fetchOssInsight(config, forceFresh)
                    FeedSourceOption.HACKER_NEWS_SHOWHN -> fetchHackerNewsShowHN(forceFresh)
                    FeedSourceOption.NPM_REGISTRY -> fetchNpmRegistry(config, forceFresh)
                    FeedSourceOption.LOBSTERS -> fetchLobsters(config, forceFresh)
                    FeedSourceOption.REDDIT_TOP -> {
                        if (!isConfigured(FeedSourceOption.REDDIT_TOP, config.customBaseUrl)) emptyList()
                        else fetchRedditTop(config, forceFresh)
                    }
                    FeedSourceOption.GITHUB_TRENDING_API -> {
                        if (!isConfigured(FeedSourceOption.GITHUB_TRENDING_API, config.customBaseUrl)) emptyList()
                        else fetchGitHubTrendingApi(config, forceFresh)
                    }
                    FeedSourceOption.KOMI_TOP_CHARTS -> fetchKomiTopCharts(config, forceFresh)
                    FeedSourceOption.KOMI_DISCOVER -> fetchKomiDiscoverFeed(config, forceFresh)
                    FeedSourceOption.GITHUB_EVENTS -> searchGitHub(config, forceFresh)
                }
            }
        }

    private suspend fun <T> runFeedResult(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }

    private suspend fun cached(
        key: String,
        forceFresh: Boolean,
        loader: suspend () -> List<DiscoverItem>
    ): List<DiscoverItem> {
        if (!forceFresh) {
            val hit = cacheMutex.withLock {
                cache[key]?.takeIf { it.at.elapsedNow() < 5.minutes }?.value
            }
            if (hit != null) return hit
        }
        val value = loader()
        cacheMutex.withLock {
            // Do not pin an empty (often transient-failure) result for five minutes.
            if (value.isNotEmpty()) {
                cache[key] = CacheEntry(value, TimeSource.Monotonic.markNow())
            } else {
                cache.remove(key)
            }
        }
        return value
    }

    private fun cacheKey(prefix: String, cfg: FeedSourceConfig): String = buildString {
        append(prefix).append('|')
        append(cfg.sourceId).append('|').append(cfg.customBaseUrl).append('|')
        append(cfg.trendingLanguage).append('|').append(cfg.trendingRange).append('|')
        append(cfg.githubSort).append('|').append(cfg.githubMinStars).append('|')
        append(cfg.githubMaxStars).append('|').append(cfg.githubIncludeArchived).append('|')
        append(cfg.komiCategory).append('|').append(cfg.komiPlatform)
    }

    // ── GitHub Search (official REST source) ────────────────────────────────

    private suspend fun searchGitHub(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val days = when (cfg.trendingRange) {
            "Weekly" -> 7
            "Monthly" -> 30
            else -> 1
        }
        val created = (Clock.System.now() - days.days)
            .toLocalDateTime(TimeZone.UTC)
            .date
            .toString()
        val langPart = if (cfg.trendingLanguage == "All") "" else " language:${cfg.trendingLanguage}"
        val minStars = cfg.githubMinStars.coerceAtLeast(0)
        val maxStars = cfg.githubMaxStars.takeIf { it > minStars }
        val starPart = if (maxStars != null) "stars:$minStars..$maxStars" else "stars:>=$minStars"
        val archivedPart = if (cfg.githubIncludeArchived) "" else " archived:false"
        val query = "$starPart$langPart created:>$created$archivedPart"
        val sort = when (cfg.githubSort) {
            "forks", "updated" -> cfg.githubSort
            else -> "stars"
        }
        return githubSearch(query, sort, forceFresh)
            .getOrThrow()
            .map { it.toDiscoverItem() }
    }

    private fun RepoSummary.toDiscoverItem(): DiscoverItem = DiscoverItem(
        id = DiscoverItem.stableId(owner, name),
        source = FeedSourceOption.GITHUB_SEARCH,
        owner = owner,
        repo = name,
        htmlUrl = "https://github.com/$fullName",
        description = description,
        language = language,
        stars = stargazersCount,
        forks = forksCount,
        ownerAvatarUrl = ownerAvatarUrl.takeIf { it.isNotBlank() }
            ?: "https://avatars.githubusercontent.com/$owner"
    )

    // ── GitHub Trending API (community/self-hosted shapes) ──────────────────

    @Serializable
    private data class TrendingApiResponseItem(
        val author: String = "",
        val name: String = "",
        val url: String = "",
        val description: String? = null,
        val language: String? = null,
        val stars: Int = 0,
        val forks: Int = 0,
        @SerialName("currentPeriodStars") val currentPeriodStars: Int = 0
    )

    private suspend fun fetchGitHubTrendingApi(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val source = FeedSourceOption.GITHUB_TRENDING_API
        val base = baseUrlFor(source, cfg.customBaseUrl)
        if (base.isEmpty()) return emptyList()
        val since = when (cfg.trendingRange) {
            "Weekly" -> "weekly"
            "Monthly" -> "monthly"
            else -> "daily"
        }
        val lang = if (cfg.trendingLanguage == "All") "" else cfg.trendingLanguage.lowercase()
        val langParam = lang.encodeURLParameter()
        val days = when (since) {
            "weekly" -> 7
            "monthly" -> 30
            else -> 1
        }
        val periodLabel = when (since) {
            "weekly" -> "week"
            "monthly" -> "month"
            else -> "day"
        }

        fun appendFilters(url: String): String = buildString {
            append(url)
            append("?since=$since&days=$days")
            if (langParam.isNotEmpty()) {
                append("&language=$langParam&lang=$langParam")
            }
        }

        val urls = listOf(
            appendFilters("${base}repositories"),
            appendFilters(base.removeSuffix("/"))
        )
        for (url in urls) {
            val body = requestText(url, forceFresh) ?: continue
            if (body.isBlank()) continue
            val legacy: List<DiscoverItem> = runCatching {
                json.decodeFromString<List<TrendingApiResponseItem>>(body)
                    .map { it.toDiscoverItem(periodLabel) }
            }.getOrDefault(emptyList())
            if (legacy.isNotEmpty()) return legacy
            val envelope = parseSearchProxyEnvelope(body, periodLabel)
            if (envelope.isNotEmpty()) return envelope
        }
        return emptyList()
    }

    private fun TrendingApiResponseItem.toDiscoverItem(periodLabel: String): DiscoverItem {
        val owner = author
        val repo = name
        return DiscoverItem(
            id = DiscoverItem.stableId(owner, repo),
            source = FeedSourceOption.GITHUB_TRENDING_API,
            owner = owner,
            repo = repo,
            htmlUrl = url.takeIf { it.isNotBlank() } ?: "https://github.com/$owner/$repo",
            description = description,
            language = language,
            stars = stars,
            forks = forks,
            ownerAvatarUrl = "https://avatars.githubusercontent.com/$owner",
            starDelta = if (currentPeriodStars > 0) StarDelta(currentPeriodStars, periodLabel) else null
        )
    }

    private fun parseSearchProxyEnvelope(body: String, periodLabel: String): List<DiscoverItem> {
        val env = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val itemsEl = env["items"] as? JsonArray
            ?: env["data"] as? JsonArray
            ?: env["repositories"] as? JsonArray
            ?: env["repos"] as? JsonArray
            ?: return emptyList()
        return itemsEl.mapNotNull { rowElement ->
            val row = rowElement as? JsonObject ?: return@mapNotNull null
            val fullName = row.rowStr("name").ifBlank { row.rowStr("full_name") }
            if (fullName.isBlank()) return@mapNotNull null
            val parts = fullName.split("/", limit = 2).map { it.trim() }
            val owner = parts.getOrNull(0).orEmpty()
            val repo = parts.getOrNull(1).orEmpty().ifBlank { row.rowStr("repo") }
            if (owner.isBlank() || repo.isBlank()) return@mapNotNull null
            val ownerObj = row["owner"] as? JsonObject
            val ownerLogin = ownerObj?.rowStr("login")?.ifBlank { null } ?: owner
            val stars = row.rowStr("stars").extractInt()
            val forks = row.rowStr("forks").extractInt()
            val htmlUrl = row.rowStr("url").ifBlank { row.rowStr("html_url") }
                .ifBlank { "https://github.com/$owner/$repo" }
            val language = row.rowStr("language").ifBlank { row.rowStr("primary_language") }
            val description = row.rowStr("description")
            val topics = (row["topics"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            DiscoverItem(
                id = DiscoverItem.stableId(ownerLogin, repo),
                source = FeedSourceOption.GITHUB_TRENDING_API,
                owner = ownerLogin,
                repo = repo,
                htmlUrl = htmlUrl,
                description = description.takeIf { it.isNotBlank() },
                language = language.takeIf { it.isNotBlank() },
                stars = stars,
                forks = forks,
                topics = topics,
                ownerAvatarUrl = ownerObj?.rowStr("avatar")?.ifBlank { null }
                    ?: ownerObj?.rowStr("avatar_url")?.ifBlank { null }
                    ?: "https://avatars.githubusercontent.com/$ownerLogin",
                starDelta = maybeStarsDelta(row, periodLabel)
            )
        }
    }

    private fun maybeStarsDelta(row: JsonObject, periodLabel: String): StarDelta? {
        for (key in listOf("currentPeriodStars", "stars_delta", "period_stars", "delta")) {
            val value = row.rowStr(key).extractInt()
            if (value > 0) return StarDelta(value, periodLabel)
        }
        return null
    }

    // ── OSS Insight — /v1/trends/repos/?period=&language= ──────────────────

    private suspend fun fetchOssInsight(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val source = FeedSourceOption.OSS_INSIGHT
        val base = baseUrlFor(source, cfg.customBaseUrl)
        val langParam = if (cfg.trendingLanguage == "All") {
            ""
        } else {
            "&language=" + cfg.trendingLanguage.encodeURLParameter()
        }
        val period = when (cfg.trendingRange) {
            "Weekly" -> "past_7_days"
            "Monthly" -> "past_1_month"
            else -> "past_24_hours"
        }
        val periodLabel = when (cfg.trendingRange) {
            "Weekly" -> "week"
            "Monthly" -> "month"
            else -> "day"
        }
        val url = "${base}trends/repos/?period=$period$langParam"
        return runCatching {
            val body = requestText(url, forceFresh) ?: return@runCatching emptyList<DiscoverItem>()
            val env = json.parseToJsonElement(body) as? JsonObject
                ?: return@runCatching emptyList<DiscoverItem>()
            val data = env["data"] as? JsonObject
                ?: return@runCatching emptyList<DiscoverItem>()
            val rows = data["rows"] as? JsonArray
                ?: return@runCatching emptyList<DiscoverItem>()
            rows.mapNotNull { rowElement ->
                (rowElement as? JsonObject)?.toDiscoverItem(periodLabel)
            }
        }.getOrDefault(emptyList())
    }

    private fun JsonObject.toDiscoverItem(periodLabel: String): DiscoverItem {
        val repoName = rowStr("repo_name").ifBlank { "unknown/repo" }
        val owner = repoName.substringBefore('/', "unknown")
        val repo = repoName.substringAfter('/', "repo")
        val stars = rowStr("stars").extractInt()
        val forks = rowStr("forks").extractInt()
        val totalScore = rowStr("total_score").extractInt()
        return DiscoverItem(
            id = DiscoverItem.stableId(owner, repo),
            source = FeedSourceOption.OSS_INSIGHT,
            owner = owner,
            repo = repo,
            htmlUrl = "https://github.com/$repoName",
            description = rowStr("description").takeIf { it.isNotBlank() },
            language = rowStr("primary_language").takeIf { it.isNotBlank() },
            stars = stars,
            forks = forks,
            ownerAvatarUrl = "https://avatars.githubusercontent.com/$owner",
            starDelta = if (totalScore > 0) StarDelta(totalScore, periodLabel) else null
        )
    }

    private fun JsonObject.rowStr(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    // ── Komi Store top charts / discovery feed ──────────────────────────────

    private val komiChartCategories = setOf("trending", "new-releases", "most-popular")
    private val komiChartPlatforms = setOf("android", "windows", "macos", "linux")
    private val komiDiscoverPlatforms = komiChartPlatforms + "all"

    private suspend fun fetchKomiTopCharts(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val source = FeedSourceOption.KOMI_TOP_CHARTS
        val base = baseUrlFor(source, cfg.customBaseUrl)
        val category = cfg.komiCategory.takeIf { it in komiChartCategories } ?: "trending"
        val platform = cfg.komiPlatform.takeIf { it in komiChartPlatforms } ?: "android"
        val primaryUrl = base.ifEmpty { source.defaultBaseUrl } + "categories/$category/$platform"
        val mirrorUrls = listOf(
            "https://raw.githubusercontent.com/kurikomi-labs/komi-store-backend-data/main/cached-data/$category/$platform.json",
            "https://cdn.jsdelivr.net/gh/kurikomi-labs/komi-store-backend-data@main/cached-data/$category/$platform.json"
        )
        val primaryBody = withTimeoutOrNull(primaryDeadlineMs) {
            requestText(primaryUrl, forceFresh)
        }
        parseKomiItems(primaryBody, source).takeIf { it.isNotEmpty() }?.let { return it }
        for (mirror in mirrorUrls) {
            val body = requestText(mirror, forceFresh) ?: continue
            parseKomiEnvelope(body, source)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return emptyList()
    }

    private suspend fun fetchKomiDiscoverFeed(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val source = FeedSourceOption.KOMI_DISCOVER
        val base = baseUrlFor(source, cfg.customBaseUrl).ifEmpty { source.defaultBaseUrl }
        val platform = cfg.komiPlatform.takeIf { it in komiDiscoverPlatforms } ?: "android"
        val primaryUrl = if (platform == "all") {
            base.trimEnd('/') + "/feed?limit=30"
        } else {
            base.trimEnd('/') + "/feed?platform=$platform&limit=30"
        }
        val primaryBody = withTimeoutOrNull(primaryDeadlineMs) {
            requestText(primaryUrl, forceFresh)
        }
        parseKomiEnvelope(primaryBody, source)?.takeIf { it.isNotEmpty() }?.let { return it }
        val mirrors = listOf(
            "https://raw.githubusercontent.com/kurikomi-labs/komi-store-backend-data/main/cached-data/feed/$platform.json",
            "https://cdn.jsdelivr.net/gh/kurikomi-labs/komi-store-backend-data@main/cached-data/feed/$platform.json"
        )
        for (mirror in mirrors) {
            val body = requestText(mirror, forceFresh) ?: continue
            parseKomiEnvelope(body, source)?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return emptyList()
    }

    private fun parseKomiEnvelope(body: String?, source: FeedSourceOption): List<DiscoverItem>? {
        if (body.isNullOrBlank()) return null
        val env = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        if (env == null) {
            return parseKomiItems(body, source).takeIf { it.isNotEmpty() }
        }
        val items = (env["items"] ?: env["repositories"]) as? JsonArray ?: return null
        return parseKomiArray(items, source).takeIf { it.isNotEmpty() }
    }

    private fun parseKomiItems(body: String?, source: FeedSourceOption): List<DiscoverItem> {
        if (body.isNullOrBlank()) return emptyList()
        val arr = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull()
            ?: return emptyList()
        return parseKomiArray(arr, source)
    }

    private fun parseKomiArray(arr: JsonArray, source: FeedSourceOption): List<DiscoverItem> =
        arr.mapNotNull { el ->
            val row = el as? JsonObject ?: return@mapNotNull null
            val fullName = row.rowStr("fullName").ifBlank { row.rowStr("full_name") }
            if (!fullName.contains('/')) return@mapNotNull null
            val owner = fullName.substringBefore('/')
            val repo = fullName.substringAfter('/')
            val ownerObj = row["owner"] as? JsonObject
            val stars = row.rowStr("stargazersCount").extractInt()
            val forks = row.rowStr("forksCount").extractInt()
            val daily = row.rowStr("dailyStars").extractInt()
            val topics = (row["topics"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            DiscoverItem(
                id = DiscoverItem.stableId(owner, repo),
                source = source,
                owner = owner,
                repo = repo,
                htmlUrl = row.rowStr("htmlUrl").ifBlank { "https://github.com/$owner/$repo" },
                description = row.rowStr("description").takeIf { it.isNotBlank() },
                language = row.rowStr("language").takeIf { it.isNotBlank() },
                stars = stars,
                forks = forks,
                topics = topics,
                ownerAvatarUrl = ownerObj?.rowStr("avatarUrl")?.ifBlank { null }
                    ?: "https://avatars.githubusercontent.com/$owner",
                starDelta = if (daily > 0) StarDelta(daily, "day") else null
            )
        }

    // ── Hacker News Show HN ────────────────────────────────────────────────

    @Serializable
    private data class HnItem(
        val id: Long = 0,
        val title: String = "",
        val url: String? = null,
        val score: Int = 0,
        val by: String = "",
        @SerialName("descendants") val descendants: Int = 0
    )

    private suspend fun fetchHackerNewsShowHN(forceFresh: Boolean): List<DiscoverItem> = coroutineScope {
        val source = FeedSourceOption.HACKER_NEWS_SHOWHN
        val base = baseUrlFor(source, "")
        val limit = if (forceFresh) 60 else 40
        val ids = runCatching {
            requestText("${base}showstories.json", forceFresh)
                ?.let { json.decodeFromString<List<Long>>(it) }
        }.getOrNull().orEmpty()

        val allItems = ids.take(limit).chunked(20).flatMap { chunk ->
            chunk.map { id ->
                async {
                    runCatching {
                        requestText("${base}item/$id.json", forceFresh)
                            ?.let { json.decodeFromString<HnItem>(it) }
                    }.getOrNull()
                }
            }.awaitAll().mapNotNull { it }
        }

        allItems.mapNotNull { item ->
            val parsed = HnLinkParser.parseGitHubRepo(item.url) ?: return@mapNotNull null
            val (owner, repoName) = parsed
            DiscoverItem(
                id = DiscoverItem.stableId(owner, repoName),
                source = source,
                owner = owner,
                repo = repoName,
                htmlUrl = "https://github.com/$owner/$repoName",
                ownerAvatarUrl = "https://avatars.githubusercontent.com/$owner",
                description = item.title.takeIf { it.isNotBlank() },
                communitySignal = CommunitySignal(
                    platform = CommunitySignal.Platform.HACKER_NEWS,
                    postTitle = item.title,
                    postUrl = "https://news.ycombinator.com/item?id=${item.id}",
                    score = item.score,
                    author = item.by.ifBlank { null }
                )
            )
        }.sortedByDescending { it.communitySignal?.score ?: 0 }
    }

    // ── npm Registry ───────────────────────────────────────────────────────

    @Serializable
    private data class NpmSearchResponse(
        val objects: List<NpmSearchObject> = emptyList()
    )

    @Serializable
    private data class NpmSearchObject(
        val downloads: NpmDownloads? = null,
        val `package`: NpmPackage = NpmPackage()
    )

    @Serializable
    private data class NpmDownloads(val monthly: Int = 0)

    @Serializable
    private data class NpmPackage(
        val name: String = "",
        val description: String? = null,
        val links: NpmLinks? = null,
        val keywords: List<String> = emptyList()
    )

    @Serializable
    private data class NpmLinks(val repository: String? = null, val homepage: String? = null)

    private suspend fun fetchNpmRegistry(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val source = FeedSourceOption.NPM_REGISTRY
        val base = baseUrlFor(source, cfg.customBaseUrl)
        if (base.isEmpty()) return emptyList()
        val url = "${base}-/v1/search?text=keywords%3Aopensource&size=30"
        val body = requestText(url, forceFresh) ?: return emptyList()
        val response = runCatching { json.decodeFromString<NpmSearchResponse>(body) }.getOrNull()
            ?: return emptyList()
        return response.objects.mapNotNull { row ->
            val github = HnLinkParser.parseGitHubRepo(row.`package`.links?.repository)
                ?: HnLinkParser.parseGitHubRepo(row.`package`.links?.homepage)
                ?: return@mapNotNull null
            val (owner, repoName) = github
            DiscoverItem(
                id = DiscoverItem.stableId(owner, repoName),
                source = source,
                owner = owner,
                repo = repoName,
                htmlUrl = "https://github.com/$owner/$repoName",
                description = row.`package`.description,
                topics = row.`package`.keywords.take(4),
                ownerAvatarUrl = "https://avatars.githubusercontent.com/$owner",
                communitySignal = CommunitySignal(
                    platform = CommunitySignal.Platform.NPM,
                    postTitle = row.`package`.name,
                    postUrl = "https://www.npmjs.com/package/${row.`package`.name}",
                    score = row.downloads?.monthly ?: 0
                )
            )
        }.distinctBy { it.id }
    }

    // ── Lobsters ───────────────────────────────────────────────────────────

    @Serializable
    private data class LobstersStory(
        val title: String = "",
        val url: String? = null,
        val score: Int = 0,
        @SerialName("short_id_url") val shortIdUrl: String = "",
        val submitter_user: String? = null,
        val tags: List<String> = emptyList()
    )

    private suspend fun fetchLobsters(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val source = FeedSourceOption.LOBSTERS
        val base = baseUrlFor(source, cfg.customBaseUrl)
        if (base.isEmpty()) return emptyList()
        val body = requestText("${base}hottest.json", forceFresh) ?: return emptyList()
        val stories = runCatching { json.decodeFromString<List<LobstersStory>>(body) }.getOrNull()
            ?: return emptyList()
        return stories.mapNotNull { story ->
            val (owner, repoName) = HnLinkParser.parseGitHubRepo(story.url) ?: return@mapNotNull null
            DiscoverItem(
                id = DiscoverItem.stableId(owner, repoName),
                source = source,
                owner = owner,
                repo = repoName,
                htmlUrl = "https://github.com/$owner/$repoName",
                description = story.title,
                topics = story.tags.take(4),
                ownerAvatarUrl = "https://avatars.githubusercontent.com/$owner",
                communitySignal = CommunitySignal(
                    platform = CommunitySignal.Platform.LOBSTERS,
                    postTitle = story.title,
                    postUrl = story.shortIdUrl,
                    score = story.score,
                    author = story.submitter_user
                )
            )
        }.distinctBy { it.id }
    }

    // ── Reddit JSON ────────────────────────────────────────────────────────

    private suspend fun fetchRedditTop(cfg: FeedSourceConfig, forceFresh: Boolean): List<DiscoverItem> {
        val source = FeedSourceOption.REDDIT_TOP
        val base = baseUrlFor(source, cfg.customBaseUrl)
        if (base.isEmpty()) return emptyList()
        val subs = listOf("programming", "androiddev", "MachineLearning")
        val limit = if (forceFresh) 30 else 25
        val all = mutableListOf<Triple<RedditJsonParser.ParsedPost, String, String>>()
        for (sub in subs) {
            val url = "${base}r/$sub/top.json?t=week&limit=$limit"
            val body = requestText(url, forceFresh) ?: continue
            val posts = RedditJsonParser.parseTopPosts(body)
            for (post in posts) {
                val parsed = HnLinkParser.parseGitHubRepo(post.url) ?: continue
                all += Triple(post, parsed.first, parsed.second)
            }
        }
        return all
            .sortedByDescending { it.first.score }
            .map { (post, owner, repoName) ->
                DiscoverItem(
                    id = DiscoverItem.stableId(owner, repoName),
                    source = source,
                    owner = owner,
                    repo = repoName,
                    htmlUrl = "https://github.com/$owner/$repoName",
                    ownerAvatarUrl = "https://avatars.githubusercontent.com/$owner",
                    description = post.subreddit,
                    communitySignal = CommunitySignal(
                        platform = CommunitySignal.Platform.REDDIT,
                        postTitle = post.title,
                        postUrl = post.url,
                        score = post.score,
                        subreddit = post.subreddit,
                        author = null
                    )
                )
            }
    }

    // ── Low-level HTTP ─────────────────────────────────────────────────────

    private suspend fun requestText(url: String, forceFresh: Boolean): String? {
        return try {
            val response = client.get(url) {
                headers.append(HttpHeaders.UserAgent, AppBranding.USER_AGENT)
                headers.append(HttpHeaders.Accept, "application/json, text/plain;q=0.9")
                if (forceFresh) headers.append(HttpHeaders.CacheControl, "no-cache")
            }
            if (!response.status.isSuccess()) null else response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
}

/** Greedy-parse the first integer-looking sequence out of a numeric value. */
private fun String.extractInt(): Int {
    val digits = filter { it.isDigit() }
    return digits.toIntOrNull() ?: 0
}

/** Simple GitHub repository-URL parser shared by HN, npm, Lobsters and Reddit extracts. */
private object HnLinkParser {
    private val regex = Regex(
        "https?://(?:www\\.)?github\\.com/([A-Za-z0-9_\\-+.]+)/([A-Za-z0-9_.\\-]+)",
        RegexOption.IGNORE_CASE
    )
    private val blockedOwners = setOf(
        "about", "features", "pricing", "login", "signup", "settings",
        "explore", "trending", "collections", "sponsors", "marketplace",
        "orgs", "topics", "notifications", "pulls", "issues", "new", "gist"
    )
    private val blockedNames = setOf("about", "settings", "notifications", "stars", "repositories")

    fun parseGitHubRepo(rawUrl: String?): Pair<String, String>? {
        val url = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val match = regex.find(url) ?: return null
        val owner = match.groupValues[1]
        val name = match.groupValues[2].removeSuffix(".git")
        if (owner.lowercase() in blockedOwners || name.lowercase() in blockedNames) return null
        return if (name.isNotBlank()) owner to name else null
    }
}

/** Reddit JSON top-listing parser. Maps to a flat list of posts that mention a GitHub link. */
private object RedditJsonParser {
    @Serializable
    private data class Listing(val data: ListingData = ListingData())

    @Serializable
    private data class ListingData(val children: List<Child> = emptyList())

    @Serializable
    private data class Child(val data: Post = Post())

    @Serializable
    private data class Post(
        val title: String = "",
        val url: String = "",
        val score: Int = 0,
        val subreddit: String = "",
        val selftext: String = "",
        @SerialName("selftext_html") val selftextHtml: String? = null,
        val permalink: String = ""
    )

    data class ParsedPost(
        val title: String,
        val url: String,
        val score: Int,
        val subreddit: String,
        val permalink: String
    )

    private val githubLink = Regex("https?://(?:www\\.)?github\\.com/[A-Za-z0-9_\\-+.]+/[A-Za-z0-9_.\\-]+")

    fun parseTopPosts(body: String): List<ParsedPost> {
        val listing = runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<Listing>(body)
        }.getOrNull() ?: return emptyList()
        return listing.data.children.mapNotNull { child ->
            val post = child.data
            val resolved = HnLinkParser.parseGitHubRepo(post.url)?.let { post.url }
                ?: post.selftext.takeIf { it.isNotBlank() }?.let { githubLink.find(it)?.value }
                ?: post.selftextHtml?.let { githubLink.find(it)?.value }
            if (resolved == null) return@mapNotNull null
            ParsedPost(
                title = post.title.ifBlank { resolved },
                url = resolved,
                score = post.score,
                subreddit = post.subreddit,
                permalink = post.permalink
            )
        }
    }
}
