package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SettingsSearchMatcher] の正規化・AND検索・関連度順・境界入力テスト。
 */
class SettingsSearchMatcherTest {

    private val matcher = SettingsSearchMatcher()
    private val defaultContext = SettingsAvailabilityContext(
        themeMode = AppThemeMode.HYPER_OS,
        darkThemeConfig = DarkThemeConfig.DARK,
        sdkInt = 34,
        isLoggedIn = true,
        isWatchHistorySyncReady = true,
        isAutoUpdateCheckEnabled = true,
    )

    @Test
    fun normalizationHandlesNfkcCaseKanaAndAlnumHyphensWithoutStrippingLongVowel() {
        assertEquals("pip", normalizeSettingsSearchText("ＰｉＰ"))
        assertEquals("wifi 画質", normalizeSettingsSearchText("Ｗｉ－Ｆｉ　画質"))
        assertEquals("wifi", normalizeSettingsSearchText("Wi‑Fi"))
        assertEquals("しょーと", normalizeSettingsSearchText("ショート"))
        assertEquals("ゆーざー", normalizeSettingsSearchText("ユーザー"))
    }

    @Test
    fun findsExpectedEntriesForPlanExamples() {
        assertTrue(matcher.search("ＰｉＰ", defaultContext).any { it.sourceId == SettingId.AUTO_ENTER_PIP })
        assertTrue(matcher.search("ぴくちゃー", defaultContext).any { it.sourceId == SettingId.AUTO_ENTER_PIP })
        assertTrue(matcher.search("小窓", defaultContext).any { it.sourceId == SettingId.AUTO_ENTER_PIP })
        assertTrue(matcher.search("インストーラー", defaultContext).any { it.sourceId == SettingId.UPDATE_INSTALL_METHOD })
        assertTrue(matcher.search("Shizuku", defaultContext).any { it.sourceId == SettingId.UPDATE_INSTALL_METHOD })
        assertTrue(matcher.search("１８４", defaultContext).any { it.sourceId == SettingId.NG_HIDE_184 })
        assertTrue(matcher.search("不具合", defaultContext).any { it.sourceId == SettingId.SUPPORT_BUG_REPORT })
        assertTrue(matcher.search("NG ユーザー", defaultContext).firstOrNull()?.sourceId == SettingId.NG_USER_IDS)
        assertTrue(matcher.search("並べ替え", defaultContext).any { it.sourceId == SettingId.HOME_TAB_LAYOUT })
        assertTrue(matcher.search("非表示", defaultContext).any { it.sourceId == SettingId.HOME_TAB_LAYOUT })
        assertTrue(matcher.search("ホームタブ", defaultContext).any { it.sourceId == SettingId.HOME_TAB_LAYOUT })
        assertEquals(SettingId.HOME_TAB_LAYOUT, matcher.search("ホームのタブを編集", defaultContext).firstOrNull()?.sourceId)
        assertEquals(SettingId.SUPPORT_OPERATION_GUIDE, matcher.search("操作ガイド", defaultContext).firstOrNull()?.sourceId)
        assertTrue(matcher.search("使い方", defaultContext).any { it.sourceId == SettingId.SUPPORT_OPERATION_GUIDE })
        assertTrue(matcher.search("チュートリアル", defaultContext).any { it.sourceId == SettingId.SUPPORT_OPERATION_GUIDE })
        assertTrue(matcher.search("初めて", defaultContext).any { it.sourceId == SettingId.SUPPORT_OPERATION_GUIDE })
        assertTrue(matcher.search("操作方法", defaultContext).any { it.sourceId == SettingId.SUPPORT_OPERATION_GUIDE })
        assertTrue(matcher.search("密度", defaultContext).any { it.sourceId == SettingId.DANMAKU_MAX_VISIBLE_COMMENTS })
        assertTrue(matcher.search("重い", defaultContext).any { it.sourceId == SettingId.DANMAKU_MAX_VISIBLE_COMMENTS })
        assertTrue(matcher.search("ue", defaultContext).any { it.sourceId == SettingId.DANMAKU_SHOW_FIXED_COMMENTS })
        assertTrue(matcher.search("shita", defaultContext).any { it.sourceId == SettingId.DANMAKU_SHOW_FIXED_COMMENTS })
        assertTrue(matcher.search("CA", defaultContext).any { it.sourceId == SettingId.DANMAKU_PREVIEW })
        assertTrue(matcher.search("コメントアート", defaultContext).any { it.sourceId == SettingId.DANMAKU_PREVIEW })
        assertTrue(matcher.search("プレビュー", defaultContext).any { it.sourceId == SettingId.DANMAKU_PREVIEW })
        assertTrue(matcher.search("表示テスト", defaultContext).any { it.sourceId == SettingId.DANMAKU_PREVIEW })
        assertTrue(matcher.search("弾幕テスト", defaultContext).any { it.sourceId == SettingId.DANMAKU_PREVIEW })
        assertTrue(matcher.search("統計", defaultContext).any { it.sourceId == SettingId.PLAYBACK_STATS })
        assertTrue(matcher.search("ランキング", defaultContext).any { it.sourceId == SettingId.PLAYBACK_STATS })
        assertTrue(matcher.search("振り返り", defaultContext).any { it.sourceId == SettingId.PLAYBACK_STATS })
        assertTrue(matcher.search("視聴時間", defaultContext).any { it.sourceId == SettingId.PLAYBACK_STATS })
        assertTrue(matcher.search("ジャンル", defaultContext).any { it.sourceId == SettingId.PLAYBACK_STATS })
        assertTrue(matcher.search("タグ", defaultContext).any { it.sourceId == SettingId.PLAYBACK_STATS })
        assertTrue(matcher.search("時間帯", defaultContext).any { it.sourceId == SettingId.PLAYBACK_STATS })
    }

    @Test
    fun multiWordAndSeparatesWifiQualityFromWifiSync() {
        val qualityResults = matcher.search("Ｗｉ－Ｆｉ　画質", defaultContext)
        assertEquals(listOf(SettingId.DEFAULT_QUALITY_WIFI), qualityResults.map { it.sourceId })

        val syncResults = matcher.search("同期 wifi", defaultContext)
        assertEquals(listOf(SettingId.WATCH_HISTORY_SYNC_WIFI_ONLY), syncResults.map { it.sourceId })
    }

    @Test
    fun blankWhitespaceRegexSymbolsAndUnknownQueryAreHandledSafely() {
        assertTrue(matcher.search("", defaultContext).isEmpty())
        assertTrue(matcher.search("   \u3000\t  ", defaultContext).isEmpty())
        assertTrue(matcher.search("存在しない設定ワードXYZ", defaultContext).isEmpty())
        // 正規表現メタ文字をそのまま渡しても例外を出さない
        assertTrue(matcher.search(".*+?()[]{}", defaultContext).isEmpty())
        assertFalse(matcher.search("NG", defaultContext).isEmpty())
    }

    @Test
    fun ranksExactMatchAheadOfContainsAndCategoryMatchWithDisplayOrderTieBreaker() {
        val ngResults = matcher.search("NG ワード", defaultContext)
        assertEquals(SettingId.NG_WORDS, ngResults.first().sourceId)

        // 別名完全一致や項目名一致がカテゴリ名一致のみより上位に来ること
        val updateResults = matcher.search("アップデート", defaultContext)
        assertTrue(updateResults.size >= 4)
        // 同点時は通常表示順になる
        val sameRank = updateResults.filter { it.rank == updateResults.first().rank }
        assertEquals(sameRank.map { it.orderIndex }.sorted(), sameRank.map { it.orderIndex })
    }

    @Test
    fun doesNotConcatenateAcrossFieldsOrTokens() {
        // タイトルと別名をまたいだ結合文字列ではヒットしない
        val results = matcher.search("デザインMiuix", defaultContext)
        assertTrue(results.isEmpty())
    }
}
