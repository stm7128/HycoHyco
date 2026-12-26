package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.normalizeMaxVisibleComments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 弾幕の同時表示上限および固定コメント表示切替判定の単体テスト
 */
class DanmakuVisibilityLimitTest {

    private fun renderItem(
        position: CommentPosition = CommentPosition.NAKA,
        fork: CommentFork = CommentFork.MAIN,
        isMyComment: Boolean = false
    ): DanmakuRenderItem {
        val comment = CommentItem(
            id = "c_${position.name}_${fork.name}_$isMyComment",
            no = 1L,
            vposMs = 1_000L,
            body = "テスト",
            position = position,
            fork = fork,
            isMyComment = isMyComment
        )
        return DanmakuRenderItem(
            comment = comment,
            lines = listOf(comment.body),
            startMs = 0L,
            endMs = 4_000L,
            virtualY = 0f,
            fontSize = 36f,
            lineHeight = 40f,
            totalHeight = 40f,
            textWidth = 100f
        )
    }

    @Test
    fun `normalizeMaxVisibleCommentsは0から500の範囲へクランプする`() {
        assertEquals(0, normalizeMaxVisibleComments(-100))
        assertEquals(0, normalizeMaxVisibleComments(0))
        assertEquals(80, normalizeMaxVisibleComments(80))
        assertEquals(500, normalizeMaxVisibleComments(500))
        assertEquals(500, normalizeMaxVisibleComments(999))
    }

    @Test
    fun `showFixedCommentsがfalseのときはUEとSHITAのみ除外しNAKAは表示する`() {
        val hiddenSettings = DanmakuDisplaySettings(showFixedComments = false)
        assertTrue(shouldDrawDanmakuItem(renderItem(CommentPosition.NAKA), hiddenSettings, 0))
        assertFalse(shouldDrawDanmakuItem(renderItem(CommentPosition.UE), hiddenSettings, 0))
        assertFalse(shouldDrawDanmakuItem(renderItem(CommentPosition.SHITA), hiddenSettings, 0))

        // 自コメント・投稿者コメントであっても固定表示OFFならスキップ
        assertFalse(shouldDrawDanmakuItem(renderItem(CommentPosition.UE, fork = CommentFork.OWNER), hiddenSettings, 0))
        assertFalse(shouldDrawDanmakuItem(renderItem(CommentPosition.SHITA, isMyComment = true), hiddenSettings, 0))

        val visibleSettings = DanmakuDisplaySettings(showFixedComments = true)
        assertTrue(shouldDrawDanmakuItem(renderItem(CommentPosition.NAKA), visibleSettings, 0))
        assertTrue(shouldDrawDanmakuItem(renderItem(CommentPosition.UE), visibleSettings, 0))
        assertTrue(shouldDrawDanmakuItem(renderItem(CommentPosition.SHITA), visibleSettings, 0))
    }

    @Test
    fun `maxVisibleCommentsが0のときは無制限に表示する`() {
        val settings = DanmakuDisplaySettings(maxVisibleComments = 0)
        assertTrue(shouldDrawDanmakuItem(renderItem(CommentPosition.NAKA), settings, 10_000))
    }

    @Test
    fun `maxVisibleComments超過時は通常コメントのみ除外しOWNERとisMyCommentは優先表示する`() {
        val settings = DanmakuDisplaySettings(maxVisibleComments = 2)
        val normal = renderItem(CommentPosition.NAKA, fork = CommentFork.MAIN, isMyComment = false)
        val owner = renderItem(CommentPosition.NAKA, fork = CommentFork.OWNER, isMyComment = false)
        val mine = renderItem(CommentPosition.NAKA, fork = CommentFork.MAIN, isMyComment = true)

        assertFalse(isPriorityDanmakuComment(normal))
        assertTrue(isPriorityDanmakuComment(owner))
        assertTrue(isPriorityDanmakuComment(mine))

        assertTrue(shouldDrawDanmakuItem(normal, settings, drawnNormalCount = 0))
        assertTrue(shouldDrawDanmakuItem(normal, settings, drawnNormalCount = 1))
        assertFalse(shouldDrawDanmakuItem(normal, settings, drawnNormalCount = 2))

        // 上限到達後も投稿者コメントと自コメントは描画可能
        assertTrue(shouldDrawDanmakuItem(owner, settings, drawnNormalCount = 2))
        assertTrue(shouldDrawDanmakuItem(mine, settings, drawnNormalCount = 2))
        assertTrue(shouldDrawDanmakuItem(owner, settings, drawnNormalCount = 50))
        assertTrue(shouldDrawDanmakuItem(mine, settings, drawnNormalCount = 50))
    }
}
