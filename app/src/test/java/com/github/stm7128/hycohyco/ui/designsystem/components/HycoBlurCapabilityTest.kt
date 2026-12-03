package com.github.stm7128.hycohyco.ui.designsystem.components

import android.os.Build
import androidx.compose.ui.graphics.Color
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoColorScheme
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

    @Test
    fun `AMOLED 有効時はクローム基準色が漆黒になり通常ダーク時は surface を返す`() {
        val base = HycoColorScheme(
            primary = Color(0xFF007AFF),
            background = Color(0xFF181818),
            onBackground = Color.White,
            onBackgroundVariant = Color.Gray,
            surface = Color(0xFF222222),
            onSurface = Color.White,
            onSurfaceVariant = Color.Gray,
            surfaceContainer = Color(0xFF2A2A2A),
            outline = Color.DarkGray,
            error = Color.Red,
        )
        assertEquals(Color(0xFF222222), resolveChromeSurfaceBaseColor(base))
        assertEquals(
            Color.Black,
            resolveChromeSurfaceBaseColor(base.copy(background = Color.Black, surface = Color(0xFF101010)))
        )
    }
}
