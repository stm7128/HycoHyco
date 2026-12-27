package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedTagSettingsTest {

    @Test
    fun `正規化と重複排除と最大50件上限が正しく適用される`() {
        assertNull(WatchedTagSettings.normalizeTag("   "))
        assertNull(WatchedTagSettings.normalizeTag("a".repeat(MAX_WATCHED_TAG_LENGTH + 1)))
        assertEquals("Vocaloid", WatchedTagSettings.normalizeTag("  Vocaloid  "))

        val many = (1..60).map { "Tag$it" }
        val normalized = WatchedTagSettings.normalizeList(listOf("  ", "Vocaloid", "vocaloid", "ゲーム") + many)
        assertEquals(MAX_WATCHED_TAGS, normalized.size)
        assertEquals("Vocaloid", normalized.first())
        assertEquals("ゲーム", normalized[1])
    }

    @Test
    fun `追加と削除とトグルと並び替えが仕様通りに動作する`() {
        val added = WatchedTagSettings.addTag(emptyList(), "  VOCALOID  ")
        assertTrue(added is WatchedTagMutationResult.Added)
        assertEquals(listOf("VOCALOID"), (added as WatchedTagMutationResult.Added).tags)

        val dup = WatchedTagSettings.addTag(added.tags, "vocaloid")
        assertTrue(dup is WatchedTagMutationResult.AlreadyExists)

        val full = (1..MAX_WATCHED_TAGS).map { "T$it" }
        val over = WatchedTagSettings.addTag(full, "Overflow")
        assertTrue(over is WatchedTagMutationResult.LimitExceeded)

        val toggledOff = WatchedTagSettings.toggleTag(added.tags, "vocaloid")
        assertTrue(toggledOff is WatchedTagMutationResult.Removed)
        assertTrue((toggledOff as WatchedTagMutationResult.Removed).tags.isEmpty())

        assertTrue(WatchedTagSettings.containsTag(listOf("音楽"), " 音楽 "))
        assertFalse(WatchedTagSettings.containsTag(listOf("音楽"), "ゲーム"))

        val moved = WatchedTagSettings.moveTag(listOf("A", "B", "C"), 2, 0)
        assertEquals(listOf("C", "A", "B"), moved)
        assertEquals(listOf("A", "B", "C"), WatchedTagSettings.moveTag(listOf("A", "B", "C"), -1, 2))
    }

    @Test
    fun `並び替えオプションがSearchSortへ正しく対応する`() {
        assertEquals(SearchSort.START_TIME_DESC, TagWatchSortOption.NEWEST.searchSort)
        assertEquals(SearchSort.VIEW_COUNT, TagWatchSortOption.MOST_VIEWED.searchSort)
        assertEquals(SearchSort.COMMENT_COUNT, TagWatchSortOption.MOST_COMMENTED.searchSort)
        assertEquals(SearchSort.LIKE_COUNT, TagWatchSortOption.MOST_LIKED.searchSort)
        assertEquals(TagWatchSortOption.NEWEST, TagWatchSortOption.fromName("UNKNOWN"))
    }
}
