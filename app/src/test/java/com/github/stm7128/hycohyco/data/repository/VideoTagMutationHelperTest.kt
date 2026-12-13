package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoTagApiClient
import com.github.stm7128.hycohyco.data.api.NicoWatchApiClient
import com.github.stm7128.hycohyco.data.api.TagKeyExpiredException
import com.github.stm7128.hycohyco.data.api.TagTestTransport
import com.github.stm7128.hycohyco.data.model.WatchDataDto
import com.github.stm7128.hycohyco.data.model.WatchResponseRootDto
import com.github.stm7128.hycohyco.data.model.WatchVideoDto
import com.github.stm7128.hycohyco.data.model.WatchVideoViewerDto
import com.github.stm7128.hycohyco.domain.model.TagBatchMutationResult
import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.ui.common.video.buildBatchTagDeletePlan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTagMutationHelperTest {
    @Test
    fun `一括実行は最新キーを後続に引き継ぎロック中をスキップして失敗前の一覧を保持する`() = runBlocking {
        val transport = TagTestTransport(
            200 to FIRST_TAG,
            403 to EXPIRED,
            200 to watchWithKey("new-key"),
            200 to LOCKED_TAG,
            503 to """{"meta":{"errorCode":"MAINTENANCE"}}""",
            200 to watchWithKey("next-key")
        )
        transport.client.use { client ->
            val cache = WatchDataCache(NicoWatchApiClient(client))
            val helper = VideoTagMutationHelper(NicoTagApiClient(client), cache)
            val progress = mutableListOf<TagBatchMutationResult>()
            val result = helper.executeBatch(
                "sm9",
                listOf(
                    TagMutationOperation.Add("最初"),
                    TagMutationOperation.SetLock("最初", true),
                    TagMutationOperation.Delete("最初"),
                    TagMutationOperation.Add("エラー"),
                    TagMutationOperation.Add("未実行")
                ),
                emptyList(),
                "old-key",
                { "test-session" },
                progress::add
            )
            val locked = VideoTag("最初", isLocked = true)
            assertEquals(
                TagBatchMutationResult(listOf(locked), 5, 2, 1, "メンテナンス中のためタグを編集できません"),
                result
            )
            assertEquals(listOf(1, 2, 2), progress.map { it.completedCount })
            assertEquals(listOf(0, 0, 1), progress.map { it.skippedCount })
            assertEquals(listOf(VideoTag("最初"), locked, locked), progress.map { it.tags.single() })
            assertEquals(listOf("POST", "PUT", "GET", "PUT", "POST"), transport.requests.map { it.method })
            assertEquals(
                listOf("old-key", "old-key", null, "new-key", "new-key"),
                transport.requests.map { it.header("X-Tag-Edit-Key") }
            )
            assertEquals("エラー", transport.requests.last().url.queryParameter("tag"))
            val after = cache.getWatchData("sm9", "test-session").first
            assertEquals("next-key", after.data?.tag?.edit?.editKey)
        }
    }

    @Test
    fun `単発操作は期限切れが続いても再取得を1回で止める`() = runBlocking {
        val transport = TagTestTransport(403 to EXPIRED, 200 to watchWithKey("new-key"), 403 to EXPIRED)
        transport.client.use { client ->
            val helper = VideoTagMutationHelper(NicoTagApiClient(client), WatchDataCache(NicoWatchApiClient(client)))
            val failure = runCatching {
                helper.mutateTag("sm9", TagMutationOperation.SetLock("最初", false), "old-key") { "test-session" }
            }.exceptionOrNull()
            assertTrue(failure is TagKeyExpiredException)
            assertEquals(listOf("PUT", "GET", "PUT"), transport.requests.map { it.method })
        }
    }

    @Test
    fun `投稿者本人の判定は動画のviewerからだけ取得する`() {
        fun mapOwner(viewer: WatchVideoViewerDto?) = VideoDetailMapper.mapToVideoDetail(
            WatchResponseRootDto(data = WatchDataDto(video = WatchVideoDto(viewer = viewer)))
        ).isOwner

        assertTrue(mapOwner(WatchVideoViewerDto(isOwner = true)))
        assertFalse(mapOwner(WatchVideoViewerDto(isOwner = false)))
        assertFalse(mapOwner(null))
    }

    @Test
    fun `一括削除確認プランは選択件数とロック除外件数を算出し全ロック時は無効化する`() {
        val mixed = buildBatchTagDeletePlan(
            listOf(
                VideoTag("ロック済み", isLocked = true),
                VideoTag("一般A", isLocked = false),
                VideoTag("一般B", isLocked = false),
            )
        )
        assertEquals(3, mixed.selectedCount)
        assertEquals(2, mixed.deletableCount)
        assertEquals(1, mixed.lockedExcludedCount)
        assertTrue(mixed.canExecute)
        assertEquals(listOf("一般A", "一般B"), mixed.targetTags.map { it.name })

        val lockedOnly = buildBatchTagDeletePlan(
            listOf(VideoTag("ロックA", isLocked = true), VideoTag("ロックB", isLocked = true))
        )
        assertEquals(2, lockedOnly.selectedCount)
        assertEquals(0, lockedOnly.deletableCount)
        assertEquals(2, lockedOnly.lockedExcludedCount)
        assertFalse(lockedOnly.canExecute)
    }

    private fun watchWithKey(key: String) =
        """{"data":{"video":{"id":"sm9"},"tag":{"edit":{"isEditable":true,"editKey":"$key"}}}}"""

    private companion object {
        const val EXPIRED = """{"meta":{"errorCode":"KEY_EXPIRED"}}"""
        const val FIRST_TAG = """{"data":{"tags":[{"name":"最初"}]}}"""
        const val LOCKED_TAG = """{"data":{"tags":[{"name":"最初","isLocked":true}]}}"""
    }
}
