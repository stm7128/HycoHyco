package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTabLayoutTest {

    @Test
    fun `全120順序と全31非空表示集合と全5起動先の組み合わせを正しく導出する`() {
        val allPermutations = permutations(HomeMode.entries)
        assertEquals(120, allPermutations.size)

        val nonEmptyHiddenSets = allSubsets(HomeMode.entries).filter { it.size < HomeMode.entries.size }
        assertEquals(31, nonEmptyHiddenSets.size)

        for (order in allPermutations) {
            for (hidden in nonEmptyHiddenSets) {
                for (startup in HomeMode.entries) {
                    val layout = HomeTabLayout.resolve(
                        orderedModes = order,
                        hiddenModes = hidden,
                        defaultHomeMode = startup,
                    )
                    val expectedVisible = order.filterNot { it in hidden }
                    val expectedStartup = if (startup in expectedVisible) {
                        startup
                    } else {
                        expectedVisible.first()
                    }
                    assertEquals(order, layout.orderedModes)
                    assertEquals(hidden, layout.hiddenModes)
                    assertEquals(expectedVisible, layout.visibleModes)
                    assertEquals(expectedStartup, layout.defaultHomeMode)
                    assertTrue(layout.visibleModes.isNotEmpty())
                    assertTrue(layout.defaultHomeMode in layout.visibleModes)

                    // 正規化の再適用は冪等であること
                    val reResolved = HomeTabLayout.resolve(
                        orderedModes = layout.orderedModes,
                        hiddenModes = layout.hiddenModes,
                        defaultHomeMode = layout.defaultHomeMode,
                    )
                    assertEquals(layout, reResolved)
                }
            }
        }
    }

    @Test
    fun `旧4タブ保存データから読み込んだ場合にTAG_WATCHが末尾へ自動補完される`() {
        val legacy = HomeTabLayout.resolveFromStorage(
            orderedModeNames = "SHORTS,FOLLOW,RECOMMEND,RANKING",
            hiddenModeNames = setOf("RANKING"),
            defaultHomeModeName = "FOLLOW",
        )
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.TAG_WATCH),
            legacy.orderedModes,
        )
        assertEquals(setOf(HomeMode.RANKING), legacy.hiddenModes)
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.TAG_WATCH),
            legacy.visibleModes,
        )
        assertEquals(HomeMode.FOLLOW, legacy.defaultHomeMode)
    }

    @Test
    fun `未知IDや重複や欠損と全非表示を安全に正規化する`() {
        assertNull(HomeMode.fromNameOrNull("UNKNOWN"))
        assertNull(HomeMode.fromNameOrNull(null))

        // 未知値が HomeMode.fromName により RANKING へ化けないこと
        val fromIds = HomeTabLayout.resolveFromIds(
            orderedModeNames = listOf("UNKNOWN", "SHORTS", "FOLLOW", "SHORTS", "INVALID"),
            hiddenModeNames = setOf("UNKNOWN", "FOLLOW"),
            defaultHomeModeName = "UNKNOWN_STARTUP",
        )
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.TAG_WATCH),
            fromIds.orderedModes,
        )
        assertEquals(setOf(HomeMode.FOLLOW), fromIds.hiddenModes)
        assertEquals(listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.TAG_WATCH), fromIds.visibleModes)
        // 未知起動先は従来の RANKING にフォールバックし、表示中なら維持される
        assertEquals(HomeMode.RANKING, fromIds.defaultHomeMode)

        // 全非表示時は全表示へ回復し、起動先が未知なら RANKING を選ぶ
        val allHiddenRecovered = HomeTabLayout.resolveFromStorage(
            orderedModeNames = "SHORTS,RECOMMEND,RANKING,FOLLOW",
            hiddenModeNames = HomeMode.entries.map { it.name }.toSet() + "EXTRA_UNKNOWN",
            defaultHomeModeName = "NO_SUCH_TAB",
        )
        assertTrue(allHiddenRecovered.hiddenModes.isEmpty())
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
            allHiddenRecovered.visibleModes,
        )
        assertEquals(HomeMode.RANKING, allHiddenRecovered.defaultHomeMode)

        // ストレージ往復も一致する
        val roundTrip = HomeTabLayout.resolveFromStorage(
            orderedModeNames = fromIds.encodeOrder(),
            hiddenModeNames = fromIds.encodeHiddenModes(),
            defaultHomeModeName = fromIds.defaultHomeMode.name,
        )
        assertEquals(fromIds, roundTrip)
    }

    @Test
    fun `移動の境界条件と非表示行をまたぐ移動で表示状態と起動先IDを保つ`() {
        val base = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.TAG_WATCH),
            hiddenModes = setOf(HomeMode.FOLLOW),
            defaultHomeMode = HomeMode.SHORTS,
        )

        // 端での判定と無変化
        assertFalse(base.canMoveUp(HomeMode.RECOMMEND))
        assertTrue(base.canMoveDown(HomeMode.RECOMMEND))
        assertTrue(base.canMoveUp(HomeMode.TAG_WATCH))
        assertFalse(base.canMoveDown(HomeMode.TAG_WATCH))
        assertEquals(base, base.moveUp(HomeMode.RECOMMEND))
        assertEquals(base, base.moveDown(HomeMode.TAG_WATCH))

        // 範囲外インデックスはクランプされる
        val toTop = base.moveMode(HomeMode.SHORTS, -10)
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
            toTop.orderedModes,
        )
        assertEquals(setOf(HomeMode.FOLLOW), toTop.hiddenModes)
        assertEquals(HomeMode.SHORTS, toTop.defaultHomeMode)

        val toBottom = toTop.moveMode(HomeMode.SHORTS, 99)
        assertEquals(
            listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH, HomeMode.SHORTS),
            toBottom.orderedModes,
        )

        // 非表示タブ自体を移動しても非表示集合と起動先 ID は維持される
        val movedHidden = base.moveUp(HomeMode.FOLLOW)
        assertEquals(
            listOf(HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING, HomeMode.SHORTS, HomeMode.TAG_WATCH),
            movedHidden.orderedModes,
        )
        assertEquals(setOf(HomeMode.FOLLOW), movedHidden.hiddenModes)
        assertEquals(HomeMode.SHORTS, movedHidden.defaultHomeMode)
    }

    @Test
    fun `最後の1件は非表示にできず起動先非表示と初期化と選択解決が規則通りに動く`() {
        val singleVisible = HomeTabLayout.resolve(
            hiddenModes = setOf(HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.TAG_WATCH),
            defaultHomeMode = HomeMode.RANKING,
        )
        assertEquals(listOf(HomeMode.RANKING), singleVisible.visibleModes)
        assertFalse(singleVisible.canHide(HomeMode.RANKING))
        assertTrue(singleVisible.canHide(HomeMode.RECOMMEND).not())
        assertEquals(singleVisible, singleVisible.setVisibility(HomeMode.RANKING, visible = false))

        // 意図された起動先を保ったまま隠し・並び替え・再表示・初期化を行う
        val initial = HomeTabLayout.resolve(defaultHomeMode = HomeMode.RANKING)
        val hiddenRanking = initial.setVisibility(
            target = HomeMode.RANKING,
            visible = false,
            preferredDefaultHomeMode = HomeMode.RANKING,
        )
        assertEquals(HomeMode.RECOMMEND, hiddenRanking.defaultHomeMode)

        val movedShortsTop = hiddenRanking.moveMode(
            target = HomeMode.SHORTS,
            toIndex = 0,
            preferredDefaultHomeMode = HomeMode.RANKING,
        )
        assertEquals(HomeMode.SHORTS, movedShortsTop.defaultHomeMode)

        val restoredRanking = movedShortsTop.setVisibility(
            target = HomeMode.RANKING,
            visible = true,
            preferredDefaultHomeMode = HomeMode.RANKING,
        )
        assertEquals(HomeMode.RANKING, restoredRanking.defaultHomeMode)

        val reset = movedShortsTop.resetOrderAndVisibility(preferredDefaultHomeMode = HomeMode.RANKING)
        assertEquals(HomeTabLayout.DEFAULT_ORDER, reset.orderedModes)
        assertTrue(reset.hiddenModes.isEmpty())
        assertEquals(HomeMode.RANKING, reset.defaultHomeMode)

        // 現在閲覧中タブの解決
        assertEquals(HomeMode.FOLLOW, hiddenRanking.resolveSelectedMode(HomeMode.FOLLOW))
        assertEquals(HomeMode.RECOMMEND, hiddenRanking.resolveSelectedMode(HomeMode.RANKING))
        assertEquals(HomeMode.RECOMMEND, hiddenRanking.resolveSelectedMode(null))
    }

    private fun <T> permutations(items: List<T>): List<List<T>> {
        if (items.isEmpty()) return listOf(emptyList())
        return items.flatMapIndexed { index, item ->
            val rest = items.filterIndexed { i, _ -> i != index }
            permutations(rest).map { listOf(item) + it }
        }
    }

    private fun <T> allSubsets(items: List<T>): List<Set<T>> {
        var result = listOf(emptySet<T>())
        for (item in items) {
            result = result + result.map { it + item }
        }
        return result
    }
}
