package dev.maxxing.github.network

import dev.maxxing.github.model.CommunitySignal
import dev.maxxing.github.model.FeedSourceConfig
import dev.maxxing.github.model.FeedSourceOption
import dev.maxxing.github.model.RepoSummary
import dev.maxxing.github.model.StarDelta
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedSourceServiceTest {
    private fun client(engine: MockEngine): HttpClient = HttpClient(engine)

    private fun MockRequestHandleScope.jsonResponse(body: String, status: HttpStatusCode = HttpStatusCode.OK) = respond(
        content = body,
        status = status,
        headers = headersOf(HttpHeaders.ContentType, "application/json")
    )

    @Test
    fun githubSearchBuildsQualifiersAndMapsRepos() = runTest {
        var capturedQuery = ""
        var capturedSort = ""
        var capturedForce = false
        val service = FeedSourceService(
            githubSearch = { query, sort, forceFresh ->
                capturedQuery = query
                capturedSort = sort
                capturedForce = forceFresh
                Result.success(
                    listOf(
                        RepoSummary(
                            id = "1",
                            name = "app",
                            owner = "octo",
                            fullName = "octo/app",
                            description = "desc",
                            language = "Kotlin",
                            stargazersCount = 120,
                            forksCount = 7,
                            ownerAvatarUrl = ""
                        )
                    )
                )
            }
        )
        val config = FeedSourceConfig(
            sourceId = FeedSourceOption.GITHUB_SEARCH.id,
            trendingLanguage = "Kotlin",
            trendingRange = "Weekly",
            githubSort = "forks",
            githubMinStars = 100,
            githubMaxStars = 500,
            githubIncludeArchived = false
        )
        val result = service.loadTrending(config, forceFresh = true).getOrThrow()
        assertTrue(capturedForce)
        assertEquals("forks", capturedSort)
        assertTrue(capturedQuery.contains("stars:100..500"))
        assertTrue(capturedQuery.contains("language:Kotlin"))
        assertTrue(capturedQuery.contains("created:>"))
        assertTrue(capturedQuery.contains("archived:false"))
        assertEquals(1, result.size)
        assertEquals("octo/app", result[0].fullName)
        assertEquals(120, result[0].stars)
        assertEquals(FeedSourceOption.GITHUB_SEARCH, result[0].source)
        assertEquals("https://avatars.githubusercontent.com/octo", result[0].ownerAvatarUrl)
    }

    @Test
    fun customEndpointMustUseHttpsAndUnconfiguredSourcesStayEmpty() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse("[]")
        }
        val service = FeedSourceService(
            githubSearch = { _, _, _ -> Result.success(emptyList()) },
            httpClient = client(engine)
        )
        val insecure = FeedSourceConfig(
            sourceId = FeedSourceOption.REDDIT_TOP.id,
            customBaseUrl = "http://insecure.example/"
        )
        assertFalse(service.isConfigured(FeedSourceOption.REDDIT_TOP, insecure.customBaseUrl))
        assertEquals("", service.baseUrlFor(FeedSourceOption.REDDIT_TOP, insecure.customBaseUrl))
        assertTrue(service.loadFeatured(insecure).getOrThrow().isEmpty())
        assertEquals(0, calls)

        val configured = FeedSourceConfig(
            sourceId = FeedSourceOption.GITHUB_TRENDING_API.id,
            customBaseUrl = "https://trend.example/api"
        )
        assertTrue(service.isConfigured(FeedSourceOption.GITHUB_TRENDING_API, configured.customBaseUrl))
        assertEquals("https://trend.example/api/", service.baseUrlFor(FeedSourceOption.GITHUB_TRENDING_API, configured.customBaseUrl))
    }

    @Test
    fun githubTrendingApiParsesLegacyAndEnvelopeShapes() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            when {
                request.url.encodedPath.endsWith("/repositories") && request.url.parameters["since"] == "weekly" -> jsonResponse(
                    """
                    [
                      {"author":"octo","name":"app","url":"https://github.com/octo/app",
                       "description":"legacy","language":"Kotlin","stars":42,"forks":3,"currentPeriodStars":9}
                    ]
                    """.trimIndent()
                )
                else -> jsonResponse(
                    """
                    {"items":[{"name":"other/repo","url":"https://github.com/other/repo",
                      "description":"envelope","primary_language":"Rust","stars":"15","forks":"2",
                      "owner":{"login":"other","avatar":"https://a/other"},"topics":["cli"]}]}
                    """.trimIndent()
                )
            }
        }
        val service = FeedSourceService(
            githubSearch = { _, _, _ -> Result.success(emptyList()) },
            httpClient = client(engine)
        )
        val legacy = service.loadTrending(
            FeedSourceConfig(
                sourceId = FeedSourceOption.GITHUB_TRENDING_API.id,
                customBaseUrl = "https://trend.example/",
                trendingLanguage = "Kotlin",
                trendingRange = "Weekly"
            ),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, legacy.size)
        assertEquals("octo/app", legacy[0].fullName)
        assertEquals(StarDelta(9, "week"), legacy[0].starDelta)
        assertEquals(1, calls)

        val envelope = service.loadTrending(
            FeedSourceConfig(
                sourceId = FeedSourceOption.GITHUB_TRENDING_API.id,
                customBaseUrl = "https://trend.example/api",
                trendingLanguage = "All",
                trendingRange = "Daily"
            ),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, envelope.size)
        assertEquals("other/repo", envelope[0].fullName)
        assertEquals("Rust", envelope[0].language)
        assertEquals(listOf("cli"), envelope[0].topics)
        assertEquals("https://a/other", envelope[0].ownerAvatarUrl)
    }

    @Test
    fun ossInsightParsesSqlRowsAndMapsScoreToStarDelta() = runTest {
        val engine = MockEngine {
            jsonResponse(
                """
                {"type":"sql_endpoint","data":{"rows":[
                  {"repo_name":"oss/repo","primary_language":"Go","description":"fast","stars":"500",
                   "forks":"20","total_score":"77"}
                ]}}
                """.trimIndent()
            )
        }
        val service = FeedSourceService(
            githubSearch = { _, _, _ -> Result.success(emptyList()) },
            httpClient = client(engine)
        )
        val items = service.loadFeatured(
            FeedSourceConfig(
                sourceId = FeedSourceOption.OSS_INSIGHT.id,
                customBaseUrl = "https://oss.example/v1/",
                trendingLanguage = "Go",
                trendingRange = "Monthly"
            ),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, items.size)
        assertEquals("oss/repo", items[0].fullName)
        assertEquals(500, items[0].stars)
        assertEquals(StarDelta(77, "month"), items[0].starDelta)
        assertEquals(FeedSourceOption.OSS_INSIGHT, items[0].source)
    }

    @Test
    fun komiFallsBackToMirrorsAfterPrimaryFailure() = runTest {
        val engine = MockEngine { request ->
            when {
                request.url.host == "api.github-store.org" -> jsonResponse("", HttpStatusCode.InternalServerError)
                request.url.encodedPath.contains("/cached-data/trending/android.json") -> jsonResponse(
                    """
                    {"repositories":[{"fullName":"komi/app","stargazersCount":900,"forksCount":12,
                      "dailyStars":30,"language":"Kotlin","description":"chart","owner":{"avatarUrl":"https://a/k"}}]}
                    """.trimIndent()
                )
                else -> jsonResponse("", HttpStatusCode.NotFound)
            }
        }
        val service = FeedSourceService(
            githubSearch = { _, _, _ -> Result.success(emptyList()) },
            httpClient = client(engine)
        )
        val items = service.loadTrending(
            FeedSourceConfig(
                sourceId = FeedSourceOption.KOMI_TOP_CHARTS.id,
                komiCategory = "trending",
                komiPlatform = "android"
            ),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, items.size)
        assertEquals("komi/app", items[0].fullName)
        assertEquals(StarDelta(30, "day"), items[0].starDelta)
        assertEquals("https://a/k", items[0].ownerAvatarUrl)
    }

    @Test
    fun hackerNewsShowHnExtractsGithubLinksAndCommunitySignal() = runTest {
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("showstories.json") -> jsonResponse("[101,102]")
                request.url.encodedPath.endsWith("item/101.json") -> jsonResponse(
                    """{"id":101,"title":"Show HN: My tool","url":"https://github.com/hn/tool","score":55,"by":"alice"}"""
                )
                request.url.encodedPath.endsWith("item/102.json") -> jsonResponse(
                    """{"id":102,"title":"Show HN: Not a repo","url":"https://github.com/about","score":90,"by":"bob"}"""
                )
                else -> jsonResponse("null")
            }
        }
        val service = FeedSourceService(
            githubSearch = { _, _, _ -> Result.success(emptyList()) },
            httpClient = client(engine)
        )
        val items = service.loadFeatured(
            FeedSourceConfig(sourceId = FeedSourceOption.HACKER_NEWS_SHOWHN.id),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, items.size)
        assertEquals("hn/tool", items[0].fullName)
        val signal = assertNotNull(items[0].communitySignal)
        assertEquals(CommunitySignal.Platform.HACKER_NEWS, signal.platform)
        assertEquals(55, signal.score)
        assertEquals("https://news.ycombinator.com/item?id=101", signal.postUrl)
    }

    @Test
    fun npmLobstersAndRedditMapGithubReposAndSkipInvalidLinks() = runTest {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.contains("/-/v1/search") -> jsonResponse(
                    """
                    {"objects":[
                      {"downloads":{"monthly":1200},"package":{"name":"pkg","description":"npm pkg",
                        "links":{"repository":"https://github.com/npm/pkg"},"keywords":["a","b"]}},
                      {"package":{"name":"bad","links":{"repository":"https://github.com/about"}}}
                    ]}
                    """.trimIndent()
                )
                path.endsWith("hottest.json") -> jsonResponse(
                    """
                    [{"title":"Lobster post","url":"https://github.com/lob/repo","score":40,
                      "short_id_url":"https://lobste.rs/s/abc","submitter_user":"u","tags":["t"]},
                     {"title":"not repo","url":"https://example.com/x","score":99}]
                    """.trimIndent()
                )
                path.endsWith("/r/programming/top.json") -> jsonResponse(
                    """
                    {"data":{"children":[{"data":{"title":"Reddit post","url":"https://github.com/red/repo",
                      "score":77,"subreddit":"programming","permalink":"/r/programming/comments/1"}}]}}
                    """.trimIndent()
                )
                else -> jsonResponse("""{"data":{"children":[]}}""")
            }
        }
        val service = FeedSourceService(
            githubSearch = { _, _, _ -> Result.success(emptyList()) },
            httpClient = client(engine)
        )
        val npm = service.loadFeatured(
            FeedSourceConfig(sourceId = FeedSourceOption.NPM_REGISTRY.id, customBaseUrl = "https://npm.example/"),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, npm.size)
        assertEquals("npm/pkg", npm[0].fullName)
        assertEquals(CommunitySignal.Platform.NPM, npm[0].communitySignal?.platform)
        assertEquals(1200, npm[0].communitySignal?.score)

        val lobsters = service.loadFeatured(
            FeedSourceConfig(sourceId = FeedSourceOption.LOBSTERS.id, customBaseUrl = "https://lob.example/"),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, lobsters.size)
        assertEquals("lob/repo", lobsters[0].fullName)
        assertEquals(40, lobsters[0].communitySignal?.score)

        val reddit = service.loadFeatured(
            FeedSourceConfig(sourceId = FeedSourceOption.REDDIT_TOP.id, customBaseUrl = "https://red.example/"),
            forceFresh = true
        ).getOrThrow()
        assertEquals(1, reddit.size)
        assertEquals("red/repo", reddit[0].fullName)
        assertEquals(CommunitySignal.Platform.REDDIT, reddit[0].communitySignal?.platform)
        assertEquals(77, reddit[0].communitySignal?.score)
        assertEquals("programming", reddit[0].communitySignal?.subreddit)
    }

    @Test
    fun thirdPartyRequestsNeverSendAuthorizationHeaders() = runTest {
        var authorization: String? = null
        var userAgent: String? = null
        val engine = MockEngine { request ->
            authorization = request.headers[HttpHeaders.Authorization]
            userAgent = request.headers[HttpHeaders.UserAgent]
            jsonResponse("""{"objects":[]}""")
        }
        val service = FeedSourceService(
            githubSearch = { _, _, _ -> Result.success(emptyList()) },
            httpClient = client(engine)
        )
        val config = FeedSourceConfig(
            sourceId = FeedSourceOption.NPM_REGISTRY.id,
            customBaseUrl = "https://registry.example/"
        )
        assertTrue(service.loadFeatured(config).getOrThrow().isEmpty())
        assertNull(authorization)
        assertNotNull(userAgent)
        assertTrue(userAgent!!.isNotBlank())
    }

    @Test
    fun successfulResultsAreCachedButEmptyResultsAreNotPinned() = runTest {
        var calls = 0
        var returnEmpty = false
        val service = FeedSourceService(
            githubSearch = { _, _, _ ->
                calls++
                if (returnEmpty) Result.success(emptyList())
                else Result.success(listOf(RepoSummary(id = "1", name = "a", owner = "o", fullName = "o/a")))
            }
        )
        val config = FeedSourceConfig(sourceId = FeedSourceOption.GITHUB_SEARCH.id)

        assertEquals(1, service.loadTrending(config).getOrThrow().size)
        assertEquals(1, service.loadTrending(config).getOrThrow().size)
        assertEquals(1, calls)
        assertEquals(1, service.loadTrending(config, forceFresh = true).getOrThrow().size)
        assertEquals(2, calls)

        val emptyService = FeedSourceService(
            githubSearch = { _, _, _ ->
                calls++
                if (returnEmpty) Result.success(emptyList())
                else Result.success(listOf(RepoSummary(id = "2", name = "b", owner = "o", fullName = "o/b")))
            }
        )
        returnEmpty = true
        assertTrue(emptyService.loadTrending(config).getOrThrow().isEmpty())
        returnEmpty = false
        assertEquals(1, emptyService.loadTrending(config).getOrThrow().size)
        assertEquals(1, emptyService.loadTrending(config).getOrThrow().size)
        assertEquals(4, calls)
    }

    @Test
    fun githubSearchFailureIsReturnedAndNotCached() = runTest {
        var calls = 0
        val service = FeedSourceService(
            githubSearch = { _, _, _ ->
                calls++
                if (calls == 1) Result.failure(IllegalStateException("boom"))
                else Result.success(listOf(RepoSummary(id = "1", name = "a", owner = "o", fullName = "o/a")))
            }
        )
        val config = FeedSourceConfig(sourceId = FeedSourceOption.GITHUB_SEARCH.id)
        assertTrue(service.loadTrending(config).isFailure)
        assertEquals(1, service.loadTrending(config).getOrThrow().size)
        assertEquals(2, calls)
    }
}
