package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.model.GitHubReleaseAssetDto
import com.github.stm7128.hycohyco.data.model.GitHubReleaseDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `sha256ダイジェストは小文字正規化され未提供や未対応形式はnullになる`() {
        val upperHex = "A".repeat(64)
        val validDto = GitHubReleaseDto(
            tagName = "v1.3.4",
            htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.4",
            assets = listOf(
                GitHubReleaseAssetDto(
                    name = "HycoHyco-v1.3.4.apk",
                    browserDownloadUrl = "https://github.com/stm7128/HycoHyco/releases/download/v1.3.4/HycoHyco-v1.3.4.apk",
                    digest = "sha256:$upperHex",
                )
            ),
        )
        assertEquals(upperHex.lowercase(), GitHubReleaseMapper.toDomainResult(validDto).getOrThrow().apkSha256)

        val missingDto = validDto.copy(
            assets = listOf(validDto.assets.first().copy(digest = null))
        )
        assertNull(GitHubReleaseMapper.toDomainResult(missingDto).getOrThrow().apkSha256)

        assertNull(GitHubReleaseMapper.parseSha256Digest("sha512:${"a".repeat(64)}"))
        assertNull(GitHubReleaseMapper.parseSha256Digest("sha256:abcd"))
        assertNull(GitHubReleaseMapper.parseSha256Digest("sha256:${"g".repeat(64)}"))
    }

    @Test
    fun `GitHubリリースURLは443以外の明示ポートとパストラバーサルを拒否する`() {
        assertTrue(
            GitHubReleaseMapper.isAllowedGitHubReleaseUrl(
                "https://github.com:443/stm7128/HycoHyco/releases/tag/v1.3.4"
            )
        )
        assertTrue(
            GitHubReleaseMapper.isAllowedGitHubReleaseUrl(
                "https://github.com:8443/stm7128/HycoHyco/releases/tag/v1.3.4"
            ).not()
        )
        assertTrue(
            GitHubReleaseMapper.isAllowedGitHubReleaseUrl(
                "https://github.com/stm7128/HycoHyco/releases/../../other/repo/releases/download/v1/x.apk"
            ).not()
        )
        assertTrue(
            GitHubReleaseMapper.isAllowedGitHubReleaseUrl(
                "https://github.com/stm7128/HycoHyco/releases/%2e%2e/%2e%2e/other/repo/releases/download/v1/x.apk"
            ).not()
        )
    }

    @Test
    fun `リリース一覧変換でdraftとprereleaseと不正要素が除外される`() {
        val list = GitHubReleaseMapper.toDomainList(
            listOf(
                GitHubReleaseDto(
                    tagName = "v1.4.0",
                    htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.4.0",
                    publishedAt = "2026-12-20T09:00:00Z",
                    body = """<!-- hyco-update:{"important":false,"features":["更新履歴表示"]} -->""",
                ),
                GitHubReleaseDto(
                    tagName = "v1.4.1-draft",
                    htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.4.1-draft",
                    draft = true,
                ),
                GitHubReleaseDto(
                    tagName = "v1.4.1-rc1",
                    htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.4.1-rc1",
                    prerelease = true,
                ),
                GitHubReleaseDto(
                    tagName = "invalid-tag",
                    htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/invalid-tag",
                ),
                GitHubReleaseDto(
                    tagName = "v1.3.9",
                    htmlUrl = "https://evil.example.com/stm7128/HycoHyco/releases/tag/v1.3.9",
                ),
                GitHubReleaseDto(
                    tagName = "v1.3.8",
                    htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.8",
                    publishedAt = "2026-12-10T09:00:00Z",
                ),
            )
        )
        assertEquals(listOf("v1.4.0", "v1.3.8"), list.map { it.displayVersion })
        assertEquals(listOf("更新履歴表示"), list.first().notes.features)
    }
}
