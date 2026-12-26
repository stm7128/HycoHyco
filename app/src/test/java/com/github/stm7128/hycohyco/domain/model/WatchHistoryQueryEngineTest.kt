package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryQueryEngineTest {

    @Test
    fun `全角英数と全角半角空白混在の複数欄AND検索および記号検索が動作する`() {
        val items = listOf(
            item("sm100", title = "テスト動画 100% 完成版", ownerName = "投稿者Alpha", watchedAt = 1000L),
            item("sm200", title = "別動画_サンプル", ownerName = "投稿者Beta", watchedAt = 2000L),
            item("ss300", title = "ショート動画", ownerName = "投稿者Alpha", watchedAt = 3000L),
        )

        // 全角英数・全角空白でタイトル＋投稿者名の複数欄 AND
        val byNfkc = WatchHistoryQueryEngine.apply(
            items,
            WatchHistoryQuery(searchText = "　ＡＬＰＨＡ　１００％ "),
        )
        assertEquals(listOf("sm100"), byNfkc.map { it.videoId })

        // 動画ID＋記号検索
        val byIdAndSymbol = WatchHistoryQueryEngine.apply(
            items,
            WatchHistoryQuery(searchText = "SM200 _"),
        )
        assertEquals(listOf("sm200"), byIdAndSymbol.map { it.videoId })

        // 空欄は全件
        val all = WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(searchText = "   "))
        assertEquals(3, all.size)
    }

    @Test
    fun `並び替えで欠損値を両方向で末尾に配置し同値を視聴日時降順とvideoIdで安定化する`() {
        val items = listOf(
            item("sm2", title = "B", ownerName = "Z", durationMs = 100_000L, positionMs = 50_000L, watchedAt = 1000L),
            item("sm1", title = "A", ownerName = "", durationMs = 0L, positionMs = 10_000L, watchedAt = 2000L),
            item("sm3", title = "A", ownerName = "A", durationMs = 200_000L, positionMs = 50_000L, watchedAt = 3000L),
        )

        // 再生時間昇順・降順ともに durationMs <= 0 の sm1 が末尾
        assertEquals(
            listOf("sm2", "sm3", "sm1"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(sortOrder = WatchHistorySortOrder.DURATION_ASC)).map { it.videoId },
        )
        assertEquals(
            listOf("sm3", "sm2", "sm1"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(sortOrder = WatchHistorySortOrder.DURATION_DESC)).map { it.videoId },
        )

        // 進捗率昇順・降順ともに durationMs <= 0 の sm1 が末尾 (sm3: 25%, sm2: 50%)
        assertEquals(
            listOf("sm3", "sm2", "sm1"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(sortOrder = WatchHistorySortOrder.PROGRESS_ASC)).map { it.videoId },
        )
        assertEquals(
            listOf("sm2", "sm3", "sm1"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(sortOrder = WatchHistorySortOrder.PROGRESS_DESC)).map { it.videoId },
        )

        // 投稿者名昇順・降順ともに空の sm1 が末尾
        assertEquals(
            listOf("sm3", "sm2", "sm1"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(sortOrder = WatchHistorySortOrder.OWNER_ASC)).map { it.videoId },
        )
        assertEquals(
            listOf("sm2", "sm3", "sm1"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(sortOrder = WatchHistorySortOrder.OWNER_DESC)).map { it.videoId },
        )

        // タイトル同値 ("A") は視聴日時降順 (sm3:3000 -> sm1:2000)
        assertEquals(
            listOf("sm3", "sm1", "sm2"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(sortOrder = WatchHistorySortOrder.TITLE_ASC)).map { it.videoId },
        )
    }

    @Test
    fun `1万件の合成データで全件検索と並び替えが正しく完了する`() {
        val items = List(10_000) { idx ->
            item(
                videoId = "sm$idx",
                title = "動画タイトル $idx ${if (idx % 50 == 0) "ボカロ" else "その他"}",
                ownerName = "投稿者${idx % 100}",
                durationMs = (idx % 300 + 1) * 1000L,
                positionMs = (idx % 100) * 500L,
                watchedAt = 1_700_000_000_000L + idx,
            )
        }
        val result = WatchHistoryQueryEngine.apply(
            items,
            WatchHistoryQuery(searchText = "ボカロ", sortOrder = WatchHistorySortOrder.PROGRESS_DESC),
        )
        assertEquals(200, result.size)
        assertTrue(result.all { it.title.contains("ボカロ") })
        // 進捗率降順（同率は視聴日時降順）で整列されていること
        val isSorted = result.zipWithNext().all { (a, b) ->
            val progressA = a.lastPositionMs.toDouble() / a.durationMs
            val progressB = b.lastPositionMs.toDouble() / b.durationMs
            progressA > progressB || (progressA == progressB && a.lastWatchedAt >= b.lastWatchedAt)
        }
        assertTrue("10,000件検索・ソート結果が進捗率降順になっていません", isSorted)
    }

    private fun item(
        videoId: String,
        title: String = "title-$videoId",
        ownerName: String = "owner",
        durationMs: Long = 60_000L,
        positionMs: Long = 0L,
        watchedAt: Long = 1000L,
    ) = WatchHistoryItem(
        videoId = videoId,
        title = title,
        thumbnailUrl = "",
        durationMs = durationMs,
        lastPositionMs = positionMs,
        lastWatchedAt = watchedAt,
        ownerName = ownerName,
    )
}
