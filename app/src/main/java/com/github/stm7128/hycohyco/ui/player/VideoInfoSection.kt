package com.github.stm7128.hycohyco.ui.player

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.common.video.VideoTagChipGroup
import com.github.stm7128.hycohyco.ui.common.video.VideoTagActions
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 動画詳細情報（タイトル・統計数・投稿者・タグ・概要欄）セクション
 */
@Composable
fun VideoInfoSection(
    detail: VideoDetail,
    textColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    isLiked: Boolean = false,
    likeCount: Long = detail.likeCount,
    isFollowed: Boolean = false,
    isFollowSubmitting: Boolean = false,
    isSelfOwner: Boolean = false,
    onToggleLike: () -> Unit = {},
    onToggleFollow: () -> Unit = {},
    onPlayVideo: (String) -> Unit = {},
    onSeekTo: (Long) -> Unit = {},
    onOpenAddToPlaylist: () -> Unit = {},
    onOpenCommentInput: () -> Unit = {},
    onShareVideo: () -> Unit = {},
    onOwnerClick: (Long, String) -> Unit = { _, _ -> },
    onMylistClick: (Long) -> Unit = {},
    onSeriesClick: (Long) -> Unit = {},
    currentPositionMs: Long = 0L,
    isOfflineMode: Boolean = false,
    tagEditState: VideoTagEditState = VideoTagEditState(),
    tagActions: VideoTagActions = VideoTagActions(),
    contentTree: ContentTreeRelatives? = null,
    isContentTreeLoading: Boolean = false,
    onOpenContentTreeMore: (isParents: Boolean) -> Unit = {},
    queueCount: Int = 0,
    onOpenQueueSheet: () -> Unit = {},
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    val openUrlWithPip: (String) -> Unit = { url ->
        openExternalWebLink(context, uriHandler, url) {
            (context as? Activity)?.let { act ->
                val w = if (detail.isPortraitVideo) 9 else 16
                val h = if (detail.isPortraitVideo) 16 else 9
                PipHelper.enterPip(act, w, h)
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // タイトル
        HycoText(
            text = detail.title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            lineHeight = 22.sp,
        )

        Spacer(modifier = Modifier.height(10.dp))

        // 統計情報 (再生数・コメント数・いいね数)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatItem(HycoIcons.PlayArrow, "${detail.viewCount} 再生", secondaryColor)
            StatItem(HycoIcons.Comment, "${detail.commentCount}", secondaryColor)
            StatItem(HycoIcons.Favorite, "${detail.likeCount}", secondaryColor)
        }

        Spacer(modifier = Modifier.height(10.dp))

        // アクションボタン列 (いいね！・コメント・リスト保存・共有)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoFilterChip(selected = isLiked, onClick = onToggleLike, label = if (isLiked) "♥ $likeCount" else "♡ $likeCount")
            HycoFilterChip(selected = false, onClick = onOpenCommentInput, label = "💬 コメ")
            HycoFilterChip(selected = false, onClick = onOpenAddToPlaylist, label = "+ リスト")
            HycoFilterChip(selected = queueCount > 0, onClick = onOpenQueueSheet, label = if (queueCount > 0) "≡ キュー ($queueCount)" else "≡ キュー")
            HycoFilterChip(selected = false, onClick = onShareVideo, label = "⤴ 共有")
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 投稿者カード (アイコン画像・ニックネーム・ユーザーID・フォローボタン)
        VideoOwnerCard(
            detail = detail,
            isFollowed = isFollowed,
            isFollowSubmitting = isFollowSubmitting,
            onToggleFollow = onToggleFollow,
            onOwnerClick = onOwnerClick,
            textColor = textColor,
            secondaryColor = secondaryColor,
            modifier = Modifier.fillMaxWidth(),
            isSelfUser = isSelfOwner
        )

        Spacer(modifier = Modifier.height(16.dp))

        key(detail.id, isOfflineMode) {
            val isEditable = detail.isTagEditable && !isOfflineMode
            VideoTagChipGroup(
                tags = detail.tags,
                isEditable = isEditable,
                canLockTags = detail.isOwner && isEditable,
                hasR18Tag = detail.hasR18Tag,
                tagActions = tagActions,
                editState = tagEditState,
                onOpenNicodic = openUrlWithPip,
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
            )
        }

        // 概要欄タイムスタンプから自動抽出したチャプターバー
        VideoChapterBar(
            description = detail.description,
            currentPositionMs = currentPositionMs,
            onSeekTo = onSeekTo,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // 概要欄カード（動画IDヘッダー & HTMLリッチパース & 展開時親作品・子作品表示）
        DescriptionCard(
            detail = detail,
            textColor = textColor,
            secondaryColor = secondaryColor,
            contentTree = contentTree,
            isContentTreeLoading = isContentTreeLoading,
            onPlayVideo = onPlayVideo,
            onSeekTo = onSeekTo,
            onUserClick = { uid -> onOwnerClick(uid, "") },
            onMylistClick = onMylistClick,
            onSeriesClick = onSeriesClick,
            onOpenUrl = openUrlWithPip,
            onOpenContentTreeMore = onOpenContentTreeMore,
        )
    }
}

/** 統計バッジ項目 */
@Composable
private fun StatItem(
    icon: ImageVector,
    text: String,
    color: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        HycoIcon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        HycoText(text = text, color = color, fontSize = 12.sp)
    }
}
