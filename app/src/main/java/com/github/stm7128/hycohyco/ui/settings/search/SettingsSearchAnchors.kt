package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * スクロール対象コンテナ先頭からの相対 Y 座標を `0..maxScrollPx` に安全に丸める純粋関数。
 */
internal fun computeSettingsScrollTargetPx(
    anchorTopPx: Float,
    maxScrollPx: Int,
): Int {
    if (maxScrollPx <= 0 || !anchorTopPx.isFinite()) return 0
    return anchorTopPx.roundToInt().coerceIn(0, maxScrollPx)
}

/**
 * レイアウト変化後の1回限りの位置補正が必要か判定する純粋関数。
 */
internal fun shouldApplyCorrectionPass(
    initialTargetPx: Int,
    currentTargetPx: Int,
    tolerancePx: Int = 2,
): Boolean = abs(currentTargetPx - initialTargetPx) > tolerancePx

/**
 * 設定画面の非スクロール基準コンテナと各設定項目の座標を保持するレジストリ。
 * スクロール中に StateFlow を更新せず、移動時のみ相対 Y 座標を解決する。
 */
class SettingsAnchorRegistry {
    private class Registration(
        val token: Any,
        val coordinates: LayoutCoordinates,
    )

    private var containerRegistration: Registration? = null
    private val registrations = mutableMapOf<SettingsSearchTarget, Registration>()

    fun registerContainer(token: Any, coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            containerRegistration = Registration(token, coordinates)
        }
    }

    fun unregisterContainer(token: Any) {
        if (containerRegistration?.token === token) {
            containerRegistration = null
        }
    }

    fun register(target: SettingsSearchTarget, token: Any, coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            registrations[target] = Registration(token, coordinates)
        }
    }

    fun unregister(target: SettingsSearchTarget, token: Any) {
        if (registrations[target]?.token === token) {
            registrations.remove(target)
        }
    }

    fun hasAnchor(target: SettingsSearchTarget): Boolean =
        registrations[target]?.coordinates?.isAttached == true

    fun resolveTargetYPx(target: SettingsSearchTarget): Float? {
        val container = containerRegistration?.coordinates ?: return null
        val targetCoords = registrations[target]?.coordinates ?: return null
        if (!container.isAttached || !targetCoords.isAttached) return null
        return container.localPositionOf(targetCoords, Offset.Zero).y
    }
}

val LocalSettingsAnchorRegistry = compositionLocalOf<SettingsAnchorRegistry?> { null }
val LocalSettingsHighlightTarget = compositionLocalOf<SettingsSearchTarget?> { null }

/**
 * 基準コンテナ（スクロールする Column の内側）に付与する修飾子。
 */
fun Modifier.settingsSearchContainer(registry: SettingsAnchorRegistry): Modifier = composed {
    val token = remember { Any() }
    DisposableEffect(registry, token) {
        onDispose { registry.unregisterContainer(token) }
    }
    this.onGloballyPositioned { coordinates ->
        registry.registerContainer(token, coordinates)
    }
}

/**
 * 見出しまたは設定行の先頭に安定 ID アンカーと一時強調描画を接続する修飾子。
 * 文字・有効状態・レイアウト寸法を変更せず、移動先のみテーマ色で短時間強調する。
 */
fun Modifier.settingsSearchAnchor(
    target: SettingsSearchTarget,
    cornerRadius: Dp = 12.dp,
): Modifier = composed {
    val registry = LocalSettingsAnchorRegistry.current
    val highlighted = LocalSettingsHighlightTarget.current == target
    val highlightColor = HycoTheme.colors.primary
    val highlightAlpha by animateFloatAsState(
        targetValue = if (highlighted) 1f else 0f,
        animationSpec = tween(durationMillis = if (highlighted) 180 else 280),
        label = "settings_anchor_highlight",
    )
    val token = remember { Any() }

    DisposableEffect(registry, target, token) {
        onDispose { registry?.unregister(target, token) }
    }

    this
        .testTag(settingsAnchorTestTag(target))
        .onGloballyPositioned { coordinates ->
            registry?.register(target, token, coordinates)
        }
        .drawWithContent {
            drawContent()
            if (highlightAlpha > 0.01f) {
                val radiusPx = cornerRadius.toPx()
                drawRoundRect(
                    color = highlightColor.copy(alpha = 0.16f * highlightAlpha),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
                drawRoundRect(
                    color = highlightColor.copy(alpha = 0.55f * highlightAlpha),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }
}

/**
 * UI テストで検索結果と実際の設定行を明確に区別するためのテストタグ。
 */
fun settingsAnchorTestTag(target: SettingsSearchTarget): String =
    "settings_anchor_${target.anchorKey}"
