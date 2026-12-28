package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.GitHubReleaseApiClient
import com.github.stm7128.hycohyco.data.api.parseHttpsUrl
import com.github.stm7128.hycohyco.data.model.GitHubReleaseDto
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppReleasePage
import com.github.stm7128.hycohyco.domain.model.AppUpdatePolicy
import com.github.stm7128.hycohyco.domain.model.ReleaseNotesParser
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository

/**
 * [GitHubReleaseDto] を検証済み [AppReleaseInfo] へ変換する純粋マッパー
 */
internal object GitHubReleaseMapper {

    private const val ALLOWED_HOST = "github.com"
    private const val ALLOWED_RELEASE_PATH_PREFIX = "/stm7128/hycohyco/releases/"
    private val SHA256_DIGEST_REGEX = Regex("""^sha256:([0-9a-fA-F]{64})$""")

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
        val apkAsset = dto.assets.firstOrNull { asset ->
            asset.name.trim().endsWith(".apk", ignoreCase = true) &&
                isAllowedGitHubReleaseUrl(asset.browserDownloadUrl.trim())
        }
        val apkUrl = apkAsset?.browserDownloadUrl?.trim() ?: htmlUrl
        val apkSha256 = parseSha256Digest(apkAsset?.digest)

        return Result.success(
            AppReleaseInfo(
                tagName = tagName,
                displayVersion = SemanticVersion.normalizeDisplay(tagName),
                htmlUrl = htmlUrl,
                downloadUrl = apkUrl,
                publishedAtIso = dto.publishedAt.trim(),
                displayDate = AppUpdatePolicy.formatDisplayDate(dto.publishedAt),
                notes = ReleaseNotesParser.parse(dto.body),
                apkSha256 = apkSha256,
            )
        )
    }

    /** `draft` / `prerelease` / 不正タグ・URL の要素を除外し、検証済み安定版一覧へ変換する */
    fun toDomainList(dtos: List<GitHubReleaseDto>): List<AppReleaseInfo> =
        dtos.mapNotNull { dto -> toDomainResult(dto).getOrNull() }

    /** GitHub Releases の `digest`（`sha256:<64hex>`）を小文字 64 桁 16 進数へ正規化する */
    internal fun parseSha256Digest(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        val match = SHA256_DIGEST_REGEX.matchEntire(trimmed) ?: return null
        return match.groupValues[1].lowercase()
    }

    fun isAllowedGitHubReleaseUrl(value: String): Boolean {
        val url = parseHttpsUrl(value) ?: return false
        return url.host.equals(ALLOWED_HOST, ignoreCase = true) &&
            url.port == 443 &&
            url.encodedPath.startsWith(ALLOWED_RELEASE_PATH_PREFIX, ignoreCase = true)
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

    override suspend fun fetchRecentReleases(limit: Int): Result<List<AppReleaseInfo>> =
        apiClient.fetchRecentReleases(limit).map { dtos ->
            GitHubReleaseMapper.toDomainList(dtos)
        }

    override suspend fun fetchReleasesPage(page: Int, perPage: Int): Result<AppReleasePage> =
        apiClient.fetchReleasesPage(page = page, perPage = perPage).map { pageDto ->
            AppReleasePage(
                releases = GitHubReleaseMapper.toDomainList(pageDto.releases),
                page = pageDto.page,
                hasNextPage = pageDto.hasNextPage,
            )
        }
}
