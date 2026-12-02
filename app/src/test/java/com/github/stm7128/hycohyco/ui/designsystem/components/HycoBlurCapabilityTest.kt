package com.github.stm7128.hycohyco.ui.designsystem.components

import android.os.Build
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `resolveChromeBlurMode` の API レベル・テーマ・遮蔽状態の境界テスト
 */
class HycoBlurCapabilityTest {

    @Test
    fun `API 33以上 HyperOS 有効 非遮蔽のとき LIVE_MIUIX_BLUR を返す`() {
        val mode = resolveChromeBlurMode(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            themeMode = AppThemeMode.HYPER_OS,
            isBlurEnabled = true,
            isChromeOccluded = false
        )
        assertEquals(HycoChromeBlurMode.LIVE_MIUIX_BLUR, mode)
    }

    @Test
    fun `API 32以下 HyperOS 有効 非遮蔽のとき TRANSLUCENT_FALLBACK を返す`() {
        val mode = resolveChromeBlurMode(
            sdkInt = Build.VERSION_CODES.S_V2,
            themeMode = AppThemeMode.HYPER_OS,
            isBlurEnabled = true,
            isChromeOccluded = false
        )
        assertEquals(HycoChromeBlurMode.TRANSLUCENT_FALLBACK, mode)
    }

    @Test
    fun `遮蔽中や無効やMaterial Youのとき SOLID を返す`() {
        assertEquals(
            HycoChromeBlurMode.SOLID,
            resolveChromeBlurMode(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                themeMode = AppThemeMode.HYPER_OS,
                isBlurEnabled = true,
                isChromeOccluded = true
            )
        )
        assertEquals(
            HycoChromeBlurMode.SOLID,
            resolveChromeBlurMode(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                themeMode = AppThemeMode.HYPER_OS,
                isBlurEnabled = false,
                isChromeOccluded = false
            )
        )
        assertEquals(
            HycoChromeBlurMode.SOLID,
            resolveChromeBlurMode(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                themeMode = AppThemeMode.MATERIAL_YOU,
                isBlurEnabled = true,
                isChromeOccluded = false
            )
        )
    }
}
