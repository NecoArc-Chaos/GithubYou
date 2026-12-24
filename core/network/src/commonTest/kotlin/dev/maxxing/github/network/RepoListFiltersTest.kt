package dev.maxxing.github.network

import dev.maxxing.github.model.IssueFilterPreset
import dev.maxxing.github.model.IssueStateFilter
import dev.maxxing.github.model.RepoListFilter
import dev.maxxing.github.model.RepoListSort
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepoListFiltersTest {
    private fun createClient(engine: MockEngine): HttpClient = HttpClient(engine) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; isLenient = true })
        }
    }

    private fun repoJson(id: Int, name: String, fork: Boolean, private: Boolean = false) = """
        {
          "id": $id,
          "node_id": "R_$id",
          "name": "$name",
          "full_name": "octocat/$name",
          "private": $private,
          "fork": $fork,
          "default_branch": "main",
          "updated_at": "2026-11-15T00:00:00Z",
          "owner": { "login": "octocat", "avatar_url": "" }
        }
    """.trimIndent()

    @Test
    fun viewerRepositoriesRestSendsFilterAndSortParameters() = runTest {
        val captured = mutableListOf<Map<String, String>>()
        val engine = MockEngine { request ->
            captured += request.url.parameters.entries().associate { it.key to it.value.first() }
            respond(
                content = "[]",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val rest = GitHubRestService(createClient(engine))

        rest.fetchViewerRepositoriesRest(filter = RepoListFilter.ALL, sort = RepoListSort.UPDATED)
        rest.fetchViewerRepositoriesRest(filter = RepoListFilter.OWNER, sort = RepoListSort.CREATED)
        rest.fetchViewerRepositoriesRest(filter = RepoListFilter.MEMBER, sort = RepoListSort.PUSHED)
        rest.fetchViewerRepositoriesRest(filter = RepoListFilter.PUBLIC, sort = RepoListSort.NAME)
        rest.fetchViewerRepositoriesRest(filter = RepoListFilter.PRIVATE, sort = RepoListSort.UPDATED)

        assertEquals("updated", captured[0]["sort"])
        assertEquals("desc", captured[0]["direction"])
        assertNull(captured[0]["affiliation"])
        assertNull(captured[0]["visibility"])

        assertEquals("owner", captured[1]["affiliation"])
        assertEquals("created", captured[1]["sort"])
        assertEquals("organization_member", captured[2]["affiliation"])
        assertEquals("pushed", captured[2]["sort"])
        assertEquals("public", captured[3]["visibility"])
        assertEquals("full_name", captured[3]["sort"])
        assertEquals("asc", captured[3]["direction"])
        assertEquals("private", captured[4]["visibility"])
    }

    @Test
    fun viewerRepositoriesRestPageSendsPageAndFollowsLinkHeader() = runTest {
        val captured = mutableListOf<Map<String, String>>()
        val engine = MockEngine { request ->
            captured += request.url.parameters.entries().associate { it.key to it.value.first() }
            respond(
                content = "[]",
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("application/json"),
                    HttpHeaders.Link to listOf("<https://api.github.com/user/repos?page=3&per_page=40>; rel=\"next\"")
                )
            )
        }
        val rest = GitHubRestService(createClient(engine))
        val page = rest.fetchViewerRepositoriesRestPage(
            page = 2,
            filter = RepoListFilter.PRIVATE,
            sort = RepoListSort.NAME
        )
        assertEquals("2", captured.single()["page"])
        assertEquals("private", captured.single()["visibility"])
        assertEquals("full_name", captured.single()["sort"])
        assertEquals("asc", captured.single()["direction"])
        assertEquals("https://api.github.com/user/repos?page=3&per_page=40", page.nextCursor)
        assertTrue(page.hasNextPage)
    }

    @Test
    fun forksFilterKeepsOnlyForkedRepositories() = runTest {
        val engine = MockEngine {
            respond(
                content = "[${repoJson(1, "normal", fork = false)}, ${repoJson(2, "forked", fork = true)}]",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val rest = GitHubRestService(createClient(engine))
        val repos = rest.fetchViewerRepositoriesRest(filter = RepoListFilter.FORKS)
        assertEquals(listOf("forked"), repos.map { it.name })
        assertTrue(repos.single().isFork)
    }

    @Test
    fun searchRepositoriesRestPassesSortAndQuery() = runTest {
        val captured = mutableListOf<Pair<String?, String?>>()
        val engine = MockEngine { request ->
            captured += request.url.parameters["q"] to request.url.parameters["sort"]
            respond(
                content = """{"items":[]}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val rest = GitHubRestService(createClient(engine))
        rest.searchRepositoriesRest(query = "stars:>50 created:>2026-01-01", sort = "forks")
        rest.searchRepositoriesRest(query = "stars:>50", sort = "unknown")
        assertEquals("stars:>50 created:>2026-01-01" to "forks", captured[0])
        assertEquals("stars:>50" to "stars", captured[1])
    }

    @Test
    fun graphQlInvolvedPresetQueriesInvolvesQualifier() = runTest {
        val capturedBodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            capturedBodies += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            respond(
                content = """{"data":{"search":{"nodes":[]}}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val gql = GitHubGraphQlService(createClient(engine))
        val items = gql.fetchIssuesAndPulls(IssueFilterPreset.INVOLVED, "octocat", IssueStateFilter.OPEN)
        assertTrue(items.isEmpty())
        assertTrue(capturedBodies.single().contains("involves:octocat"))
        assertTrue(capturedBodies.single().contains("is:open"))
        assertFalse(capturedBodies.single().contains("mentions:octocat"))
    }
}
