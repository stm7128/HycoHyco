package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.ShareActionRow
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 動画共有・URL/ID コピー用ボトムシート
 */
@Composable
fun PlayerShareSheet(
    visible: Boolean,
    detail: VideoDetail,
    currentPositionMs: Long,
    useNicovideoGay: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {}
) {
    val context = LocalContext.current

    val currentSeconds = (currentPositionMs / 1000L).coerceAtLeast(0L)
    val host = if (useNicovideoGay) "www.nicovideo.gay" else "www.nicovideo.jp"
    val pathType = if (detail.isShort) "shorts" else "watch"
    val baseVideoUrl = "https://$host/$pathType/${detail.id}"
    val timedVideoUrl = "$baseVideoUrl?from=$currentSeconds"

    val shareText = { text: String ->
        HycoShareUtils.shareText(
            context = context,
            subject = detail.title,
            text = text,
            chooserTitle = "動画を共有"
        )
        onDismissRequest()
    }

    val copyToClipboard = { label: String, text: String ->
        HycoShareUtils.copyToClipboard(context = context, label = label, text = text)
        onDismissRequest()
    }

    HycoModalBottomSheet(
        visible = visible,
        title = "動画の共有",
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .padding(bottom = 28.dp)
        ) {
            // 動画情報プレビュー
            HycoText(
                text = detail.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = HycoTheme.colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            HycoText(
                text = "${detail.id}  •  ${detail.ownerName}",
                fontSize = 12.sp,
                color = HycoTheme.colors.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 1. 通常共有 (タイトル + URL)
            ShareActionRow(
                icon = HycoIcons.Share,
                title = "通常共有",
                subtitle = baseVideoUrl,
                onClick = { shareText("${detail.title} $baseVideoUrl") }
            )

            // 2. 現在の再生位置から共有 (?from=秒数)
            ShareActionRow(
                icon = HycoIcons.Schedule,
                title = "現在の再生位置から共有 (${formatDuration(currentPositionMs)})",
                subtitle = timedVideoUrl,
                onClick = { shareText("${detail.title} (${formatDuration(currentPositionMs)}) $timedVideoUrl") }
            )

            // 3. URL をコピー
            ShareActionRow(
                icon = HycoIcons.ContentCopy,
                title = "URL をコピー",
                subtitle = if (currentSeconds > 5L) "再生時間なし: $baseVideoUrl" else baseVideoUrl,
                onClick = { copyToClipboard("URL", baseVideoUrl) }
            )

            // 4. 動画 ID をコピー
            ShareActionRow(
                icon = HycoIcons.ContentCopy,
                title = "動画 ID をコピー",
                subtitle = detail.id,
                onClick = { copyToClipboard("動画ID", detail.id) }
            )
        }
    }
}
