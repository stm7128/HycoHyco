package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.GitHubReleaseDto
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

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
        getReleaseJson(LATEST_RELEASE_API_URL).mapCatching { body ->
            NicoApiConstants.sharedJsonParser.decodeFromString<GitHubReleaseDto>(body)
        }

    /**
     * `releases` エンドポイントから直近のリリース一覧を取得する
     */
    suspend fun fetchRecentReleases(limit: Int = DEFAULT_RECENT_RELEASES_LIMIT): Result<List<GitHubReleaseDto>> {
        val perPage = limit.coerceIn(1, MAX_RECENT_RELEASES_LIMIT)
        val url = "$RELEASES_API_URL?per_page=$perPage"
        return getReleaseJson(url).mapCatching { body ->
            NicoApiConstants.sharedJsonParser.decodeFromString<List<GitHubReleaseDto>>(body)
        }
    }

    private suspend fun getReleaseJson(url: String): Result<String> {
        return try {
            httpClient.prepareGet(url) {
                header(HttpHeaders.Accept, GITHUB_ACCEPT_HEADER)
                header(GITHUB_API_VERSION_HEADER, GITHUB_API_VERSION_VALUE)
                header(HttpHeaders.UserAgent, USER_AGENT_VALUE)
            }.execute { response ->
                if (!response.status.isSuccess()) {
                    return@execute Result.failure(IllegalStateException("GitHub API error: HTTP ${response.status.value}"))
                }
                // リリースノートとアセット一覧を含むため、小さい API より広めに取る
                val body = response.bodyAsBoundedText(RELEASE_RESPONSE_MAX_BYTES)
                Result.success(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/stm7128/HycoHyco/releases/latest"
        private const val RELEASES_API_URL =
            "https://api.github.com/repos/stm7128/HycoHyco/releases"
        private const val DEFAULT_RECENT_RELEASES_LIMIT = 10
        private const val MAX_RECENT_RELEASES_LIMIT = 30
        private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
        private const val GITHUB_API_VERSION_HEADER = "X-GitHub-Api-Version"
        private const val GITHUB_API_VERSION_VALUE = "2022-11-28"
        private const val USER_AGENT_VALUE = "HycoHyco-Android"
        private const val RELEASE_RESPONSE_MAX_BYTES = 2 * 1024 * 1024
    }
}
