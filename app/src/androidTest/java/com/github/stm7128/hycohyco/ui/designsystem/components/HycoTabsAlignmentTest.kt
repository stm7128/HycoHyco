package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HycoTabsAlignmentTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun followTabStaysAlignedAfterCountsLoad() {
        val count = mutableStateOf("-")
        compose.setContent {
            HycoTheme(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, darkThemeConfig = DarkThemeConfig.DARK)) {
                CompositionLocalProvider(LocalInOverlaySheet provides true) {
                    Box(Modifier.width(320.dp).testTag("tabs")) {
                        HycoTabRow(
                            tabs = listOf("動画", "ショート", "シリーズ", "マイリスト", "フォロー中 (${count.value})", "フォロワー"),
                            selectedTabIndex = 4,
                            onTabSelected = {},
                            scrollable = true,
                            contour = true,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { count.value = "236" }
        compose.waitForIdle()

        val row = compose.onNodeWithTag("tabs")
        val tab = compose.onNodeWithText("フォロー中 (236)").assertIsDisplayed()
        val center = tab.fetchSemanticsNode().boundsInRoot.center.x - row.fetchSemanticsNode().boundsInRoot.left
        val pixels = row.captureToImage().toPixelMap()
        // 文字より上、選択背景の内側を水平に走査し、背景の両端から中心を求める。
        val y = pixels.height / 5
        val margin = pixels.width / 12
        val base = pixels[margin, y]
        val selected = (margin until pixels.width - margin).filter { pixels[it, y] != base }
        assertTrue("選択背景を検出できません", selected.isNotEmpty())
        assertEquals(center, (selected.first() + selected.last() + 1) / 2f, 4f)
    }
}
