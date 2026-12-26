package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.common.HycoFollowButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.common.video.VideoTagChipGroup
import com.github.stm7128.hycohyco.ui.common.video.VideoTagActions
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import com.github.stm7128.hycohyco.ui.player.DescriptionLinkHandlers
import com.github.stm7128.hycohyco.ui.player.DescriptionLinkParser
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ショート動画のタイトル全文・統計情報・概要欄・オフライン保存操作ボトムシート
 */
@Composable
fun ShortsDetailSheet(
    visible: Boolean,
    detail: VideoDetail,
    isOwnerFollowed: Boolean,
    downloadItem: DownloadedVideoItem?,
    onDismiss: () -> Unit,
    onToggleFollow: () -> Unit,
    onOpenOwnerProfile: (Long, String) -> Unit,
    onPlayLinkedVideo: (String) -> Unit,
    onSeekTo: (Long) -> Unit,
    onDownload: (DownloadType) -> Unit,
    modifier: Modifier = Modifier,
    isFollowSubmitting: Boolean = false,
    tagEditState: VideoTagEditState = VideoTagEditState(),
    tagActions: VideoTagActions = VideoTagActions(),
    onDismissFinished: () -> Unit = {}
) {
    val colors = HycoTheme.colors
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val linkColor = colors.primary

    val annotatedDescription = remember(detail.description, linkColor) {
        DescriptionLinkParser.parseDescription(
            rawHtml = detail.description,
            handlers = DescriptionLinkHandlers(
                onPlayVideo = { id ->
                    onDismiss()
                    onPlayLinkedVideo(id)
                },
                onSeekTo = { ms ->
                    onSeekTo(ms)
                    onDismiss()
                },
                onUserClick = { uid ->
                    onDismiss()
                    onOpenOwnerProfile(uid, "")
                },
                onOpenUrl = { url -> openExternalWebLink(context, uriHandler, url) }
            ),
            linkColor = linkColor
        )
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        allowPartialExpand = true,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ヘッダー
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(
                    text = "ショート動画の詳細・概要",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                HycoIconButton(onClick = onDismiss) {
                    HycoIcon(HycoIcons.Close, contentDescription = "閉じる", tint = colors.onSurfaceVariant)
                }
            }

            // タイトル全文 + メタ情報
            HycoText(
                text = detail.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                lineHeight = 22.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(text = detail.id, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                if (detail.registeredAt.isNotBlank()) {
                    HycoText(
                        text = detail.registeredAt.replace("T", " ").substringBefore("+").substringBefore("Z").take(16),
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                }
                if (detail.videoWidth > 0 && detail.videoHeight > 0) {
                    HycoText(
                        text = "${detail.videoWidth}×${detail.videoHeight}",
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // 4大指標
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DetailStatBadge(HycoIcons.PlayArrow, formatCompactNumber(detail.viewCount), colors.onSurfaceVariant)
                DetailStatBadge(HycoIcons.Comment, formatCompactNumber(detail.commentCount), colors.onSurfaceVariant)
                DetailStatBadge(HycoIcons.Favorite, formatCompactNumber(detail.likeCount), colors.onSurfaceVariant)
                DetailStatBadge(HycoIcons.Folder, formatCompactNumber(detail.mylistCount), colors.onSurfaceVariant)
            }

            // 投稿者カード
            HycoCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                onClick = if (detail.ownerId > 0L) {
                    {
                        onDismiss()
                        onOpenOwnerProfile(detail.ownerId, detail.ownerName)
                    }
                } else null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HycoAsyncImage(
                        url = detail.ownerIconUrl,
                        contentDescription = detail.ownerName,
                        modifier = Modifier.size(40.dp).clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        HycoText(
                            text = detail.ownerName.ifBlank { "投稿者不明" },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        if (detail.ownerId > 0L) {
                            HycoText(text = "ID: ${detail.ownerId}", fontSize = 11.sp, color = colors.onSurfaceVariant)
                        }
                    }
                    if (detail.ownerId > 0L) {
                        HycoFollowButton(
                            isFollowed = isOwnerFollowed,
                            isSubmitting = isFollowSubmitting,
                            onClick = onToggleFollow
                        )
                    }
                }
            }

            // オフライン保存カード
            ShortDetailDownloadCard(
                downloadItem = downloadItem,
                onDownload = onDownload
            )

            // ピン留め本編動画
            val baseVideo = detail.baseVideo
            if (baseVideo != null && baseVideo.videoId.isNotBlank()) {
                HycoCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp),
                    onClick = {
                        onDismiss()
                        onPlayLinkedVideo(baseVideo.videoId)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(HycoIcons.PlayCircleOutline, contentDescription = null, tint = colors.primary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            HycoText(text = "ピン留め本編動画を開く", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                            HycoText(
                                text = baseVideo.title.ifBlank { baseVideo.videoId },
                                fontSize = 13.sp,
                                color = colors.onSurface
                            )
                        }
                    }
                }
            }

            key(detail.id) {
                val isEditable = visible && detail.isTagEditable
                VideoTagChipGroup(
                    tags = detail.tags,
                    isEditable = isEditable,
                    canLockTags = detail.isOwner && isEditable,
                    hasR18Tag = detail.hasR18Tag,
                    editState = tagEditState,
                    tagActions = tagActions.copy(onTagClick = { tag ->
                        onDismiss()
                        tagActions.onTagClick(tag)
                    })
                )
            }

            HycoHorizontalDivider(color = colors.outline.copy(alpha = 0.35f))

            // 概要欄本文 (HTML装飾 + インラインリンク直タップ)
            HycoText(text = "概要欄", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant)
            if (annotatedDescription.text.isBlank()) {
                HycoText(text = "概要欄はありません", fontSize = 13.sp, color = colors.onSurfaceVariant)
            } else {
                HycoText(
                    text = annotatedDescription,
                    color = colors.onSurface,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }
        }
    }
}

@Composable
private fun DetailStatBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    color: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        HycoIcon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(3.dp))
        HycoText(text = text, fontSize = 12.sp, color = color)
    }
}
