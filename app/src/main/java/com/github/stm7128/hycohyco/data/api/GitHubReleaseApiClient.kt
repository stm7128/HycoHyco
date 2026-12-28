package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.GitHubReleaseDto
import com.github.stm7128.hycohyco.data.model.GitHubReleasePageDto
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * GitHub API のレート制限（HTTP 403 / 429）を表す例外
 */
class GitHubRateLimitException(message: String) : IllegalStateException(message)

/**
 * GitHub Releases API から最新の安定版リリース情報および更新履歴一覧を取得するクライアント
 */
class GitHubReleaseApiClient(
    private val httpClient: HttpClient
) {
    /**
     * `releases/latest` エンドポイントを取得する
     */
    suspend fun fetchLatestRelease(): Result<GitHubReleaseDto> =
        getReleaseResponse(LATEST_RELEASE_API_URL).mapCatching { response ->
            NicoApiConstants.sharedJsonParser.decodeFromString<GitHubReleaseDto>(response.body)
        }

    /**
     * `releases` エンドポイントから指定ページのリリース一覧を取得する
     */
    suspend fun fetchReleasesPage(
        page: Int = 1,
        perPage: Int = DEFAULT_PAGE_SIZE,
    ): Result<GitHubReleasePageDto> {
        val safePage = page.coerceAtLeast(1)
        val safePerPage = perPage.coerceIn(1, MAX_RECENT_RELEASES_LIMIT)
        val url = "$RELEASES_API_URL?per_page=$safePerPage&page=$safePage"
        return getReleaseResponse(url).mapCatching { response ->
            val rawDtos = NicoApiConstants.sharedJsonParser.decodeFromString<List<GitHubReleaseDto>>(response.body)
            GitHubReleasePageDto(
                releases = rawDtos,
                page = safePage,
                hasNextPage = hasNextReleasePage(
                    linkHeader = response.linkHeader,
                    rawCount = rawDtos.size,
                    perPage = safePerPage,
                ),
            )
        }
    }

    /**
     * `releases` エンドポイントから直近のリリース一覧を取得する
     */
    suspend fun fetchRecentReleases(limit: Int = DEFAULT_RECENT_RELEASES_LIMIT): Result<List<GitHubReleaseDto>> =
        fetchReleasesPage(page = 1, perPage = limit).map { it.releases }

    private suspend fun getReleaseResponse(url: String): Result<ReleaseHttpResponse> {
        return try {
            httpClient.prepareGet(url) {
                header(HttpHeaders.Accept, GITHUB_ACCEPT_HEADER)
                header(GITHUB_API_VERSION_HEADER, GITHUB_API_VERSION_VALUE)
                header(HttpHeaders.UserAgent, USER_AGENT_VALUE)
            }.execute { response ->
                val statusCode = response.status.value
                if (!response.status.isSuccess()) {
                    val remaining = response.headers[RATE_LIMIT_REMAINING_HEADER]
                    return@execute if (statusCode == HTTP_TOO_MANY_REQUESTS || statusCode == HTTP_FORBIDDEN) {
                        val message = if (remaining == "0" || statusCode == HTTP_TOO_MANY_REQUESTS) {
                            RATE_LIMIT_ERROR_MESSAGE
                        } else {
                            FORBIDDEN_ERROR_MESSAGE
                        }
                        Result.failure(GitHubRateLimitException(message))
                    } else {
                        Result.failure(IllegalStateException("GitHub API error: HTTP $statusCode"))
                    }
                }
                // リリースノートとアセット一覧を含むため、小さい API より広めに取る
                val body = response.bodyAsBoundedText(RELEASE_RESPONSE_MAX_BYTES)
                Result.success(
                    ReleaseHttpResponse(
                        body = body,
                        linkHeader = response.headers[HttpHeaders.Link],
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class ReleaseHttpResponse(
        val body: String,
        val linkHeader: String?,
    )

    companion object {
        private const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/stm7128/HycoHyco/releases/latest"
        private const val RELEASES_API_URL =
            "https://api.github.com/repos/stm7128/HycoHyco/releases"
        const val DEFAULT_PAGE_SIZE = 20
        private const val DEFAULT_RECENT_RELEASES_LIMIT = 10
        private const val MAX_RECENT_RELEASES_LIMIT = 30
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val RATE_LIMIT_REMAINING_HEADER = "X-RateLimit-Remaining"
        const val RATE_LIMIT_ERROR_MESSAGE =
            "GitHub API のレート制限に達しました。時間をおいて再試行するか、GitHub Releases ページで確認してください。"
        const val FORBIDDEN_ERROR_MESSAGE =
            "GitHub API へのアクセスが制限されています（レート制限または一時的な制限の可能性があります）。時間をおいて再試行するか、GitHub Releases ページで確認してください。"
        private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
        private const val GITHUB_API_VERSION_HEADER = "X-GitHub-Api-Version"
        private const val GITHUB_API_VERSION_VALUE = "2022-11-28"
        private const val USER_AGENT_VALUE = "HycoHyco-Android"
        private const val RELEASE_RESPONSE_MAX_BYTES = 2 * 1024 * 1024
        private val LINK_NEXT_REGEX = Regex("""<[^>]+>\s*;\s*[^,]*rel\s*=\s*"?next"?""", RegexOption.IGNORE_CASE)

        /** `Link` ヘッダの `rel="next"` で次ページ有無を判定し、欠落時は件数でフォールバックする */
        internal fun hasNextReleasePage(
            linkHeader: String?,
            rawCount: Int,
            perPage: Int,
        ): Boolean {
            if (linkHeader.isNullOrBlank()) return rawCount >= perPage
            return LINK_NEXT_REGEX.containsMatchIn(linkHeader)
        }
    }
}
