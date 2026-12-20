package com.github.stm7128.hycohyco.ui.designsystem.components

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
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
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
 * @param allowPartialExpand true の場合、title の有無を問わず動画視認・自由高さ調整シートとして動作する
 * @param startAction タイトル左側のアクション（null かつ title != null & showCloseButton 時、既定の閉じるボタンを表示）
 * @param endAction タイトル右側のアクション
 * @param showCloseButton title != null かつ startAction == null のとき自動で閉じるボタンを置くか
 * @param allowDismiss スワイプ・外側タップ・閉じるボタン等による閉鎖を許可するか
 * @param content シート内部コンテンツ
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HycoModalBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    title: String? = null,
    allowPartialExpand: Boolean = false,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    showCloseButton: Boolean = true,
    allowDismiss: Boolean = true,
    overlayTag: Any? = null,
    content: @Composable () -> Unit
) {
    val latestAllowDismiss by rememberUpdatedState(allowDismiss)
    val guardedDismissRequest: () -> Unit = {
        if (latestAllowDismiss) {
            onDismissRequest()
        }
    }

    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            TrackOverlayPresence(visible = visible, tag = overlayTag)
            val resolvedStartAction: (@Composable () -> Unit)? = startAction ?: if (title != null && showCloseButton) {
                {
                    MiuixIconButton(
                        onClick = guardedDismissRequest,
                        enabled = allowDismiss,
                    ) {
                        MiuixIcon(
                            imageVector = MiuixIcons.Close,
                            contentDescription = "閉じる",
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                }
            } else null

            if (allowPartialExpand) {
                HyperOsTwoStageBottomSheet(
                    visible = visible,
                    onDismissRequest = guardedDismissRequest,
                    onDismissFinished = onDismissFinished,
                    modifier = modifier,
                    title = title,
                    startAction = resolvedStartAction,
                    endAction = endAction,
                    content = content
                )
            } else {
                OverlayBottomSheet(
                    show = visible,
                    modifier = modifier,
                    title = title,
                    startAction = resolvedStartAction,
                    endAction = endAction,
                    onDismissRequest = guardedDismissRequest,
                    onDismissFinished = onDismissFinished,
                    allowDismiss = allowDismiss,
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
            val resolvedStartAction: (@Composable () -> Unit)? = startAction ?: if (title != null && showCloseButton) {
                {
                    MaterialIconButton(
                        onClick = guardedDismissRequest,
                        enabled = allowDismiss,
                    ) {
                        MaterialIcon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "閉じる"
                        )
                    }
                }
            } else null

            if (allowPartialExpand) {
                TrackOverlayPresence(visible = visible, tag = overlayTag)
                MaterialTwoStageBottomSheet(
                    visible = visible,
                    onDismissRequest = guardedDismissRequest,
                    onDismissFinished = onDismissFinished,
                    modifier = modifier,
                    title = title,
                    startAction = resolvedStartAction,
                    endAction = endAction,
                    content = content
                )
            } else {
                val sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                    confirmValueChange = { targetValue ->
                        latestAllowDismiss || targetValue != SheetValue.Hidden
                    }
                )
                val latestVisible by rememberUpdatedState(visible)
                var showModalSheet by remember { mutableStateOf(visible) }
                // hide() アニメーション完了までオーバーレイ存在フラグを維持する（P2-7）
                TrackOverlayPresence(visible = visible || showModalSheet, tag = overlayTag)

                LaunchedEffect(visible) {
                    if (visible) {
                        val wasMounted = showModalSheet
                        showModalSheet = true
                        // hide() 実行中の再表示キャンセル時は既存シートを再展開する
                        if (wasMounted && sheetState.targetValue == SheetValue.Hidden) {
                            sheetState.show()
                        }
                    } else if (showModalSheet) {
                        try {
                            if (sheetState.isVisible || sheetState.targetValue != SheetValue.Hidden) {
                                sheetState.hide()
                            }
                            showModalSheet = false
                            onDismissFinished()
                        } catch (e: CancellationException) {
                            // visible=true へのキャンセル復帰時はアンマウント・終了通知を抑止し、
                            // テーマ切替等の非表示取消時は閉鎖完了通知で要求ID残留を防ぐ
                            if (!latestVisible) {
                                showModalSheet = false
                                onDismissFinished()
                            }
                            throw e
                        }
                    }
                }

                if (showModalSheet) {
                    val containerColor = BottomSheetDefaults.ContainerColor
                    ModalBottomSheet(
                        onDismissRequest = guardedDismissRequest,
                        sheetState = sheetState,
                        modifier = modifier,
                        sheetGesturesEnabled = allowDismiss,
                        containerColor = containerColor,
                        contentColor = contentColorFor(containerColor),
                        scrimColor = BottomSheetDefaults.ScrimColor
                    ) {
                        CompositionLocalProvider(LocalInOverlaySheet provides true) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .imePadding()
                            ) {
                                if (title != null) {
                                    SheetTitleBarRow(
                                        title = title,
                                        startAction = resolvedStartAction,
                                        endAction = endAction,
                                        isMiuix = false,
                                        textColor = HycoTheme.colors.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                                    )
                                }
                                SurfaceContentColorBridge(content)
                            }
                        }
                    }
                }
            }
        }
    }
}
