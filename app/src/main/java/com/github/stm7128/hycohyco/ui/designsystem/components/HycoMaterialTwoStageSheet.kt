package com.github.stm7128.hycohyco.ui.designsystem.components

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalIsDarkTheme

/**
 * Material You モード用の自由高さ調整ボトムシート。
 *
 * HyperOS 版 [HyperOsTwoStageBottomSheet] と同じ [TwoStageSheetBody] を用いて、
 * 「バー操作のみで高さ上下・リスト本体の上スクロールではシートが上がらない・動画視認できる薄め暗幕・閉鎖アニメ完了通知」を実現する。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaterialTwoStageBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var isMounted by remember { mutableStateOf(visible) }
    val transitionState = remember { MutableTransitionState(false) }
    val dimAlphaState = remember { mutableFloatStateOf(BASE_PARTIAL_DIM_ALPHA) }

    LaunchedEffect(visible) {
        if (visible) {
            isMounted = true
            transitionState.targetState = true
        } else if (isMounted) {
            transitionState.targetState = false
        }
    }

    LaunchedEffect(visible, isMounted, transitionState.isIdle, transitionState.currentState) {
        if (!visible && isMounted && transitionState.isIdle && !transitionState.currentState) {
            isMounted = false
            onDismissFinished()
        }
    }

    if (!isMounted) return

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val view = LocalView.current
        val isDark = LocalIsDarkTheme.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlphaState.floatValue))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissRequest,
                        )
                )
            }

            AnimatedVisibility(
                visibleState = transitionState,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
            ) {
                TwoStageSheetBody(
                    visible = visible,
                    onDismissRequest = onDismissRequest,
                    dimAlphaState = dimAlphaState,
                    cornerRadius = 28.dp,
                    containerColor = BottomSheetDefaults.ContainerColor,
                    contentColor = HycoTheme.colors.onSurface,
                    dragHandleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    isMiuix = false,
                    includeScrimClickLayer = false,
                    modifier = modifier,
                    title = title,
                    startAction = startAction,
                    endAction = endAction,
                    content = content,
                )
            }
        }
    }
}
