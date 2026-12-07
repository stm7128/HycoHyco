package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalIsDarkTheme
import androidx.compose.material3.Card as MaterialCard
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * デュアル・デザインシステム対応共通カードコンポーネント
 *
 * HyperOS モード時は Miuix のスクワークル・角丸カードを描画し、
 * Material You モード時は Material 3 の Elevated/Filled カードを描画する。
 *
 * @param modifier 修飾子
 * @param onClick クリック時のコールバック（null の場合はクリック不可）
 * @param cornerRadius 角丸の半径 (dp)
 * @param content カード内部のコンテンツ
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HycoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    cornerRadius: Dp = 16.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val themeMode = LocalAppThemeMode.current
    val onSurfaceColor = HycoTheme.colors.onSurface
    val haptic = LocalHapticFeedback.current
    val longClickWithHaptic: (() -> Unit)? = if (enabled && onLongClick != null) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongClick()
        }
    } else {
        null
    }

    CompositionLocalProvider(
        LocalContentColor provides onSurfaceColor,
        MiuixLocalContentColor provides onSurfaceColor
    ) {
        when (themeMode) {
            AppThemeMode.HYPER_OS -> {
                val inSheet = LocalInOverlaySheet.current
                val cardColors = if (inSheet) {
                    val container = if (LocalIsDarkTheme.current) {
                        MiuixTheme.colorScheme.surfaceContainerHighest
                    } else {
                        MiuixTheme.colorScheme.surface
                    }
                    MiuixCardDefaults.defaultColors(color = container)
                } else {
                    MiuixCardDefaults.defaultColors()
                }
                MiuixCard(
                    modifier = modifier.fillMaxWidth(),
                    cornerRadius = if (cornerRadius == 16.dp) 18.dp else cornerRadius,
                    colors = cardColors,
                    onClick = if (enabled) onClick else null,
                    onLongPress = longClickWithHaptic
                ) {
                    Box(
                        modifier = Modifier.padding(contentPadding),
                        content = content
                    )
                }
            }

            AppThemeMode.MATERIAL_YOU -> {
                val cardShape = RoundedCornerShape(cornerRadius)
                val cardColors = CardDefaults.cardColors(
                    containerColor = if (LocalInOverlaySheet.current) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    }
                )
                val cardElevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                val cardContent: @Composable ColumnScope.() -> Unit = {
                    Box(modifier = Modifier.padding(contentPadding), content = content)
                }
                if (longClickWithHaptic != null) {
                    MaterialCard(
                        modifier = modifier.fillMaxWidth(),
                        shape = cardShape,
                        colors = cardColors,
                        elevation = cardElevation
                    ) {
                        val latestLongClick = rememberUpdatedState(longClickWithHaptic)
                        val interaction = if (onClick != null) {
                            Modifier.combinedClickable(onClick = onClick, onLongClick = longClickWithHaptic)
                        } else {
                            Modifier.pointerInput(Unit) {
                                detectTapGestures(onLongPress = { latestLongClick.value() })
                            }.semantics {
                                this.onLongClick(action = {
                                    latestLongClick.value()
                                    true
                                })
                            }
                        }
                        Box(Modifier.fillMaxWidth().then(interaction).padding(contentPadding), content = content)
                    }
                } else if (onClick != null) {
                    MaterialCard(
                        modifier = modifier.fillMaxWidth(),
                        onClick = onClick,
                        enabled = enabled,
                        shape = cardShape,
                        colors = cardColors,
                        elevation = cardElevation,
                        content = cardContent
                    )
                } else {
                    MaterialCard(
                        modifier = modifier.fillMaxWidth(),
                        shape = cardShape,
                        colors = cardColors,
                        elevation = cardElevation,
                        content = cardContent
                    )
                }
            }
        }
    }
}
