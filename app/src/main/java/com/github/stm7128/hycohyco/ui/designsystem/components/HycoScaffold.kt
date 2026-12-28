package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import androidx.compose.material3.Scaffold as MaterialScaffold
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor

/**
 * デュアル・デザインシステム対応共通 Scaffold
 *
 * HyperOS モード時は Miuix の Scaffold を用い（API 33+ 時はクロームブラー用 Backdrop を供給）、
 * Material You モード時は Material 3 の Scaffold を用いる。
 *
 * @param modifier 修飾子
 * @param isChromeOccluded 全画面・シート展開等でクロームバーが覆われておりブラーを停止すべきか
 * @param topBar 上部アプリバー
 * @param bottomBar 下部ナビゲーションバー
 * @param content メインコンテンツ (PaddingValues を受け取る)
 */
@Composable
fun HycoScaffold(
    modifier: Modifier = Modifier,
    isChromeOccluded: Boolean = false,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    contentWindowInsets: WindowInsets? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    val themeMode = LocalAppThemeMode.current
    val blurState = rememberHycoChromeBlurState(isChromeOccluded = isChromeOccluded)

    val onBgColor = HycoTheme.colors.onBackground
    val wrappedContent: @Composable (PaddingValues) -> Unit = { padding ->
        CompositionLocalProvider(
            LocalContentColor provides onBgColor,
            MiuixLocalContentColor provides onBgColor,
            // Backdrop ソース配下のコンポーザブルが自身の Backdrop をブラー参照して
            // RenderNode 循環参照クラッシュを起こすのを防ぐ
            LocalHycoChromeBlur provides null
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hycoBackdropSource(blurState)
            ) {
                content(padding)
            }
        }
    }

    CompositionLocalProvider(LocalHycoChromeBlur provides blurState) {
        when (themeMode) {
            AppThemeMode.HYPER_OS -> {
                MiuixScaffold(
                    modifier = modifier,
                    topBar = topBar,
                    bottomBar = bottomBar,
                    snackbarHost = snackbarHost,
                    popupHost = {},
                    containerColor = HycoTheme.colors.background,
                    contentWindowInsets = contentWindowInsets ?: WindowInsets.systemBars.union(WindowInsets.displayCutout),
                    content = wrappedContent
                )
            }

            AppThemeMode.MATERIAL_YOU -> {
                MaterialScaffold(
                    modifier = modifier,
                    topBar = topBar,
                    bottomBar = bottomBar,
                    snackbarHost = snackbarHost,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = contentWindowInsets ?: ScaffoldDefaults.contentWindowInsets,
                    content = wrappedContent
                )
            }
        }
    }
}
