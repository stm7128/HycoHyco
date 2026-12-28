package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AutoBackupSettings] および世代ローテーション判定 [selectFilesToPrune] の単体テスト
 */
class AutoBackupSettingsTest {

    @Test
    fun `間隔プリセットはstorageNameと時間数を正しく変換し未知値はOFFへフォールバックする`() {
        assertEquals(AutoBackupInterval.OFF, AutoBackupInterval.fromStorageName(null))
        assertEquals(AutoBackupInterval.OFF, AutoBackupInterval.fromStorageName("unknown"))
        assertNull(AutoBackupInterval.OFF.intervalHours)
        assertEquals(24L, AutoBackupInterval.DAILY.intervalHours)
        assertEquals(72L, AutoBackupInterval.EVERY_3_DAYS.intervalHours)
        assertEquals(168L, AutoBackupInterval.WEEKLY.intervalHours)
        assertEquals(AutoBackupInterval.EVERY_3_DAYS, AutoBackupInterval.fromStorageName("every_3_days"))
    }

    @Test
    fun `isConfiguredAndEnabledは有効フラグとOFF以外と非空URIの全てが揃ったときのみtrueを返す`() {
        val base = AutoBackupSettings(
            enabled = true,
            interval = AutoBackupInterval.DAILY,
            treeUri = "content://example/tree/1",
        )
        assertTrue(base.isConfiguredAndEnabled)
        assertFalse(base.copy(enabled = false).isConfiguredAndEnabled)
        assertFalse(base.copy(interval = AutoBackupInterval.OFF).isConfiguredAndEnabled)
        assertFalse(base.copy(treeUri = "").isConfiguredAndEnabled)
    }

    @Test
    fun `selectFilesToPruneは自動バックアップ命名規則一致ファイルのみを対象に超過分を返す`() {
        val entries = listOf(
            AutoBackupFileEntry("manual-1", "hycohyco_backup_20260101_000000.json", 10L),
            AutoBackupFileEntry("other-1", "notes.json", 20L),
            AutoBackupFileEntry("empty-stamp", "hycohyco_auto_backup_.json", 30L),
            AutoBackupFileEntry("a1", "hycohyco_auto_backup_20261201_000000.json", 100L),
            AutoBackupFileEntry("a2", "hycohyco_auto_backup_20261202_000000.json", 200L),
            AutoBackupFileEntry("a3", "hycohyco_auto_backup_20261203_000000.json", 300L),
            AutoBackupFileEntry("a4", "hycohyco_auto_backup_20261204_000000.json", 400L),
        )
        val toPrune = selectFilesToPrune(entries, maxGenerations = 2)
        assertEquals(listOf("a2", "a1"), toPrune.map { it.documentId })
    }

    @Test
    fun `更新日時が同じ場合はファイル名降順で新しいものを残す`() {
        val entries = listOf(
            AutoBackupFileEntry("a1", "hycohyco_auto_backup_20261201_010000.json", 500L),
            AutoBackupFileEntry("a2", "hycohyco_auto_backup_20261201_020000.json", 500L),
            AutoBackupFileEntry("a3", "hycohyco_auto_backup_20261201_030000.json", 500L),
        )
        val toPrune = selectFilesToPrune(entries, maxGenerations = 1)
        assertEquals(listOf("a2", "a1"), toPrune.map { it.documentId })
    }

    @Test
    fun `保持世代数以内なら削除対象は空になる`() {
        val entries = listOf(
            AutoBackupFileEntry("a1", "hycohyco_auto_backup_20261201_000000.json", 100L),
            AutoBackupFileEntry("a2", "hycohyco_auto_backup_20261202_000000.json", 200L),
        )
        assertTrue(selectFilesToPrune(entries, maxGenerations = 3).isEmpty())
    }
}
