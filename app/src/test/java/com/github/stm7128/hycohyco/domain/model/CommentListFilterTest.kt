package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentListFilterTest {
    @Test
    fun `自コメントと本文の条件を組み合わせてから並び替える`() {
        val comments = listOf(
            comment("先", 1, 100, "前置きAbC", 1, mine = true),
            comment("対象外", 2, 200, "ABC", 9),
            comment("後", 3, 300, "abcを含む", 4, mine = true),
            comment("別", 4, 400, "別の本文", 8, mine = true)
        )
        val option = CommentListFilterOption(CommentSortOrder.NICORU_DESC, "　 aBC 　", onlyMyComments = true)

        assertEquals(listOf("後", "先"), CommentListFilter.apply(comments, option).map { it.id })
    }

    @Test
    fun `再生順とニコる順の同値は再生位置とコメント番号で解決する`() {
        val comments = listOf(
            comment("後", 1, 300, nicoru = 3),
            comment("同時の後", 3, 100, nicoru = 3),
            comment("同時の先", 2, 100, nicoru = 3),
            comment("ニコる最多", 4, 400, nicoru = 5)
        )
        val expectedTimeOrder = listOf("同時の先", "同時の後", "後", "ニコる最多")
        val expectedNicoruOrder = listOf("ニコる最多", "同時の先", "同時の後", "後")

        assertEquals(expectedTimeOrder, CommentListFilter.apply(comments, CommentListFilterOption()).map { it.id })
        val byNicoru = CommentListFilterOption(sortOrder = CommentSortOrder.NICORU_DESC)
        assertEquals(expectedNicoruOrder, CommentListFilter.apply(comments, byNicoru).map { it.id })
    }

    @Test
    fun `新着順は番号降順で同じ番号は位置昇順になる`() {
        val comments = listOf(comment("最古", 1, 50), comment("同番後", 5, 100), comment("同番先", 5, 60))
        val option = CommentListFilterOption(sortOrder = CommentSortOrder.NO_DESC)

        assertEquals(listOf("同番先", "同番後", "最古"), CommentListFilter.apply(comments, option).map { it.id })
    }

    @Test
    fun `自動追従は既定の並び順で絞り込みがない場合だけ許可する`() {
        assertTrue(canAutoScrollComments(CommentListFilterOption(searchQuery = "　 ")))
        assertFalse(canAutoScrollComments(CommentListFilterOption(searchQuery = "検索")))
        assertFalse(canAutoScrollComments(CommentListFilterOption(onlyMyComments = true)))
        assertFalse(canAutoScrollComments(CommentListFilterOption(onlyOwnerComments = true)))
        assertFalse(canAutoScrollComments(CommentListFilterOption(sortOrder = CommentSortOrder.NICORU_DESC)))
        assertFalse(canAutoScrollComments(CommentListFilterOption(sortOrder = CommentSortOrder.NO_DESC)))
    }

    @Test
    fun `投稿者コメント絞り込みは検索語とソート順と併用できisFilteringOrSortingがtrueになる`() {
        val comments = listOf(
            comment("通常", 1, 100, "解説ABC", 10, fork = CommentFork.MAIN),
            comment("投コメ1", 2, 300, "解説abc 前半", 2, fork = CommentFork.OWNER),
            comment("投コメ2", 3, 200, "解説ABC 後半", 7, fork = CommentFork.OWNER),
            comment("投コメ別", 4, 400, "関係なし", 9, fork = CommentFork.OWNER),
            comment("かんたん", 5, 150, "ABC", 5, fork = CommentFork.EASY),
        )
        val option = CommentListFilterOption(
            sortOrder = CommentSortOrder.NICORU_DESC,
            searchQuery = " abc ",
            onlyOwnerComments = true,
        )
        assertTrue(option.isFilteringOrSorting)
        assertFalse(canAutoScrollComments(option))
        assertEquals(listOf("投コメ2", "投コメ1"), CommentListFilter.apply(comments, option).map { it.id })
        assertEquals(listOf("投コメ2", "投コメ1", "投コメ別"), CommentListFilter.apply(comments, CommentListFilterOption(onlyOwnerComments = true)).map { it.id })
    }

    @Test
    fun `再生順の表示一覧で現在位置以前の最後の ID を返す`() {
        val comments = listOf(comment("先", 1, 100), comment("同時", 2, 100), comment("後", 3, 200))
        val option = CommentListFilterOption(searchQuery = "本文")

        assertNull(resolveCurrentPlayingCommentId(emptyList(), 100, option))
        assertNull(resolveCurrentPlayingCommentId(comments, 99, option))
        assertEquals("同時", resolveCurrentPlayingCommentId(comments, 100, option))
        assertEquals("同時", resolveCurrentPlayingCommentId(comments, 199, option))
        assertEquals("後", resolveCurrentPlayingCommentId(comments, 200, option))
        assertNull(resolveCurrentPlayingCommentId(comments, 200, option.copy(sortOrder = CommentSortOrder.NO_DESC)))
    }

    private fun comment(
        id: String,
        no: Long,
        vposMs: Long,
        body: String = "本文",
        nicoru: Int = 0,
        mine: Boolean = false,
        fork: CommentFork = CommentFork.MAIN,
    ): CommentItem = CommentItem(id, no, vposMs, body, nicoruCount = nicoru, isMyComment = mine, fork = fork)
}
