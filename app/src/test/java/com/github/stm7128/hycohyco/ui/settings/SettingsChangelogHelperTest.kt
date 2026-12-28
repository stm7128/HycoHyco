package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.api.GitHubRateLimitException
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.ParsedReleaseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新履歴タイムラインの連結・重複排除・現在バージョン判定・エラー分類の単体テスト
 */
class SettingsChangelogHelperTest {

    private fun release(tag: String): AppReleaseInfo = AppReleaseInfo(
        tagName = tag,
        displayVersion = tag,
        htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/$tag",
        downloadUrl = "https://github.com/stm7128/HycoHyco/releases/download/$tag/app.apk",
        publishedAtIso = "2026-12-20T00:00:00Z",
        displayDate = "2026/12/20",
        notes = ParsedReleaseNotes(),
    )

    @Test
    fun `mergeChangelogReleasesは大文字小文字を無視して重複タグを排除しつつ連結する`() {
        val existing = listOf(release("v1.17.1"), release("v1.17.0"))
        val incoming = listOf(release("V1.17.0"), release("v1.16.0"), release("v1.15.0"))
        val merged = mergeChangelogReleases(existing, incoming)
        assertEquals(listOf("v1.17.1", "v1.17.0", "v1.16.0", "v1.15.0"), merged.map { it.tagName })
    }

    @Test
    fun `mergeChangelogReleasesは新規がすべて重複なら既存リストをそのまま返す`() {
        val existing = listOf(release("v1.17.1"))
        val incoming = listOf(release("v1.17.1"))
        val merged = mergeChangelogReleases(existing, incoming)
        assertEquals(existing, merged)
    }

    @Test
    fun `isCurrentReleaseVersionはdebugサフィックスを除いたSemVer一致を判定する`() {
        assertTrue(isCurrentReleaseVersion("1.17.1-debug", release("v1.17.1")))
        assertFalse(isCurrentReleaseVersion("1.17.0", release("v1.17.1")))
        assertFalse(isCurrentReleaseVersion("unknown", release("v1.17.1")))
    }

    @Test
    fun `resolveChangelogErrorはレート制限文言を識別してフラグを立てる`() {
        val (rateMsg, isRateLimited) = resolveChangelogError(
            IllegalStateException("GitHub API のレート制限に達しました。")
        )
        assertTrue(isRateLimited)
        assertTrue(rateMsg.contains("レート制限"))

        val (otherMsg, otherRateLimited) = resolveChangelogError(IllegalStateException("timeout"))
        assertFalse(otherRateLimited)
        assertEquals("timeout", otherMsg)
    }

    @Test
    fun `resolveChangelogErrorはGitHubRateLimitExceptionを文言に依らず型判定で識別する`() {
        val (msg, isRateLimited) = resolveChangelogError(GitHubRateLimitException("too many requests"))
        assertTrue(isRateLimited)
        assertEquals("too many requests", msg)
    }

    @Test
    fun `連続空ページが上限に達すると自動追従を停止し新規ページ取得でリセットされる`() {
        val page1 = createInitialChangelogSuccessState(emptyList(), pageNumber = 1, hasNextPage = true)
        assertEquals(1, page1.consecutiveEmptyPages)
        assertFalse(page1.autoLoadPausedForEmptyPages)

        val page2 = page1.applyNextChangelogPage(emptyList(), pageNumber = 2, hasNextPage = true)
        assertEquals(2, page2.consecutiveEmptyPages)
        assertFalse(page2.autoLoadPausedForEmptyPages)

        val page3 = page2.applyNextChangelogPage(emptyList(), pageNumber = 3, hasNextPage = true)
        assertEquals(MAX_CONSECUTIVE_EMPTY_CHANGELOG_PAGES, page3.consecutiveEmptyPages)
        assertTrue(page3.autoLoadPausedForEmptyPages)

        val recovered = page3.applyNextChangelogPage(listOf(release("v1.17.1")), pageNumber = 4, hasNextPage = true)
        assertEquals(0, recovered.consecutiveEmptyPages)
        assertFalse(recovered.autoLoadPausedForEmptyPages)
        assertEquals(listOf("v1.17.1"), recovered.releases.map { it.tagName })
    }
}
