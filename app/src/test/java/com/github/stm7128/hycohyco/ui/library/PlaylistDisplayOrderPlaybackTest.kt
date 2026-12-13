package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.applySort
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistDisplayOrderPlaybackTest {

    @Test
    fun `表示順連続再生は選択したソート順と一致し保存済み手動順を破壊しない`() {
        val persistedManualOrder = listOf(
            PlaylistVideoItem(
                playlistId = "pl1",
                videoId = "sm1",
                title = "B動画",
                thumbnailUrl = "",
                durationMs = 180_000L,
                orderIndex = 0,
                addedAt = 100L,
                viewCounter = 500,
            ),
            PlaylistVideoItem(
                playlistId = "pl1",
                videoId = "sm2",
                title = "A動画",
                thumbnailUrl = "",
                durationMs = 60_000L,
                orderIndex = 1,
                addedAt = 300L,
                viewCounter = 3_000,
            ),
            PlaylistVideoItem(
                playlistId = "pl1",
                videoId = "sm3",
                title = "C動画",
                thumbnailUrl = "",
                durationMs = 300_000L,
                orderIndex = 2,
                addedAt = 200L,
                viewCounter = 1_200,
            ),
        )

        val byViewCount = resolveDisplayedPlaylistVideoIds(persistedManualOrder, VideoSortOrder.VIEW_COUNT_DESC)
        assertEquals(listOf("sm2", "sm3", "sm1"), byViewCount)

        val byDuration = resolveDisplayedPlaylistVideoIds(persistedManualOrder, VideoSortOrder.DURATION_DESC)
        assertEquals(listOf("sm3", "sm1", "sm2"), byDuration)

        val byTitleAsc = resolveDisplayedPlaylistVideoIds(persistedManualOrder, VideoSortOrder.TITLE_ASC)
        assertEquals(listOf("sm2", "sm1", "sm3"), byTitleAsc)

        // 個別タップ時の表示インデックスがソート後一覧の対象動画と一致することを確認
        val tappedDisplayIndex = 1
        assertEquals("sm3", byViewCount[tappedDisplayIndex])

        // 既定(ADDED_AT_DESC)は登録順維持、ADDED_AT_ASC は逆順となり、元の手動 orderIndex はそのまま保持される
        assertEquals(listOf(0, 1, 2), persistedManualOrder.map { it.orderIndex })
        assertEquals(listOf("sm1", "sm2", "sm3"), persistedManualOrder.map { it.toVideoSummary() }.applySort(VideoSortOrder.ADDED_AT_DESC).map { it.contentId })
        assertEquals(listOf("sm3", "sm2", "sm1"), resolveDisplayedPlaylistVideoIds(persistedManualOrder, VideoSortOrder.ADDED_AT_ASC))
    }
}
