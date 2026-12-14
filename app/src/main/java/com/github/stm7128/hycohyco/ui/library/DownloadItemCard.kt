package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCheckbox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoLinearProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 1件のダウンロードアイテムカード
 */
@Composable
fun DownloadItemCard(
    item: DownloadedVideoItem,
    onClick: () -> Unit,
    onDelete: (DownloadDeleteTarget) -> Unit,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
) {
    val isAudio = item.downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU
    var pendingDeleteTarget by remember(item.videoId) { mutableStateOf<DownloadDeleteTarget?>(null) }
    val currentPending by rememberUpdatedState(pendingDeleteTarget)
    LaunchedEffect(item.reservationId, pendingDeleteTarget) {
        val snapshot = pendingDeleteTarget ?: return@LaunchedEffect
        if (snapshot.reservationId != item.reservationId) pendingDeleteTarget = null
    }
    LaunchedEffect(pendingDeleteTarget != null) { onDialogVisibilityChanged(pendingDeleteTarget != null) }
    DisposableEffect(Unit) { onDispose { if (currentPending != null) onDialogVisibilityChanged(false) } }

    val cardModifier = if (isSelectionMode) {
        modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Checkbox
                toggleableState = ToggleableState(isSelected)
            }
    } else {
        modifier.fillMaxWidth()
    }

    HycoCard(
        modifier = cardModifier,
        onClick = if (isSelectionMode) onToggleSelect else onClick,
        onLongClick = if (isSelectionMode) null else onLongClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSelectionMode) {
                    HycoCheckbox(
                        checked = isSelected,
                        onCheckedChange = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }

                // サムネイル / アイコン
                Box(
                    modifier = Modifier
                        .size(width = 88.dp, height = 56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(HycoTheme.colors.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.thumbnailUrl.isNotBlank()) {
                        HycoAsyncImage(
                            url = item.thumbnailUrl,
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        HycoIcon(
                            imageVector = if (isAudio) HycoIcons.MusicNote else HycoIcons.Videocam,
                            contentDescription = null,
                            tint = HycoTheme.colors.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                    }

                    if (item.durationMs > 0L) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp)
                                .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(3.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            HycoText(
                                text = item.formattedDuration,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    HycoText(
                        text = item.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    HycoTheme.colors.primary.copy(alpha = 0.15f),
                                    RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            HycoText(
                                text = if (isAudio) "音声+弾幕" else "動画+弾幕",
                                fontSize = 10.sp,
                                color = HycoTheme.colors.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        if (item.status == DownloadStatus.COMPLETED) {
                            HycoText(
                                text = item.formattedTotalSize,
                                fontSize = 11.sp,
                                color = HycoTheme.colors.onSurfaceVariant,
                            )
                        } else {
                            HycoText(
                                text = item.status.displayName,
                                fontSize = 11.sp,
                                color = if (item.status == DownloadStatus.FAILED) HycoTheme.colors.error else HycoTheme.colors.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (!isSelectionMode) {
                    HycoIconButton(onClick = { pendingDeleteTarget = DownloadDeleteTarget(item.videoId, item.reservationId) }) {
                        HycoIcon(
                            imageVector = HycoIcons.DeleteOutline,
                            contentDescription = "削除",
                            tint = HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                }
            }

            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoLinearProgressIndicator(
                        progress = { (item.progressPercent.coerceIn(0, 100)) / 100f },
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = HycoTheme.colors.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    HycoText(
                        text = "${item.progressPercent}%",
                        fontSize = 11.sp,
                        color = HycoTheme.colors.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    HycoAlertDialog(
        visible = pendingDeleteTarget != null,
        onDismissRequest = { pendingDeleteTarget = null },
        title = "ダウンロードを削除",
        message = "「${item.title}」のダウンロードを削除しますか？この操作は元に戻せません。",
        confirmText = "削除",
        dismissText = "キャンセル",
        isDestructive = true,
        onConfirm = {
            val snapshot = pendingDeleteTarget ?: return@HycoAlertDialog
            pendingDeleteTarget = null
            if (snapshot.reservationId == item.reservationId) {
                onDelete(snapshot)
            }
        },
    )
}
