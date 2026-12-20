package com.github.stm7128.hycohyco.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 起動時の設定読込失敗画面。
 *
 * 読込失敗を初回ユーザーと誤認したり、既定値を永続化したりしないために
 * 再試行導線のみを表示する。表示には一時的な既定テーマを用い、DataStore へは書き込まない。
 */
@Composable
fun ThemeSetupLoadErrorScreen(
    message: String,
    isRetrying: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HycoTheme(themeSettings = ThemeSettings()) {
        HycoSurface(
            modifier = modifier.fillMaxSize(),
            color = HycoTheme.colors.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                HycoIcon(
                    imageVector = HycoIcons.Info,
                    contentDescription = null,
                    tint = HycoTheme.colors.error,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                HycoText(
                    text = message,
                    style = HycoTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                HycoText(
                    text = "既存の設定を保護するため、暫定値での上書きは行っていません。通信やストレージの状態を確認して再試行してください。",
                    style = HycoTheme.typography.bodyMedium,
                    color = HycoTheme.colors.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
                Spacer(modifier = Modifier.height(24.dp))
                HycoButton(
                    text = if (isRetrying) "再読込中..." else "再試行",
                    onClick = onRetry,
                    enabled = !isRetrying,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .fillMaxWidth()
                        .height(52.dp),
                )
            }
        }
    }
}
