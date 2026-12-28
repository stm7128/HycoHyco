package com.github.stm7128.hycohyco.ui.settings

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
}
