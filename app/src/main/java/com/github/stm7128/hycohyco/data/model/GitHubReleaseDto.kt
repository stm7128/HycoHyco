package com.github.stm7128.hycohyco.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GitHub Releases API のアセット要素 DTO
 */
@Serializable
data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val digest: String? = null,
)

/**
 * GitHub Releases API (`releases/latest`) レスポンス DTO
 */
@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    @SerialName("html_url")
    val htmlUrl: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at")
    val publishedAt: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList(),
)

/**
 * GitHub Releases 一覧 API のページング応答 DTO
 */
data class GitHubReleasePageDto(
    val releases: List<GitHubReleaseDto>,
    val page: Int,
    val hasNextPage: Boolean,
)
