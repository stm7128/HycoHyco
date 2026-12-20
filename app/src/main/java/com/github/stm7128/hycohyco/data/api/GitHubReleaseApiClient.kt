package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.GitHubReleaseDto
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/**
 * GitHub Releases API から最新の安定版リリース情報を取得するクライアント
 */
class GitHubReleaseApiClient(
    private val httpClient: HttpClient
) {
    /**
     * `releases/latest` エンドポイントを取得する
     */
    suspend fun fetchLatestRelease(): Result<GitHubReleaseDto> {
        return try {
            httpClient.prepareGet(LATEST_RELEASE_API_URL) {
                header(HttpHeaders.Accept, GITHUB_ACCEPT_HEADER)
                header(GITHUB_API_VERSION_HEADER, GITHUB_API_VERSION_VALUE)
                header(HttpHeaders.UserAgent, USER_AGENT_VALUE)
            }.execute { response ->
                if (!response.status.isSuccess()) {
                    return@execute Result.failure(IllegalStateException("GitHub API error: HTTP ${response.status.value}"))
                }
                // リリースノートとアセット一覧を含むため、小さい API より広めに取る
                val body = response.bodyAsBoundedText(RELEASE_RESPONSE_MAX_BYTES)
                Result.success(NicoApiConstants.sharedJsonParser.decodeFromString<GitHubReleaseDto>(body))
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
        private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
        private const val GITHUB_API_VERSION_HEADER = "X-GitHub-Api-Version"
        private const val GITHUB_API_VERSION_VALUE = "2022-11-28"
        private const val USER_AGENT_VALUE = "HycoHyco-Android"
        private const val RELEASE_RESPONSE_MAX_BYTES = 2 * 1024 * 1024
    }
}
