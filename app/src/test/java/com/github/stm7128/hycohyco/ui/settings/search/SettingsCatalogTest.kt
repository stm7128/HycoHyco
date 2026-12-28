package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SettingsCatalog] の整合性・一意性・所属・表示順テスト。
 */
class SettingsCatalogTest {

    @Test
    fun allSettingIdsAreUniqueAndCoverEveryEnumValue() {
        val ids = SettingsCatalog.entries.map { it.id }
        assertEquals(62, ids.size)
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(SettingId.entries.toSet(), ids.toSet())
    }

    @Test
    fun allCategoriesAreNonEmptyAndMatchDisplayOrder() {
        val byCategory = SettingsCatalog.entries.groupBy { it.categoryId }
        assertEquals(SettingsCategoryId.entries.toSet(), byCategory.keys)
        for (category in SettingsCategoryId.entries) {
            assertTrue("カテゴリが空: $category", byCategory[category].orEmpty().isNotEmpty())
        }

        // entries 全体の並びがカテゴリ順と単調一致していることを確認する
        val categoryOrdinals = SettingsCatalog.entries.map { it.categoryId.ordinal }
        assertEquals(categoryOrdinals.sorted(), categoryOrdinals)
        val orderIndices = SettingsCatalog.entries.map { it.orderIndex }
        assertEquals(SettingsCatalog.entries.indices.toList(), orderIndices)
    }

    @Test
    fun titlesAreNonBlankAndCatalogHasNoDuplicateSearchResults() {
        for (entry in SettingsCatalog.entries) {
            assertFalse(entry.title.isBlank())
            assertFalse(entry.categoryTitle.isBlank())
        }

        val matcher = SettingsSearchMatcher()
        val loggedInContext = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = true,
            isWatchHistorySyncReady = true,
            isAutoUpdateCheckEnabled = true,
        )
        val results = matcher.search("設定", loggedInContext)
        val keys = results.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun conditionalItemsResolveToReachableTargets() {
        val hyperOsContext = SettingsAvailabilityContext(
            themeMode = AppThemeMode.HYPER_OS,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )
        for (entry in SettingsCatalog.entries) {
            val resolved = resolveSettingsAvailability(entry, hyperOsContext)
            if (resolved.collapseKey == null) {
                val executable = resolveExecutableTarget(resolved.target, hyperOsContext)
                assertEquals("到達不能な転送先: ${entry.id}", resolved.target, executable)
            } else {
                assertTrue(resolved.target is SettingsSearchTarget.Category)
            }
        }
    }

    @Test
    fun changelogAndGitHubRepositoryEntriesAreSearchable() {
        val matcher = SettingsSearchMatcher()
        val context = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )

        val changelogTargets = matcher.search("更新履歴", context).map { it.target }
        assertTrue(changelogTargets.contains(SettingsSearchTarget.Item(SettingId.UPDATE_CHANGELOG)))

        val repoTargets = matcher.search("リポジトリ", context).map { it.target }
        assertTrue(repoTargets.contains(SettingsSearchTarget.Item(SettingId.SUPPORT_GITHUB_REPOSITORY)))
    }

    @Test
    fun danmakuLimitAndFixedCommentEntriesAreSearchable() {
        val matcher = SettingsSearchMatcher()
        val context = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )

        val maxVisibleTargets = matcher.search("同時表示", context).map { it.target }
        assertTrue(maxVisibleTargets.contains(SettingsSearchTarget.Item(SettingId.DANMAKU_MAX_VISIBLE_COMMENTS)))

        val fixedTargets = matcher.search("固定コメント", context).map { it.target }
        assertTrue(fixedTargets.contains(SettingsSearchTarget.Item(SettingId.DANMAKU_SHOW_FIXED_COMMENTS)))
    }

    @Test
    fun danmakuPreviewEntryIsSearchable() {
        val matcher = SettingsSearchMatcher()
        val context = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )

        val previewTargets = matcher.search("プレビュー", context).map { it.target }
        assertTrue(previewTargets.contains(SettingsSearchTarget.Item(SettingId.DANMAKU_PREVIEW)))

        val caTargets = matcher.search("CA", context).map { it.target }
        assertTrue(caTargets.contains(SettingsSearchTarget.Item(SettingId.DANMAKU_PREVIEW)))

        assertEquals(SettingsCategoryId.DANMAKU, SettingsCatalog.entryOf(SettingId.DANMAKU_PREVIEW).categoryId)
    }

    @Test
    fun danmakuFontEntryIsRegisteredAndSearchable() {
        val matcher = SettingsSearchMatcher()
        val context = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )

        val fontEntry = SettingsCatalog.entryOf(SettingId.DANMAKU_FONT)
        assertEquals(SettingsCategoryId.DANMAKU, fontEntry.categoryId)
        assertEquals("コメントフォント", fontEntry.title)
        listOf("フォント", "Noto", "明朝", "CA", "職人コメント", "互換性").forEach { query ->
            val targets = matcher.search(query, context).map { it.target }
            assertTrue("キーワード「$query」で DANMAKU_FONT がヒットすること", targets.contains(SettingsSearchTarget.Item(SettingId.DANMAKU_FONT)))
        }
    }

    @Test
    fun playbackStatsEntryIsRegisteredAndSearchable() {
        val matcher = SettingsSearchMatcher()
        val context = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )

        val statsEntry = SettingsCatalog.entryOf(SettingId.PLAYBACK_STATS)
        assertEquals(SettingsCategoryId.ACCOUNT, statsEntry.categoryId)
        assertEquals("視聴統計・振り返り", statsEntry.title)
        val targets = matcher.search("統計", context).map { it.target }
        assertTrue(targets.contains(SettingsSearchTarget.Item(SettingId.PLAYBACK_STATS)))
    }

    @Test
    fun autoBackupEntriesAreRegisteredAndSearchable() {
        val matcher = SettingsSearchMatcher()
        val context = SettingsAvailabilityContext(
            themeMode = AppThemeMode.MATERIAL_YOU,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = false,
            isWatchHistorySyncReady = false,
            isAutoUpdateCheckEnabled = false,
        )
        listOf(
            SettingId.BACKUP_AUTO_FOLDER,
            SettingId.BACKUP_AUTO_INTERVAL,
            SettingId.BACKUP_AUTO_GENERATIONS,
            SettingId.BACKUP_AUTO_RUN_NOW,
        ).forEach { id ->
            assertEquals(SettingsCategoryId.BACKUP, SettingsCatalog.entryOf(id).categoryId)
        }
        val targets = matcher.search("自動バックアップ", context).map { it.target }
        assertTrue(targets.contains(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_FOLDER)))
        assertTrue(targets.contains(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_INTERVAL)))
        assertTrue(targets.contains(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_GENERATIONS)))
        assertTrue(targets.contains(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_RUN_NOW)))
    }
}
