package com.github.stm7128.hycohyco.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PipHelper] の自動 PiP 遷移判定およびアスペクト比解決の単体テスト
 */
class PipHelperTest {

    @Test
    fun `展開モードとミニプレイヤーモードの両方で再生中かつ自動PiP有効ならtrueを返す`() {
        assertTrue(
            PipHelper.shouldAutoEnterPip(
                isShortsActive = false,
                isPlaying = true,
                isAutoEnterPip = true,
                displayMode = PlayerDisplayMode.EXPANDED,
            )
        )
        assertTrue(
            PipHelper.shouldAutoEnterPip(
                isShortsActive = false,
                isPlaying = true,
                isAutoEnterPip = true,
                displayMode = PlayerDisplayMode.MINI,
            )
        )
    }

    @Test
    fun `非表示・ショート表示中・停止中・自動PiP無効時はfalseを返す`() {
        assertFalse(
            PipHelper.shouldAutoEnterPip(
                isShortsActive = false,
                isPlaying = true,
                isAutoEnterPip = true,
                displayMode = PlayerDisplayMode.HIDDEN,
            )
        )
        assertFalse(
            PipHelper.shouldAutoEnterPip(
                isShortsActive = true,
                isPlaying = true,
                isAutoEnterPip = true,
                displayMode = PlayerDisplayMode.MINI,
            )
        )
        assertFalse(
            PipHelper.shouldAutoEnterPip(
                isShortsActive = false,
                isPlaying = false,
                isAutoEnterPip = true,
                displayMode = PlayerDisplayMode.MINI,
            )
        )
        assertFalse(
            PipHelper.shouldAutoEnterPip(
                isShortsActive = false,
                isPlaying = true,
                isAutoEnterPip = false,
                displayMode = PlayerDisplayMode.EXPANDED,
            )
        )
    }

    @Test
    fun `動画の向きに応じたPiPアスペクト比を返す`() {
        assertEquals(9 to 16, PipHelper.resolvePipAspectRatio(isPortraitVideo = true))
        assertEquals(16 to 9, PipHelper.resolvePipAspectRatio(isPortraitVideo = false))
    }
}
