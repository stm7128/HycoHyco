package com.github.stm7128.hycohyco.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/** 正常取得後のテーマ監視エラーバナー用テストタグ */
object ThemeObservationBannerTags {
    const val BANNER = "theme_observation_retry_banner"
    const val RETRY_BUTTON = "theme_observation_retry_button"
}

/**
 * 正常取得後にテーマ設定監視が中断された際、現在の画面を置き換えずに
 * 再試行導線だけを提供する非破壊バナー。
 */
@Composable
fun ThemeObservationRetryBanner(
    message: String,
    isRetrying: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    HycoSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ThemeObservationBannerTags.BANNER),
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HycoIcon(
                imageVector = HycoIcons.Info,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(18.dp),
            )
            HycoText(
                text = message,
                style = HycoTheme.typography.bodySmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            HycoTextButton(
                text = if (isRetrying) "再試行中..." else "再試行",
                onClick = onRetry,
                enabled = !isRetrying,
                modifier = Modifier.testTag(ThemeObservationBannerTags.RETRY_BUTTON),
            )
        }
    }
}
