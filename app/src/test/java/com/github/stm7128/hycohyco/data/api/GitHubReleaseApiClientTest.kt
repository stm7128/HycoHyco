package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.repository.AppUpdateRepositoryImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [GitHubReleaseApiClient] および [AppUpdateRepositoryImpl] のページング・レート制限検証テスト
 */
class GitHubReleaseApiClientTest {

    private fun releaseJson(
        tag: String,
        draft: Boolean = false,
        prerelease: Boolean = false,
    ): String = """
        {
          "tag_name": "$tag",
          "html_url": "https://github.com/stm7128/HycoHyco/releases/tag/$tag",
          "published_at": "2026-12-20T00:00:00Z",
          "draft": $draft,
          "prerelease": $prerelease,
          "body": ""
        }
    """.trimIndent()

    @Test
    fun `fetchReleasesPageはページ番号とLinkヘッダのrel_nextを正しく解釈する`() = runTest {
        var requestedUrl = ""
        val client = HttpClient(
            MockEngine { request ->
                requestedUrl = request.url.toString()
                respond(
                    content = "[${releaseJson("v1.17.1")}]",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/json"),
                        HttpHeaders.Link to listOf(
                            """<https://api.github.com/repos/stm7128/HycoHyco/releases?per_page=20&page=3>; rel="next", <https://api.github.com/repos/stm7128/HycoHyco/releases?per_page=20&page=5>; rel="last""""
                        ),
                    ),
                )
            }
        )
        client.use {
            val result = GitHubReleaseApiClient(it).fetchReleasesPage(page = 2, perPage = 20)
            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertTrue(requestedUrl.contains("per_page=20"))
            assertTrue(requestedUrl.contains("page=2"))
            assertEquals(2, page.page)
            assertTrue(page.hasNextPage)
            assertEquals(listOf("v1.17.1"), page.releases.map { dto -> dto.tagName })
        }
    }

    @Test
    fun `Linkヘッダにrel_nextがない場合はhasNextPageがfalseになる`() {
        val header = """<https://api.github.com/repos/stm7128/HycoHyco/releases?per_page=2&page=1>; rel="prev""""
        assertFalse(GitHubReleaseApiClient.hasNextReleasePage(header, rawCount = 2, perPage = 2))
    }

    @Test
    fun `Linkヘッダ欠落時は生件数がperPage以上ならフォールバックでtrueを返す`() {
        assertTrue(GitHubReleaseApiClient.hasNextReleasePage(null, rawCount = 20, perPage = 20))
        assertFalse(GitHubReleaseApiClient.hasNextReleasePage(null, rawCount = 19, perPage = 20))
        assertFalse(GitHubReleaseApiClient.hasNextReleasePage("", rawCount = 5, perPage = 20))
    }

    @Test
    fun `rawCountが0件または不正Linkヘッダやpage非増加の場合はhasNextPageがfalseになる`() {
        val validNextPage3 =
            """<https://api.github.com/repos/stm7128/HycoHyco/releases?per_page=20&page=3>; rel="next""""
        assertFalse(GitHubReleaseApiClient.hasNextReleasePage(validNextPage3, rawCount = 0, perPage = 20, currentPage = 2))

        val nextPageToken =
            """<https://api.github.com/repos/stm7128/HycoHyco/releases?per_page=20&page=3>; rel="nextpage""""
        assertFalse(GitHubReleaseApiClient.hasNextReleasePage(nextPageToken, rawCount = 20, perPage = 20, currentPage = 2))

        assertFalse(GitHubReleaseApiClient.hasNextReleasePage(validNextPage3, rawCount = 20, perPage = 20, currentPage = 3))
        assertFalse(GitHubReleaseApiClient.hasNextReleasePage(validNextPage3, rawCount = 20, perPage = 20, currentPage = 4))

        val foreignHost =
            """<https://evil.example/repos/stm7128/HycoHyco/releases?per_page=20&page=3>; rel="next""""
        assertFalse(GitHubReleaseApiClient.hasNextReleasePage(foreignHost, rawCount = 20, perPage = 20, currentPage = 2))

        val multiRelToken =
            """<https://api.github.com/repos/stm7128/HycoHyco/releases?per_page=20&page=3>; rel="prev next""""
        assertTrue(GitHubReleaseApiClient.hasNextReleasePage(multiRelToken, rawCount = 20, perPage = 20, currentPage = 2))
    }

    @Test
    fun `pageとperPageは安全な範囲にクランプされる`() = runTest {
        var requestedUrl = ""
        val client = HttpClient(
            MockEngine { request ->
                requestedUrl = request.url.toString()
                respond(
                    content = "[]",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        )
        client.use {
            val result = GitHubReleaseApiClient(it).fetchReleasesPage(page = 0, perPage = 999)
            assertTrue(result.isSuccess)
            assertTrue(requestedUrl.contains("per_page=30"))
            assertTrue(requestedUrl.contains("page=1"))
            assertEquals(1, result.getOrThrow().page)
        }
    }

    @Test
    fun `HTTP_403や429はGitHubRateLimitExceptionとして返される`() = runTest {
        val client429 = HttpClient(
            MockEngine {
                respond(
                    content = """{"message":"rate limit"}""",
                    status = HttpStatusCode.TooManyRequests,
                )
            }
        )
        client429.use {
            val error = GitHubReleaseApiClient(it).fetchReleasesPage().exceptionOrNull()
            assertTrue(error is GitHubRateLimitException)
            assertTrue(error?.message?.contains("レート制限") == true)
        }

        val client403 = HttpClient(
            MockEngine {
                respond(
                    content = """{"message":"API rate limit exceeded"}""",
                    status = HttpStatusCode.Forbidden,
                    headers = headersOf("X-RateLimit-Remaining", "0"),
                )
            }
        )
        client403.use {
            val error = GitHubReleaseApiClient(it).fetchReleasesPage().exceptionOrNull()
            assertTrue(error is GitHubRateLimitException)
        }
    }

    @Test
    fun `フィルタ後に0件でもAPI側のhasNextPageを保持して次ページ継続できる`() = runTest {
        val client = HttpClient(
            MockEngine {
                respond(
                    content = "[${releaseJson("v1.18.0-rc1", prerelease = true)}]",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/json"),
                        HttpHeaders.Link to listOf(
                            """<https://api.github.com/repos/stm7128/HycoHyco/releases?per_page=1&page=2>; rel="next""""
                        ),
                    ),
                )
            }
        )
        client.use {
            val repo = AppUpdateRepositoryImpl(GitHubReleaseApiClient(it))
            val result = repo.fetchReleasesPage(page = 1, perPage = 1)
            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertTrue(page.releases.isEmpty())
            assertTrue(page.hasNextPage)
            assertEquals(1, page.page)
        }
    }

    @Test
    fun `fetchRecentReleasesは先頭ページのリストを返す互換動作を維持する`() = runTest {
        val client = HttpClient(
            MockEngine {
                respond(
                    content = "[${releaseJson("v1.17.1")}]",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        )
        client.use {
            val result = GitHubReleaseApiClient(it).fetchRecentReleases(limit = 5)
            assertTrue(result.isSuccess)
            assertEquals(listOf("v1.17.1"), result.getOrThrow().map { dto -> dto.tagName })
        }
    }
}
