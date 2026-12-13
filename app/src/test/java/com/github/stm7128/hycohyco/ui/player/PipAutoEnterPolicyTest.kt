package com.github.stm7128.hycohyco.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PipAutoEnterPolicy]・[PipAutoEnterSpec]・[PipRect] の単体テスト
 */
class PipAutoEnterPolicyTest {

    private val mainRect = PipRect(left = 0, top = 120, right = 1080, bottom = 728)
    private val miniRect = PipRect(left = 540, top = 1500, right = 1040, bottom = 1781)

    @Test
    fun `EXPANDED時はMAIN矩形が選択されMINI時はMINI矩形が選択される`() {
        val expandedSpec = PipAutoEnterPolicy.resolveSpec(
            isShortsActive = false,
            isPlaying = true,
            isAutoEnterPip = true,
            displayMode = PlayerDisplayMode.EXPANDED,
            isPortraitVideo = false,
            mainRect = mainRect,
            miniRect = miniRect,
        )
        assertTrue(expandedSpec.autoEnterEnabled)
        assertEquals(16 to 9, expandedSpec.aspectRatioWidth to expandedSpec.aspectRatioHeight)
        assertEquals(mainRect, expandedSpec.sourceRect)

        val miniSpec = PipAutoEnterPolicy.resolveSpec(
            isShortsActive = false,
            isPlaying = true,
            isAutoEnterPip = true,
            displayMode = PlayerDisplayMode.MINI,
            isPortraitVideo = false,
            mainRect = mainRect,
            miniRect = miniRect,
        )
        assertTrue(miniSpec.autoEnterEnabled)
        assertEquals(miniRect, miniSpec.sourceRect)
    }

    @Test
    fun `停止中やショート画面や自動PiP無効時はautoEnterがfalseでsourceRectがnullになる`() {
        val pausedSpec = PipAutoEnterPolicy.resolveSpec(
            isShortsActive = false,
            isPlaying = false,
            isAutoEnterPip = true,
            displayMode = PlayerDisplayMode.EXPANDED,
            isPortraitVideo = true,
            mainRect = mainRect,
            miniRect = miniRect,
        )
        assertFalse(pausedSpec.autoEnterEnabled)
        assertEquals(9 to 16, pausedSpec.aspectRatioWidth to pausedSpec.aspectRatioHeight)
        assertNull(pausedSpec.sourceRect)

        val shortsSpec = PipAutoEnterPolicy.resolveSpec(
            isShortsActive = true,
            isPlaying = true,
            isAutoEnterPip = true,
            displayMode = PlayerDisplayMode.MINI,
            isPortraitVideo = false,
            mainRect = mainRect,
            miniRect = miniRect,
        )
        assertFalse(shortsSpec.autoEnterEnabled)
        assertNull(shortsSpec.sourceRect)
    }

    @Test
    fun `幅高さが0以下または完全に画面外の不正矩形はnullへフォールバックする`() {
        val zeroSize = PipRect(left = 100, top = 100, right = 100, bottom = 300)
        val negativeSize = PipRect(left = 200, top = 100, right = 100, bottom = 300)
        val offscreen = PipRect(left = -500, top = -300, right = 0, bottom = -10)

        for (invalid in listOf(zeroSize, negativeSize, offscreen)) {
            val spec = PipAutoEnterPolicy.resolveSpec(
                isShortsActive = false,
                isPlaying = true,
                isAutoEnterPip = true,
                displayMode = PlayerDisplayMode.EXPANDED,
                isPortraitVideo = false,
                mainRect = invalid,
                miniRect = miniRect,
            )
            assertTrue(spec.autoEnterEnabled)
            assertNull(spec.sourceRect)
        }
    }

    @Test
    fun `許容誤差以内の矩形揺れと無効状態の矩形変化は同等スペックとしてIPC抑止できる`() {
        val base = PipAutoEnterSpec(true, 16, 9, mainRect)
        val subpixelJitter = PipAutoEnterSpec(true, 16, 9, PipRect(1, 122, 1079, 728))
        val largeMove = PipAutoEnterSpec(true, 16, 9, PipRect(20, 120, 1100, 728))

        assertTrue(base.isEquivalentTo(subpixelJitter))
        assertFalse(base.isEquivalentTo(largeMove))

        val disabledA = PipAutoEnterSpec(false, 16, 9, null)
        val disabledB = PipAutoEnterSpec(false, 16, 9, mainRect)
        assertTrue(disabledA.isEquivalentTo(disabledB))

        // autoEnterEnabled == false の間でも、PiP アクションアイコン追従のため isPlaying / isControlActive の変化は別スペック扱いとなる。
        val pausedDisabled = PipAutoEnterSpec(false, 16, 9, null, isPlaying = false)
        val playingDisabled = PipAutoEnterSpec(false, 16, 9, null, isPlaying = true)
        val bufferingPausedDisabled = PipAutoEnterSpec(false, 16, 9, null, isPlaying = false, isControlActive = false)
        val bufferingActiveDisabled = PipAutoEnterSpec(false, 16, 9, null, isPlaying = false, isControlActive = true)
        assertFalse(pausedDisabled.isEquivalentTo(playingDisabled))
        assertFalse(bufferingPausedDisabled.isEquivalentTo(bufferingActiveDisabled))
    }

    @Test
    fun `バッファ中のisControlActiveはPiP操作アイコンに反映されつつ自動PiP突入判定へは干渉しない`() {
        val bufferingActiveSpec = PipAutoEnterPolicy.resolveSpec(
            isShortsActive = false,
            isPlaying = false,
            isAutoEnterPip = true,
            displayMode = PlayerDisplayMode.EXPANDED,
            isPortraitVideo = false,
            mainRect = mainRect,
            miniRect = miniRect,
            isControlActive = true,
        )
        assertFalse(bufferingActiveSpec.autoEnterEnabled)
        assertTrue(bufferingActiveSpec.isControlActive)
        assertNull(bufferingActiveSpec.sourceRect)
    }

    @Test
    fun `PiPコントロールボタンは再生状態と上限数に応じて重複しないrequestCodeで組み立てられる`() {
        val playingButtons = PipRemoteActions.resolveControlButtons(isPlaying = true, maxActions = 3)
        assertEquals(
            listOf(PipControlButton.REWIND_10S, PipControlButton.PAUSE, PipControlButton.FORWARD_10S),
            playingButtons,
        )

        val pausedButtons = PipRemoteActions.resolveControlButtons(isPlaying = false, maxActions = 3)
        assertEquals(
            listOf(PipControlButton.REWIND_10S, PipControlButton.PLAY, PipControlButton.FORWARD_10S),
            pausedButtons,
        )
        assertTrue(PipControlButton.PLAY.requestCode != PipControlButton.PAUSE.requestCode)

        val compactButtons = PipRemoteActions.resolveControlButtons(isPlaying = true, maxActions = 2)
        assertEquals(listOf(PipControlButton.PAUSE), compactButtons)
        assertTrue(PipRemoteActions.resolveControlButtons(isPlaying = true, maxActions = 0).isEmpty())
    }
}
