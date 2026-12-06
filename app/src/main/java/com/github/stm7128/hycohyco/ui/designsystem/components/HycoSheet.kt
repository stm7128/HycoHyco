package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * デュアル・デザインシステム対応共通モーダルボトムシート（単一ウィンドウ・常駐 `visible` 契約）。
 *
 * 呼び出し元では `if (visible)` で条件アンマウントせず、[visible] を直接渡す。
 * HyperOS モード時は Miuix 純正の `OverlayBottomSheet`（`BottomSheetDefaults.backgroundColor()` 等の
 * デフォルト配色・ドラッグハンドル・タイトルバー）を用いてルート [HycoOverlayHost] へ描画する。
 *
 * @param visible シートの表示状態
 * @param onDismissRequest ユーザー操作による閉じ要求
 * @param onDismissFinished 閉鎖アニメーション完了時の通知
 * @param modifier コンテンツ装飾用修飾子
 * @param title 任意のシート見出し文字列（null の場合はヘッダを表示しない）
 * @param allowPartialExpand true かつ title == null の場合、中間高さ停止付き 2 段階シートとして動作する
 * @param startAction タイトル左側のアクション（null かつ title != null & showCloseButton 時、既定の閉じるボタンを表示）
 * @param endAction タイトル右側のアクション
 * @param showCloseButton title != null かつ startAction == null のとき自動で閉じるボタンを置くか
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
    allowPartialExpand: Boolean = false,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    showCloseButton: Boolean = true,
    content: @Composable () -> Unit
) {
    TrackOverlayPresence(visible = visible)
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            if (allowPartialExpand && title == null) {
                HyperOsTwoStageBottomSheet(
                    visible = visible,
                    onDismissRequest = onDismissRequest,
                    onDismissFinished = onDismissFinished,
                    modifier = modifier,
                    content = content
                )
            } else {
                val resolvedStartAction: (@Composable () -> Unit)? = startAction ?: if (title != null && showCloseButton) {
                    {
                        MiuixIconButton(onClick = onDismissRequest) {
                            MiuixIcon(
                                imageVector = MiuixIcons.Close,
                                contentDescription = "閉じる",
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                    }
                } else null

                OverlayBottomSheet(
                    show = visible,
                    modifier = modifier,
                    title = title,
                    startAction = resolvedStartAction,
                    endAction = endAction,
                    onDismissRequest = onDismissRequest,
                    onDismissFinished = onDismissFinished,
                    defaultWindowInsetsPadding = false,
                    renderInRootScaffold = true
                ) {
                    CompositionLocalProvider(LocalInOverlaySheet provides true) {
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

        AppThemeMode.MATERIAL_YOU -> {
            MaterialOverlayDismissObserver(
                visible = visible,
                onDismissFinished = onDismissFinished
            )
            if (visible) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = !allowPartialExpand)
                ModalBottomSheet(
                    onDismissRequest = onDismissRequest,
                    sheetState = sheetState,
                    modifier = modifier,
                    containerColor = HycoTheme.colors.surface,
                    contentColor = HycoTheme.colors.onSurface,
                    scrimColor = if (allowPartialExpand) {
                        Color.Black.copy(alpha = 0.22f)
                    } else {
                        BottomSheetDefaults.ScrimColor
                    }
                ) {
                    CompositionLocalProvider(LocalInOverlaySheet provides true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .imePadding()
                                .navigationBarsPadding()
                        ) {
                            if (title != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 2.dp)
                                ) {
                                    Box(modifier = Modifier.align(Alignment.CenterStart)) {
                                        if (startAction != null) {
                                            startAction()
                                        } else if (showCloseButton) {
                                            MaterialIconButton(onClick = onDismissRequest) {
                                                MaterialIcon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "閉じる"
                                                )
                                            }
                                        }
                                    }
                                    MaterialText(
                                        text = title,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .padding(horizontal = 48.dp)
                                    )
                                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                                        endAction?.invoke()
                                    }
                                }
                            }
                            SurfaceContentColorBridge(content)
                        }
                    }
                }
            }
        }
    }
}
