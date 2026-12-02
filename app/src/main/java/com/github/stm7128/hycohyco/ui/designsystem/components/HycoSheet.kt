package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet

/**
 * デュアル・デザインシステム対応共通モーダルボトムシート（単一ウィンドウ・常駐 `visible` 契約）。
 *
 * 呼び出し元では `if (visible)` で条件アンマウントせず、[visible] を直接渡す。
 * HyperOS モード時は `OverlayBottomSheet(renderInRootScaffold = true, defaultWindowInsetsPadding = false)` を用いて
 * ルートの [HycoOverlayHost] 上へ描画し、IME とナビゲーションバーのインセットを確保する。
 *
 * @param visible シートの表示状態
 * @param onDismissRequest ユーザー操作による閉じ要求
 * @param onDismissFinished 閉鎖アニメーション完了時の通知
 * @param modifier コンテンツ装飾用修飾子
 * @param title 任意のシート見出し文字列（null の場合はヘッダを表示しない）
 * @param content シート内部コンテンツ
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HycoModalBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable () -> Unit
) {
    TrackOverlayPresence(visible = visible)
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            OverlayBottomSheet(
                show = visible,
                modifier = modifier,
                title = title,
                backgroundColor = HycoTheme.colors.surface,
                onDismissRequest = onDismissRequest,
                onDismissFinished = onDismissFinished,
                defaultWindowInsetsPadding = false,
                renderInRootScaffold = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .navigationBarsPadding()
                ) {
                    SurfaceContentColorBridge(content)
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialOverlayDismissObserver(
                visible = visible,
                onDismissFinished = onDismissFinished
            )
            if (visible) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = onDismissRequest,
                    sheetState = sheetState,
                    modifier = modifier,
                    containerColor = HycoTheme.colors.surface,
                    contentColor = HycoTheme.colors.onSurface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                    ) {
                        SurfaceContentColorBridge(content)
                    }
                }
            }
        }
    }
}
