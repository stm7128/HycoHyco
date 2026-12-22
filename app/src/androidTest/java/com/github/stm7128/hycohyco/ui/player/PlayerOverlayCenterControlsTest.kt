package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PlayerOverlayCenterControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun hyperOs() = verifyControls(AppThemeMode.HYPER_OS)
    @Test fun materialYou() = verifyControls(AppThemeMode.MATERIAL_YOU)

    private fun verifyControls(theme: AppThemeMode) {
        val previous = mutableStateOf(false)
        val next = mutableStateOf(false)
        compose.setContent {
            HycoTheme(ThemeSettings(themeMode = theme)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    PlayerOverlayCenterControls(
                        isPlaying = false,
                        hasPreviousInQueue = previous.value,
                        hasNextInQueue = next.value,
                        onTogglePlayPause = {},
                        onPlayPreviousInQueue = {},
                        onPlayNextInQueue = {},
                    )
                }
            }
        }
        val play = compose.onNodeWithContentDescription("再生")
        val center = play.fetchSemanticsNode().boundsInRoot.center.x
        for ((prev, following) in listOf(true to true, false to true, true to false, false to false)) {
            compose.runOnIdle {
                previous.value = prev
                next.value = following
            }
            checkButton("前の動画", prev)
            checkButton("次の動画", following)
            assertEquals(center, play.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.x, 1f)
        }
    }

    private fun checkButton(label: String, visible: Boolean) {
        val button = compose.onNodeWithContentDescription(label)
        if (visible) button.assertIsDisplayed() else button.assertDoesNotExist()
    }
}
