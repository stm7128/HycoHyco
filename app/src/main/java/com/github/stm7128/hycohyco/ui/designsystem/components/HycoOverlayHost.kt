package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoDarkThemeScope
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils

internal class OverlayPresenceRegistry {
    private val counts = mutableStateMapOf<Any, Int>()

    fun register(tag: Any) {
        counts[tag] = (counts[tag] ?: 0) + 1
    }

    fun unregister(tag: Any) {
        val next = (counts[tag] ?: 0) - 1
        if (next <= 0) counts.remove(tag) else counts[tag] = next
    }

    fun hasOtherThan(excludingTag: Any): Boolean =
        counts.any { (tag, count) -> tag !== excludingTag && count > 0 }
}

internal val LocalOverlayCount = staticCompositionLocalOf<MutableIntState?> { null }
internal val LocalOverlayPresenceRegistry = staticCompositionLocalOf<OverlayPresenceRegistry?> { null }
internal val LocalInOverlaySheet = staticCompositionLocalOf { false }

/**
 * 指定した [excludingTag] 以外のオーバーレイが現在表示中（または閉鎖アニメ中）かを返す。
 * 件数の引き算ではなくタグの同一性で自分自身を除外する。
 */
@Composable
fun rememberHasOtherActiveOverlay(excludingTag: Any): Boolean =
    LocalOverlayPresenceRegistry.current?.hasOtherThan(excludingTag) == true

/**
 * Activity 単一ウィンドウ上で全シート・ダイアログをルート描画するオーバーレイホスト。
 *
 * Miuix `0.9.4` では `LocalPopupStates` / `LocalRootPopupStates` がライブラリ内部可視性のため、
 * 最上位で無条件に透明なルート `MiuixScaffold` を 1 つ配置して `popupHost` を占有する。
 * 配下の `HycoScaffold(popupHost = {})` や `FloatingMiniPlayer`・補助オーバーレイ内から
 * `renderInRootScaffold = true` で開かれた全 `OverlayBottomSheet` / `OverlayDialog` は
 * 自動的にこの最前面 `MiuixPopupHost()` へ描画される。
 *
 * テーマ切替時のコンポジションツリー維持のため、Material You モードでも同一 `content` 構造を保つ。
 *
 * @param isFullscreen 全画面再生中か（最前面オーバーレイへ `HycoDarkThemeScope` を伝搬）
 * @param modifier 修飾子
 * @param content 展開中オーバーレイ有無 (`hasActiveOverlay`) を受け取るルート画面コンテンツ
 */
@Composable
fun HycoOverlayHost(
    modifier: Modifier = Modifier,
    isFullscreen: Boolean = false,
    content: @Composable (hasActiveOverlay: Boolean) -> Unit
) {
    val overlayCount = remember { mutableIntStateOf(0) }
    val overlayRegistry = remember { OverlayPresenceRegistry() }
    val hasActiveOverlay = overlayCount.intValue > 0

    CompositionLocalProvider(
        LocalOverlayCount provides overlayCount,
        LocalOverlayPresenceRegistry provides overlayRegistry,
    ) {
        MiuixScaffold(
            modifier = modifier,
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            popupHost = {
                HycoDarkThemeScope(enabled = isFullscreen) {
                    if (LocalAppThemeMode.current == AppThemeMode.HYPER_OS) {
                        MiuixPopupUtils.MiuixPopupHost()
                    }
                }
            }
        ) { _ ->
            content(hasActiveOverlay)
        }
    }
}

/**
 * [HycoAnimatedOverlaySlot] が保持する純粋状態スナップショット（JVM 単体テスト可能）。
 */
internal data class OverlaySlotSnapshot<T : Any>(
    val visible: Boolean = false,
    val retainedItem: T? = null
)

internal fun <T : Any> reduceOverlaySlotOnTarget(
    current: OverlaySlotSnapshot<T>,
    targetState: T?
): OverlaySlotSnapshot<T> = if (targetState != null) {
    OverlaySlotSnapshot(visible = true, retainedItem = targetState)
} else if (current.visible) {
    current.copy(visible = false)
} else {
    current
}

internal fun <T : Any> reduceOverlaySlotOnDismissFinished(
    current: OverlaySlotSnapshot<T>,
    currentTargetState: T?
): OverlaySlotSnapshot<T> = if (currentTargetState != null) {
    OverlaySlotSnapshot(visible = true, retainedItem = currentTargetState)
} else {
    OverlaySlotSnapshot(visible = false, retainedItem = null)
}

/**
 * Nullable な選択対象（`openedUserId` 等）を閉鎖アニメーション完了まで保持する汎用スロット。
 */
@Composable
fun <T : Any> HycoAnimatedOverlaySlot(
    targetState: T?,
    content: @Composable (visible: Boolean, item: T, onDismissFinished: () -> Unit) -> Unit
) {
    var snapshot by remember { mutableStateOf(OverlaySlotSnapshot<T>()) }
    val latestTarget by rememberUpdatedState(targetState)

    SideEffect {
        val next = reduceOverlaySlotOnTarget(snapshot, targetState)
        if (next != snapshot) {
            snapshot = next
        }
    }

    val activeItem = targetState ?: snapshot.retainedItem
    val isVisible = targetState != null

    if (activeItem != null) {
        content(isVisible, activeItem) {
            snapshot = reduceOverlaySlotOnDismissFinished(snapshot, latestTarget)
        }
    }
}

@Composable
internal fun TrackOverlayPresence(visible: Boolean, tag: Any? = null) {
    val counter = LocalOverlayCount.current
    val registry = LocalOverlayPresenceRegistry.current
    val fallbackTag = remember { Any() }
    val resolvedTag = tag ?: fallbackTag
    DisposableEffect(counter, registry, visible, resolvedTag) {
        if (visible) {
            counter?.let { it.intValue += 1 }
            registry?.register(resolvedTag)
        }
        onDispose {
            if (visible) {
                counter?.let { it.intValue = (it.intValue - 1).coerceAtLeast(0) }
                registry?.unregister(resolvedTag)
            }
        }
    }
}

@Composable
internal fun MaterialOverlayDismissObserver(
    visible: Boolean,
    onDismissFinished: () -> Unit
) {
    var wasVisible by remember { mutableStateOf(visible) }
    val latestOnDismissFinished by rememberUpdatedState(onDismissFinished)

    SideEffect {
        if (visible) {
            wasVisible = true
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            wasVisible = true
        } else if (wasVisible) {
            wasVisible = false
            latestOnDismissFinished()
        }
    }
}

@Composable
internal fun SurfaceContentColorBridge(
    content: @Composable () -> Unit
) {
    val onSurfaceColor = HycoTheme.colors.onSurface
    CompositionLocalProvider(
        LocalContentColor provides onSurfaceColor,
        MiuixLocalContentColor provides onSurfaceColor,
        content = content
    )
}
