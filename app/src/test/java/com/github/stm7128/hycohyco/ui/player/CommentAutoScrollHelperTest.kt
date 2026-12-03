package com.github.stm7128.hycohyco.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * コメント一覧自動追従（オートスクロール）位置解決ロジックの単体テスト。
 */
class CommentAutoScrollHelperTest {

    @Test
    fun `再生位置に対応するコメントがない場合や空一覧ではnullを返す`() {
        assertNull(resolveCommentAutoScrollTargetIndex(currentIndex = -1, totalCount = 10))
        assertNull(resolveCommentAutoScrollTargetIndex(currentIndex = 0, totalCount = 0))
        assertNull(resolveCommentAutoScrollTargetIndex(currentIndex = 10, totalCount = 10))
    }

    @Test
    fun `先頭コメント時は0を返し2件目以降は1件手前のインデックスを返す`() {
        assertEquals(0, resolveCommentAutoScrollTargetIndex(currentIndex = 0, totalCount = 5))
        assertEquals(0, resolveCommentAutoScrollTargetIndex(currentIndex = 1, totalCount = 5))
        assertEquals(4, resolveCommentAutoScrollTargetIndex(currentIndex = 5, totalCount = 10))
    }
}
