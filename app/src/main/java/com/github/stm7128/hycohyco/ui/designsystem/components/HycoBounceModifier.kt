package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * 物理スプリング・バウンス押下アニメーション Modifier
 *
 * タップ押下中にわずかに縮小 (0.96f) し、指を離した瞬間にバネの心地よい物理挙動で元に戻る。
 * Xiaomi HyperOS / M3 Expressive ライクな極上の触感を提供する。
 *
 * @param enabled クリックおよびアニメーションが有効かどうか
 * @param pressedScale 押下時の最小スケール (デフォルト: 0.96f)
 * @param onClick タップ時コールバック
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.hycoBounceClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "hycoBounceScale"
    )

    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null, // リップルとバウンスの二重演出を防ぐためカスタムインジケーション
            enabled = enabled,
            onClick = onClick,
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongClick()
            }
        )
    } else {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null, // リップルとバウンスの二重演出を防ぐためカスタムインジケーション
            enabled = enabled,
            onClick = onClick
        )
    }

    this
        .scale(scale)
        .then(clickModifier)
}
