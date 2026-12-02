package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.isBuffering
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * プレイヤーサーフェス中央に重畳表示するバッファリングおよび再生エラーオーバーレイ
 */
@Composable
internal fun VideoPlayerStatusOverlay(
    playbackState: PlaybackState,
    isLoading: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isLoading || playbackState.isBuffering) {
        HycoProgressIndicator(
            color = HycoTheme.colors.overVideoContent,
            strokeWidth = 3.dp,
            modifier = modifier.size(48.dp)
        )
    }

    if (playbackState is PlaybackState.Error) {
        HycoSurface(
            color = HycoTheme.colors.overVideoScrim,
            shape = RoundedCornerShape(12.dp),
            modifier = modifier.padding(16.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(16.dp)
            ) {
                HycoText(
                    text = playbackState.message,
                    color = HycoTheme.colors.overVideoContent,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                HycoButton(
                    text = "再読み込み",
                    onClick = onRetry,
                )
            }
        }
    }
}
