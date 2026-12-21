package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「クラッシュ診断」の設定検索ヒットおよび両テーマ到達性の単体テスト。
 */
class SettingsCrashDiagnosticsSearchTest {

    @Test
    fun `クラッシュ診断と別名が両テーマでアプリ情報配下にヒットする`() {
        val matcher = SettingsSearchMatcher()
        val queries = listOf("クラッシュ診断", "クラッシュ", "例外", "スタックトレース", "強制終了")
        for (theme in listOf(AppThemeMode.HYPER_OS, AppThemeMode.MATERIAL_YOU)) {
            val context = SettingsAvailabilityContext(
                themeMode = theme,
                darkThemeConfig = DarkThemeConfig.DARK,
                sdkInt = 34,
                isLoggedIn = false,
                isWatchHistorySyncReady = false,
                isAutoUpdateCheckEnabled = false,
            )
            for (query in queries) {
                val results = matcher.search(query, context)
                assertTrue(
                    "theme=$theme query=$query でヒットしない",
                    results.any {
                        it.target == SettingsSearchTarget.Item(SettingId.APP_INFO_CRASH_DIAGNOSTICS) &&
                            it.categoryTitle == SettingsCategoryId.APP_INFO.title
                    },
                )
            }
            val executable = resolveExecutableTarget(
                SettingsSearchTarget.Item(SettingId.APP_INFO_CRASH_DIAGNOSTICS),
                context,
            )
            assertEquals(SettingsSearchTarget.Item(SettingId.APP_INFO_CRASH_DIAGNOSTICS), executable)
        }
    }
}
