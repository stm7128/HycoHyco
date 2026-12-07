package com.github.stm7128.hycohyco.ui.common.video

import com.github.stm7128.hycohyco.domain.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [resolveStandardVideoActions] の標準アクション表示条件テスト。
 */
class VideoItemActionResolverTest {

    private fun sampleVideo(
        contentId: String = "sm9",
        ownerId: String = "12345",
        contentType: String = "long",
    ) = VideoSummary(
        contentId = contentId,
        title = "サンプル動画",
        viewCounter = 100,
        commentCounter = 10,
        likeCounter = 5,
        mylistCounter = 2,
        lengthSeconds = 180,
        thumbnailUrl = "",
        startTime = "2026-01-01T00:00:00+09:00",
        ownerName = "投稿者",
        ownerId = ownerId,
        contentType = contentType,
    )

    @Test
    fun `ログイン済み通常動画かつownerId有効時は全標準アクションが含まれる`() {
        val actions = resolveStandardVideoActions(
            video = sampleVideo(),
            isLoggedIn = true,
            hideWatchLater = false,
        )
        assertEquals(
            listOf(
                VideoItemStandardAction.PLAY_NEXT,
                VideoItemStandardAction.ADD_TO_QUEUE,
                VideoItemStandardAction.ADD_TO_WATCH_LATER,
                VideoItemStandardAction.ADD_TO_PLAYLIST,
                VideoItemStandardAction.DOWNLOAD_OFFLINE,
                VideoItemStandardAction.OPEN_OWNER,
                VideoItemStandardAction.SHARE_VIDEO,
            ),
            actions
        )
    }

    @Test
    fun `未ログインまたはあとで見る画面内ではあとで見る項目が非表示になる`() {
        val guestActions = resolveStandardVideoActions(sampleVideo(), isLoggedIn = false)
        assertFalse(VideoItemStandardAction.ADD_TO_WATCH_LATER in guestActions)
        assertTrue(VideoItemStandardAction.ADD_TO_PLAYLIST in guestActions)

        val watchLaterScreenActions = resolveStandardVideoActions(
            video = sampleVideo(),
            isLoggedIn = true,
            hideWatchLater = true,
        )
        assertFalse(VideoItemStandardAction.ADD_TO_WATCH_LATER in watchLaterScreenActions)
    }

    @Test
    fun `ショート動画とownerId無効時は非対応アクションが除外される`() {
        val actions = resolveStandardVideoActions(
            video = sampleVideo(contentId = "ss123", ownerId = "", contentType = "short"),
            isLoggedIn = true,
        )
        assertFalse(VideoItemStandardAction.PLAY_NEXT in actions)
        assertFalse(VideoItemStandardAction.ADD_TO_QUEUE in actions)
        assertFalse(VideoItemStandardAction.ADD_TO_PLAYLIST in actions)
        assertFalse(VideoItemStandardAction.DOWNLOAD_OFFLINE in actions)
        assertFalse(VideoItemStandardAction.OPEN_OWNER in actions)
        assertTrue(VideoItemStandardAction.ADD_TO_WATCH_LATER in actions)
        assertTrue(VideoItemStandardAction.SHARE_VIDEO in actions)
    }

    @Test
    fun `ownerIdが0以下や非数値の場合は投稿者ページ項目が除外される`() {
        listOf("0", "-1", "abc", " ").forEach { invalidOwnerId ->
            val actions = resolveStandardVideoActions(
                video = sampleVideo(ownerId = invalidOwnerId),
                isLoggedIn = true,
            )
            assertFalse(
                "ownerId=$invalidOwnerId で OPEN_OWNER が除外されること",
                VideoItemStandardAction.OPEN_OWNER in actions
            )
        }
    }
}
