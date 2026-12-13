package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SemanticVersion]・[AppUpdatePolicy]・[ReleaseNotesParser] の単体テスト
 */
class AppUpdateInfoTest {

    @Test
    fun `SemanticVersionはvプレフィックスやdebugサフィックスを正規化して比較できる`() {
        assertEquals(SemanticVersion(1, 3, 2), SemanticVersion.parse("1.3.2-debug"))
        assertEquals(SemanticVersion(1, 10, 0), SemanticVersion.parse("v1.10.0"))
        assertNull(SemanticVersion.parse("invalid-tag"))

        assertFalse(SemanticVersion.isNewer("1.3.2-debug", "v1.3.2"))
        assertTrue(SemanticVersion.isNewer("1.3.2-debug", "v1.3.3"))
        assertTrue(SemanticVersion.isNewer("1.9.9", "v1.10.0"))
        assertFalse(SemanticVersion.isNewer("1.3.2", "v1.3.1"))
    }

    @Test
    fun `24時間クールダウンと設定間隔およびスキップタグによる通知抑止が正しく判定される`() {
        val now = 1_700_100_000_000L
        assertFalse(AppUpdatePolicy.shouldRunAutoCheck(false, 0L, now))
        assertTrue(AppUpdatePolicy.shouldRunAutoCheck(true, 0L, now))
        assertFalse(AppUpdatePolicy.shouldRunAutoCheck(true, now - 1_000L, now))
        assertTrue(AppUpdatePolicy.shouldRunAutoCheck(true, now - AppUpdatePolicy.AUTO_CHECK_COOLDOWN_MS, now))

        // プリセット間隔・境界判定とストレージ復元フォールバック
        assertEquals(AppUpdateCheckInterval.TWENTY_FOUR_HOURS, AppUpdateCheckInterval.fromStorageName("unknown"))
        assertEquals(AppUpdateCheckInterval.SIX_HOURS, AppUpdateCheckInterval.fromStorageName("6h"))
        assertEquals(AppUpdateCheckInterval.THREE_DAYS, AppUpdateCheckInterval.fromStorageName("3D"))
        assertFalse(
            AppUpdatePolicy.shouldRunAutoCheck(
                autoCheckEnabled = true,
                lastCheckEpochMs = now - (5L * 60L * 60L * 1000L),
                nowEpochMs = now,
                checkIntervalMs = AppUpdateCheckInterval.SIX_HOURS.durationMs,
            )
        )
        assertTrue(
            AppUpdatePolicy.shouldRunAutoCheck(
                autoCheckEnabled = true,
                lastCheckEpochMs = now - AppUpdateCheckInterval.SIX_HOURS.durationMs,
                nowEpochMs = now,
                checkIntervalMs = AppUpdateCheckInterval.SIX_HOURS.durationMs,
            )
        )
        assertFalse(
            AppUpdatePolicy.shouldRunAutoCheck(
                autoCheckEnabled = true,
                lastCheckEpochMs = now - (6L * 24L * 60L * 60L * 1000L),
                nowEpochMs = now,
                checkIntervalMs = AppUpdateCheckInterval.SEVEN_DAYS.durationMs,
            )
        )

        val release = AppReleaseInfo(
            tagName = "v1.3.3",
            displayVersion = "v1.3.3",
            htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.3",
            downloadUrl = "https://github.com/stm7128/HycoHyco/releases/download/v1.3.3/HycoHyco-v1.3.3.apk",
            publishedAtIso = "2026-12-08T12:00:00Z",
            displayDate = "2026/12/08",
            notes = ParsedReleaseNotes(),
        )
        assertTrue(AppUpdatePolicy.shouldShowAutoPrompt("1.3.2", release, ""))
        assertFalse(AppUpdatePolicy.shouldShowAutoPrompt("1.3.2", release, "v1.3.3"))
        assertFalse(AppUpdatePolicy.shouldShowAutoPrompt("1.3.3", release, ""))
    }

    @Test
    fun `HTMLコメント内の非表示JSONが最優先でカテゴリ構造へ抽出される`() {
        val body = """
            ### 通常の Web 表示
            - Web 向けの長い説明文

            <!-- hyco-update:{"important":true,"notice":"セキュリティ強化を含みます","features":["機能A","機能B"],"fixes":["修正A"],"improvements":["改善A"]} -->
        """.trimIndent()

        val parsed = ReleaseNotesParser.parse(body)
        assertTrue(parsed.isStructuredFromJson)
        assertTrue(parsed.important)
        assertEquals("セキュリティ強化を含みます", parsed.notice)
        assertEquals(listOf("機能A", "機能B"), parsed.features)
        assertEquals(listOf("修正A"), parsed.fixes)
        assertEquals(listOf("改善A"), parsed.improvements)
    }

    @Test
    fun `非表示JSONが無いまたは破損している場合はMarkdown本文からフォールバック分類される`() {
        val body = """
            > [!IMPORTANT]
            > **セキュリティ更新のお願い**
            > 上書き更新でデータは引き継がれます。

            ### 🆕 v1.3.1 での変更点
            - **新機能**: 再生キュー操作を追加
            - **バグ修正**: PiP 遷移時の残像を解消しました
            - **安定性向上**: ビルド構成を整理しました

            ## What's Changed
            * internal commit by bot
        """.trimIndent()

        val parsed = ReleaseNotesParser.parse(body + "\n<!-- hyco-update:{broken-json -->")
        assertFalse(parsed.isStructuredFromJson)
        assertTrue(parsed.important)
        assertTrue(parsed.notice.contains("上書き更新"))
        assertEquals(listOf("新機能: 再生キュー操作を追加"), parsed.features)
        assertEquals(listOf("バグ修正: PiP 遷移時の残像を解消しました"), parsed.fixes)
        assertEquals(listOf("安定性向上: ビルド構成を整理しました"), parsed.improvements)
    }
}
