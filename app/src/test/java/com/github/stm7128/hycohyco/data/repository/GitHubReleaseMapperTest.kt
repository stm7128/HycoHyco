package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.model.GitHubReleaseAssetDto
import com.github.stm7128.hycohyco.data.model.GitHubReleaseDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [GitHubReleaseMapper] の安定版フィルタ・許可 URL 検証・APK アセット優先解決の単体テスト
 */
class GitHubReleaseMapperTest {

    @Test
    fun `許可ドメイン内のAPKアセットがあればdownloadUrlとして優先採用する`() {
        val dto = GitHubReleaseDto(
            tagName = "v1.3.3",
            htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.3",
            body = """<!-- hyco-update:{"important":false,"features":["新機能1"]} -->""",
            publishedAt = "2026-12-08T17:30:00Z",
            assets = listOf(
                GitHubReleaseAssetDto(
                    name = "HycoHyco-v1.3.3.apk",
                    browserDownloadUrl = "https://github.com/stm7128/HycoHyco/releases/download/v1.3.3/HycoHyco-v1.3.3.apk",
                )
            ),
        )
        val result = GitHubReleaseMapper.toDomainResult(dto)
        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertEquals("v1.3.3", info.displayVersion)
        assertEquals("2026/12/08", info.displayDate)
        assertEquals(
            "https://github.com/stm7128/HycoHyco/releases/download/v1.3.3/HycoHyco-v1.3.3.apk",
            info.downloadUrl
        )
        assertEquals(listOf("新機能1"), info.notes.features)
    }

    @Test
    fun `draftやprereleaseおよび不正ドメインURLは拒否される`() {
        val draft = GitHubReleaseDto(
            tagName = "v1.3.3",
            htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.3",
            draft = true,
        )
        assertTrue(GitHubReleaseMapper.toDomainResult(draft).isFailure)

        val evilHtml = GitHubReleaseDto(
            tagName = "v1.3.3",
            htmlUrl = "https://evil.example.com/stm7128/HycoHyco/releases/tag/v1.3.3",
        )
        assertTrue(GitHubReleaseMapper.toDomainResult(evilHtml).isFailure)

        val evilAssetFallsBackToHtml = GitHubReleaseDto(
            tagName = "v1.3.3",
            htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.3",
            assets = listOf(
                GitHubReleaseAssetDto(
                    name = "malware.apk",
                    browserDownloadUrl = "https://evil.example.com/malware.apk",
                )
            ),
        )
        val fallback = GitHubReleaseMapper.toDomainResult(evilAssetFallsBackToHtml)
        assertTrue(fallback.isSuccess)
        assertEquals(
            "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.3",
            fallback.getOrThrow().downloadUrl
        )
    }
}
