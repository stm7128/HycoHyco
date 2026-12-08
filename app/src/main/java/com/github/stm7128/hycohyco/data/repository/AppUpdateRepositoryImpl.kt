package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.GitHubReleaseApiClient
import com.github.stm7128.hycohyco.data.model.GitHubReleaseDto
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppUpdatePolicy
import com.github.stm7128.hycohyco.domain.model.ReleaseNotesParser
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import java.net.URI

/**
 * [GitHubReleaseDto] を検証済み [AppReleaseInfo] へ変換する純粋マッパー
 */
internal object GitHubReleaseMapper {

    private const val ALLOWED_HOST = "github.com"
    private const val ALLOWED_RELEASE_PATH_PREFIX = "/stm7128/hycohyco/releases/"

    fun toDomainResult(dto: GitHubReleaseDto): Result<AppReleaseInfo> {
        if (dto.draft || dto.prerelease) {
            return Result.failure(IllegalStateException("安定版以外のリリースはスキップします"))
        }
        val tagName = dto.tagName.trim()
        if (tagName.isBlank() || SemanticVersion.parse(tagName) == null) {
            return Result.failure(IllegalStateException("無効なリリースタグです: $tagName"))
        }
        val htmlUrl = dto.htmlUrl.trim()
        if (!isAllowedGitHubReleaseUrl(htmlUrl)) {
            return Result.failure(IllegalStateException("許可されないリリース URL です"))
        }
        val apkUrl = dto.assets
            .firstOrNull { asset ->
                asset.name.trim().endsWith(".apk", ignoreCase = true) &&
                    isAllowedGitHubReleaseUrl(asset.browserDownloadUrl.trim())
            }
            ?.browserDownloadUrl
            ?.trim()
            ?: htmlUrl

        return Result.success(
            AppReleaseInfo(
                tagName = tagName,
                displayVersion = SemanticVersion.normalizeDisplay(tagName),
                htmlUrl = htmlUrl,
                downloadUrl = apkUrl,
                publishedAtIso = dto.publishedAt.trim(),
                displayDate = AppUpdatePolicy.formatDisplayDate(dto.publishedAt),
                notes = ReleaseNotesParser.parse(dto.body),
            )
        )
    }

    fun isAllowedGitHubReleaseUrl(value: String): Boolean {
        val uri = try {
            URI(value)
        } catch (_: Exception) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(ALLOWED_HOST, ignoreCase = true) &&
            uri.rawUserInfo == null &&
            (uri.path ?: "").startsWith(ALLOWED_RELEASE_PATH_PREFIX, ignoreCase = true)
    }
}

/**
 * [AppUpdateRepository] の GitHub Releases API 実装
 */
class AppUpdateRepositoryImpl(
    private val apiClient: GitHubReleaseApiClient
) : AppUpdateRepository {
    override suspend fun fetchLatestRelease(): Result<AppReleaseInfo> =
        apiClient.fetchLatestRelease().fold(
            onSuccess = { dto -> GitHubReleaseMapper.toDomainResult(dto) },
            onFailure = { error -> Result.failure(error) }
        )
}
