package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SettingsGroupId] 構成と [resolveSettingsGroup] の網羅検証テスト
 */
class SettingsGroupMappingTest {

    @Test
    fun `6グループでACCOUNT以外の全13カテゴリを重複なく網羅する`() {
        val grouped = SettingsGroupId.entries.flatMap { it.categories }
        assertEquals(grouped.size, grouped.toSet().size)
        val expected = SettingsCategoryId.entries.filter { it != SettingsCategoryId.ACCOUNT }.toSet()
        assertEquals(expected, grouped.toSet())
        assertNull(resolveSettingsGroupOfCategory(SettingsCategoryId.ACCOUNT))
    }

    @Test
    fun `全SettingIdがトップ画面または6グループのいずれかへ確実に解決される`() {
        val topLevelIds = setOf(SettingId.ACCOUNT_CARD, SettingId.PLAYBACK_STATS)
        for (id in SettingId.entries) {
            val resolved = resolveSettingsGroup(SettingsSearchTarget.Item(id))
            if (id in topLevelIds) {
                assertNull("トップ常設項目はnullであるべき: $id", resolved)
            } else {
                assertNotNull("サブグループへ解決されるべき: $id", resolved)
            }
        }
    }

    @Test
    fun `主要カテゴリのグループ振り分けが計画通りである`() {
        assertEquals(SettingsGroupId.APPEARANCE_HOME, resolveSettingsGroup(SettingsSearchTarget.Item(SettingId.THEME_MODE)))
        assertEquals(SettingsGroupId.PLAYBACK_QUALITY, resolveSettingsGroup(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI)))
        assertEquals(SettingsGroupId.COMMENTS_DANMAKU, resolveSettingsGroup(SettingsSearchTarget.Item(SettingId.DANMAKU_FONT)))
        assertEquals(SettingsGroupId.DATA_SYNC_SHARE, resolveSettingsGroup(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_FOLDER)))
        assertEquals(SettingsGroupId.UPDATES, resolveSettingsGroup(SettingsSearchTarget.Item(SettingId.UPDATE_CHANGELOG)))
        assertEquals(SettingsGroupId.ABOUT, resolveSettingsGroup(SettingsSearchTarget.Item(SettingId.SUPPORT_BUG_REPORT)))
        assertTrue(SettingsGroupId.entries.size == 6)
    }
}
