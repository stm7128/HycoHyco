package com.github.stm7128.hycohyco.ui.designsystem

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * HyperOS / Material You カラースキーム生成 (`createHycoColorScheme`, `createEffectiveM3Scheme`) の単体テスト。
 *
 * 注意: Miuix `0.9.4` アーティファクトは JVM class version 65 (JDK 21) でビルドされているため、
 * JDK 17 上の JVM 単体テストでは Miuix ランタイム (`createMiuixDarkColors` 等) を直接ロードせず、
 * 純粋 Kotlin/Compose ロール変換のみを検証する。
 */
class HycoThemeColorsTest {

    @Test
    fun `HycoColorSchemeのHyperOSダークは黒背景と242424サーフェスを提供する`() {
        val scheme = createHycoColorScheme(
            isHyperOs = true,
            isDark = true,
            m3ColorScheme = darkColorScheme()
        )
        assertEquals(Color.Black, scheme.background)
        assertEquals(Color(0xFF242424), scheme.surface)
        assertEquals(Color(0xFF2E2E30), scheme.surfaceContainer)
        assertEquals(Color(0xFF404040), scheme.outline)
        assertNotEquals(scheme.background, scheme.surface)
        assertNotEquals(scheme.surface, scheme.surfaceContainer)
        assertEquals(HyperOsPrimaryBlue, scheme.primary)
    }

    @Test
    fun `HycoColorSchemeのHyperOSライトはF7F7F7背景と白サーフェスを提供する`() {
        val scheme = createHycoColorScheme(
            isHyperOs = true,
            isDark = false,
            m3ColorScheme = lightColorScheme()
        )
        assertEquals(Color(0xFFF7F7F7), scheme.background)
        assertEquals(Color.White, scheme.surface)
        assertEquals(Color(0xFFF2F2F7), scheme.surfaceContainer)
        assertEquals(Color(0xFFD9D9D9), scheme.outline)
        assertNotEquals(scheme.surface, scheme.surfaceContainer)
    }

    @Test
    fun `HyperOSのM3ブリッジ配色はプライマリとサーフェス階調を一貫して引き継ぐ`() {
        val baseDark = darkColorScheme()
        val hycoDark = createHycoColorScheme(
            isHyperOs = true,
            isDark = true,
            m3ColorScheme = baseDark
        )
        val bridged = createEffectiveM3Scheme(
            isHyperOs = true,
            isDark = true,
            m3ColorScheme = baseDark,
            hycoColorScheme = hycoDark
        )
        assertEquals(hycoDark.primary, bridged.primary)
        assertEquals(hycoDark.background, bridged.background)
        assertEquals(hycoDark.surface, bridged.surface)
        assertEquals(hycoDark.surfaceContainer, bridged.surfaceContainer)
        assertEquals(hycoDark.primary, bridged.surfaceTint)
        assertEquals(hycoDark.background, bridged.surfaceContainerLowest)

        val hycoLight = createHycoColorScheme(
            isHyperOs = true,
            isDark = false,
            m3ColorScheme = lightColorScheme()
        )
        val bridgedLight = createEffectiveM3Scheme(
            isHyperOs = true,
            isDark = false,
            m3ColorScheme = lightColorScheme(),
            hycoColorScheme = hycoLight
        )
        assertEquals(Color(0xFF004999), bridgedLight.onPrimaryContainer)
        assertNotEquals(hycoLight.primary, bridgedLight.onPrimaryContainer)
    }

    @Test
    fun `MaterialYouダークのonPrimaryはM3カラースキームから引き継がれHyperOSは常に白になる`() {
        val customM3Dark = darkColorScheme(
            primary = Color(0xFFD0BCFF),
            onPrimary = Color(0xFF381E72),
            background = Color(0xFF141218),
            surface = Color(0xFF141218),
            surfaceContainer = Color(0xFF211F26)
        )
        val materialYouScheme = createHycoColorScheme(
            isHyperOs = false,
            isDark = true,
            m3ColorScheme = customM3Dark
        )
        assertEquals(Color(0xFFD0BCFF), materialYouScheme.primary)
        assertEquals(Color(0xFF381E72), materialYouScheme.onPrimary)

        val hyperOsDarkScheme = createHycoColorScheme(
            isHyperOs = true,
            isDark = true,
            m3ColorScheme = customM3Dark
        )
        assertEquals(Color.White, hyperOsDarkScheme.onPrimary)
    }

    @Test
    fun `HyperOS塗りボタンとエラー通常文字は明暗ともにWCAG_AAの4_5対1以上を満たす`() {
        assertTrue(contrastRatio(Color.White, HyperOsFilledButtonBlue) >= 4.5)
        assertTrue(contrastRatio(Color.White, HyperOsFilledButtonDestructiveRed) >= 4.5)

        val lightScheme = createHycoColorScheme(
            isHyperOs = true,
            isDark = false,
            m3ColorScheme = lightColorScheme()
        )
        assertTrue(contrastRatio(lightScheme.error, lightScheme.surface) >= 4.5)
        assertTrue(contrastRatio(lightScheme.error, lightScheme.background) >= 4.5)

        val darkScheme = createHycoColorScheme(
            isHyperOs = true,
            isDark = true,
            m3ColorScheme = darkColorScheme()
        )
        assertTrue(contrastRatio(darkScheme.error, darkScheme.surface) >= 4.5)
        assertTrue(contrastRatio(darkScheme.error, darkScheme.background) >= 4.5)
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val brighter = max(l1, l2)
        val darker = min(l1, l2)
        return (brighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }
}
