package com.github.stm7128.hycohyco.ui.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [resolveHycoTabWidthSpec] のスクロール可能／均等タブ幅算出単体テスト。
 */
class HycoTabsWidthTest {

    @Test
    fun `スクロール可能タブは短いタブを最小幅に保ちつつ最長日本語見出しの全幅をmaxWidthへ確保する`() {
        val spec = resolveHycoTabWidthSpec(
            containerWidthDp = 379f,
            tabCount = 4,
            itemSpacingDp = 9f,
            defaultMinWidthDp = 76f,
            measuredMaxTabWidthDp = 148f,
            scrollable = true
        )
        assertEquals(76f, spec.minWidthDp, 0.1f)
        assertEquals(148f, spec.maxWidthDp, 0.1f)
    }

    @Test
    fun `等幅タブは全見出しが収まるなら均等幅に統一し狭幅画面では計測幅まで広げて途切れを防ぐ`() {
        val wideSpec = resolveHycoTabWidthSpec(
            containerWidthDp = 400f,
            tabCount = 2,
            itemSpacingDp = 5f,
            defaultMinWidthDp = 62f,
            measuredMaxTabWidthDp = 150f,
            scrollable = false
        )
        assertEquals(197.5f, wideSpec.minWidthDp, 0.1f)
        assertEquals(197.5f, wideSpec.maxWidthDp, 0.1f)

        val narrowSpec = resolveHycoTabWidthSpec(
            containerWidthDp = 328f,
            tabCount = 3,
            itemSpacingDp = 5f,
            defaultMinWidthDp = 62f,
            measuredMaxTabWidthDp = 160f,
            scrollable = false
        )
        assertTrue(narrowSpec.maxWidthDp >= 160f)
        assertEquals(160f, narrowSpec.maxWidthDp, 0.1f)
    }
}
