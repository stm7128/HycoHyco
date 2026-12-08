package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 動画ブロックの長押し／右上ケバブメニューから開く共通アクションボトムシート。
 *
 * 誤操作を防ぐため上部に動画ミニプレビューを表示し、標準操作＋画面固有操作を一覧提示する。
 */
@Composable
fun VideoItemActionSheet(
    visible: Boolean,
    request: VideoItemActionRequest?,
    isLoggedIn: Boolean,
    onDismissRequest: () -> Unit,
    onStandardAction: (VideoItemStandardAction, VideoSummary) -> Unit,
    onContextAction: (VideoCardContextAction) -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
) {
    HycoModalBottomSheet(
        visible = visible && request != null,
        title = null,
        allowPartialExpand = false,
        showCloseButton = false,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        modifier = modifier,
    ) {
        val resolvedRequest = request ?: return@HycoModalBottomSheet
        val video = resolvedRequest.video

        val standardActions = resolveStandardVideoActions(
            video = video,
            isLoggedIn = isLoggedIn,
            hideWatchLater = resolvedRequest.hideWatchLater,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp)
        ) {
            VideoPreviewHeader(video = video)
            HycoHorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))

            standardActions.forEach { action ->
                val (icon, label) = resolveActionUi(action, video)
                ActionSheetMenuRow(
                    icon = icon,
                    label = label,
                    tint = HycoTheme.colors.onSurface,
                    textColor = HycoTheme.colors.onSurface,
                    onClick = { onStandardAction(action, video) }
                )
            }

            if (resolvedRequest.contextActions.isNotEmpty()) {
                HycoHorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                resolvedRequest.contextActions.forEach { ctx ->
                    val actionColor = if (ctx.isDestructive) HycoTheme.colors.error else HycoTheme.colors.onSurface
                    val ctxIcon = when (ctx.id) {
                        "unlike_video" -> HycoIcons.FavoriteBorder
                        else -> HycoIcons.Delete
                    }
                    ActionSheetMenuRow(
                        icon = ctxIcon,
                        label = ctx.label,
                        tint = actionColor,
                        textColor = actionColor,
                        onClick = { onContextAction(ctx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPreviewHeader(video: VideoSummary) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(88.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
        ) {
            HycoAsyncImage(
                url = video.shortThumbnailUrl.ifBlank { video.thumbnailUrl },
                contentDescription = video.title,
                modifier = Modifier.fillMaxWidth()
            )
            if (video.lengthSeconds > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .background(HycoTheme.colors.overVideoScrim, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    HycoText(
                        text = video.formattedDuration,
                        color = HycoTheme.colors.overVideoContent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            HycoText(
                text = video.title,
                style = HycoTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = HycoTheme.colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                video.ownerName.takeIf { it.isNotBlank() },
                video.contentId.takeIf { it.isNotBlank() },
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                HycoText(
                    text = meta,
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun resolveActionUi(
    action: VideoItemStandardAction,
    video: VideoSummary,
): Pair<ImageVector, String> = when (action) {
    VideoItemStandardAction.PLAY_NEXT -> HycoIcons.QueuePlayNext to "次に再生"
    VideoItemStandardAction.ADD_TO_QUEUE -> HycoIcons.QueueMusic to "再生キューに追加"
    VideoItemStandardAction.ADD_TO_WATCH_LATER -> HycoIcons.WatchLater to "あとで見るに追加"
    VideoItemStandardAction.ADD_TO_PLAYLIST -> HycoIcons.PlaylistAdd to "マイリスト・プレイリストに追加"
    VideoItemStandardAction.DOWNLOAD_OFFLINE -> HycoIcons.Download to "オフライン保存"
    VideoItemStandardAction.OPEN_OWNER -> {
        val label = if (video.ownerName.isNotBlank()) {
            "投稿者（${video.ownerName}）のページ"
        } else {
            "投稿者のページを見る"
        }
        HycoIcons.Person to label
    }
    VideoItemStandardAction.SHARE_VIDEO -> HycoIcons.Share to "共有・URL をコピー"
}

@Composable
private fun ActionSheetMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    textColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HycoIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        HycoText(
            text = label,
            style = HycoTheme.typography.bodyLarge,
            fontSize = 15.sp,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
