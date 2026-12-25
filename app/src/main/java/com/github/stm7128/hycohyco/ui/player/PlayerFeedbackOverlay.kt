package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * プレイヤー画面上の共有ボトムシートおよび操作フィードバック通知バナー
 */
@Composable
fun BoxScope.PlayerFeedbackOverlay(
    uiState: PlayerUiState,
    isShareSheetVisible: Boolean,
    onDismissShareSheet: () -> Unit,
    onClearUserFeedbackMessage: () -> Unit,
    playbackStateFlow: StateFlow<PlaybackState>? = null,
) {
    HycoAnimatedOverlaySlot(
        targetState = if (isShareSheetVisible) uiState.videoDetail else null
    ) { visible, detail, onDismissFinished ->
        val livePlaybackState = playbackStateFlow?.collectAsStateWithLifecycle()?.value ?: uiState.playbackState
        PlayerShareSheet(
            visible = visible,
            detail = detail,
            currentPositionMs = livePlaybackState.currentPositionMs,
            useNicovideoGay = uiState.useNicovideoGay,
            onDismissRequest = onDismissShareSheet,
            onDismissFinished = onDismissFinished
        )
    }

    uiState.userFeedbackMessage?.let { msg ->
        LaunchedEffect(msg) {
            delay(3000L)
            onClearUserFeedbackMessage()
        }
        HycoSurface(
            shape = RoundedCornerShape(24.dp),
            color = Color.Black.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
                .navigationBarsPadding()
        ) {
            HycoText(
                text = msg,
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}
