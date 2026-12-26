package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.data.repository.VideoDetailMapper
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoDetailAndSnapshotMappingTest {

    @Test
    fun `VideoDetailMapperはgenreのisNotSetとkeyがnoneの場合を空文字にする`() {
        fun mapGenre(genre: WatchGenreDto?) = VideoDetailMapper.mapToVideoDetail(
            WatchResponseRootDto(
                data = WatchDataDto(
                    video = WatchVideoDto(id = "sm9", title = "動画"),
                    genre = genre,
                )
            )
        ).genre

        assertEquals("音楽・サウンド", mapGenre(WatchGenreDto(key = "music_sound", label = " 音楽・サウンド ", isNotSet = false)))
        assertEquals("", mapGenre(WatchGenreDto(key = "music_sound", label = "音楽・サウンド", isNotSet = true)))
        assertEquals("", mapGenre(WatchGenreDto(key = "none", label = "未設定", isNotSet = false)))
        assertEquals("", mapGenre(WatchGenreDto(key = "NONE", label = "未設定", isNotSet = false)))
        assertEquals("", mapGenre(null))
    }

    @Test
    fun `SnapshotSearchItemDtoはgenreをトリムしtagsを空白分割して重複除去する`() {
        val item = SnapshotSearchItemDto(
            contentId = "sm9",
            title = "テスト動画",
            userId = 123L,
            genre = "  エンターテイメント  ",
            tags = "  VOCALOID  アニメ\u3000VOCALOID\t音楽\n  アニメ  ",
        ).toDomain()

        assertEquals("エンターテイメント", item.genre)
        assertEquals(listOf("VOCALOID", "アニメ", "音楽"), item.tags)

        val emptyItem = SnapshotSearchItemDto(contentId = "sm10", genre = null, tags = null).toDomain()
        assertEquals("", emptyItem.genre)
        assertEquals(emptyList<String>(), emptyItem.tags)
    }
}
