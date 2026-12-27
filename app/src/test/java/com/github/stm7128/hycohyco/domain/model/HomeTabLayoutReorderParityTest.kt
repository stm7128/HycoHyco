package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeTabLayoutReorderParityTest {

    @Test
    fun `全120順序の全移動元と全移動先でドラッグ直接移動と上下ボタン反復移動が一致する`() {
        val allOrders = permutations(HomeMode.entries)
        assertEquals(120, allOrders.size)

        val nonEmptyHiddenSets = allSubsets(HomeMode.entries).filter { it.size < HomeMode.entries.size }
        assertEquals(31, nonEmptyHiddenSets.size)

        for (order in allOrders) {
            for (fromIndex in order.indices) {
                val target = order[fromIndex]
                for (toIndex in order.indices) {
                    val directOrder = HomeTabLayout.reorderModes(order, target, toIndex)
                    val steppedOrder = moveByStepButtons(order, target, fromIndex, toIndex)
                    assertEquals(
                        "order=$order target=$target from=$fromIndex to=$toIndex",
                        steppedOrder,
                        directOrder,
                    )
                }
            }

            // 非表示集合と意図された起動先を保った場合も直接移動と反復移動が一致する
            for (hidden in nonEmptyHiddenSets) {
                val baseLayout = HomeTabLayout.resolve(
                    orderedModes = order,
                    hiddenModes = hidden,
                    defaultHomeMode = HomeMode.RANKING,
                )
                for (fromIndex in order.indices) {
                    val target = order[fromIndex]
                    for (toIndex in order.indices) {
                        val viaDirect = baseLayout.moveMode(
                            target = target,
                            toIndex = toIndex,
                            preferredDefaultHomeMode = HomeMode.RANKING,
                        )
                        var viaButtons = baseLayout
                        val steps = toIndex - fromIndex
                        if (steps > 0) {
                            repeat(steps) {
                                viaButtons = viaButtons.moveDown(target, preferredDefaultHomeMode = HomeMode.RANKING)
                            }
                        } else if (steps < 0) {
                            repeat(-steps) {
                                viaButtons = viaButtons.moveUp(target, preferredDefaultHomeMode = HomeMode.RANKING)
                            }
                        }
                        assertEquals(viaButtons, viaDirect)
                    }
                }
            }
        }
    }

    private fun moveByStepButtons(
        order: List<HomeMode>,
        target: HomeMode,
        fromIndex: Int,
        toIndex: Int,
    ): List<HomeMode> {
        var layout = HomeTabLayout.resolve(orderedModes = order)
        val diff = toIndex - fromIndex
        if (diff > 0) {
            repeat(diff) { layout = layout.moveDown(target) }
        } else if (diff < 0) {
            repeat(-diff) { layout = layout.moveUp(target) }
        }
        return layout.orderedModes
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
