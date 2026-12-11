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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCustomDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.player.formatDuration
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * プレイリスト一覧表示ビュー
 */
@Composable
fun PlaylistListView(
    playlists: List<LocalPlaylist>,
    onOpenPlaylist: (LocalPlaylist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp
) {
    var isCreating by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var editingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (isCreating) {
            HycoCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    HycoText(
                        text = "新しいプレイリスト",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    HycoTextField(value = newTitle, onValueChange = { newTitle = it }, placeholder = "プレイリスト名...", modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        HycoButton(text = "キャンセル", onClick = { isCreating = false })
                        Spacer(modifier = Modifier.width(8.dp))
                        HycoButton(
                            text = "作成",
                            onClick = {
                                if (newTitle.isNotBlank()) {
                                    onCreatePlaylist(newTitle.trim())
                                    newTitle = ""
                                    isCreating = false
                                }
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        } else {
            HycoButton(text = "＋ 新しいプレイリストを作成", onClick = { isCreating = true }, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (playlists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HycoText(
                    text = "プレイリストはありません",
                    color = HycoTheme.colors.onBackgroundVariant,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding)
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    HycoCard(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), onClick = { onOpenPlaylist(playlist) }) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            HycoIcon(HycoIcons.PlaylistPlay, contentDescription = null, tint = HycoTheme.colors.primary, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                HycoText(
                                    text = playlist.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = HycoTheme.colors.onSurface
                                )
                                HycoText(
                                    text = "${playlist.videoCount} 件の動画",
                                    fontSize = 12.sp,
                                    color = HycoTheme.colors.onSurfaceVariant
                                )
                            }
                            HycoIconButton(onClick = { editingPlaylist = playlist }) {
                                HycoIcon(HycoIcons.Edit, contentDescription = "名前を変更", modifier = Modifier.size(18.dp))
                            }
                            HycoIconButton(onClick = { deletingPlaylist = playlist }) {
                                HycoIcon(HycoIcons.Delete, contentDescription = "削除", tint = HycoTheme.colors.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    HycoAnimatedOverlaySlot(targetState = editingPlaylist) { visible, playlist, onDismissFinished ->
        PlaylistRenameDialog(
            visible = visible,
            initialTitle = playlist.title,
            onDismiss = { editingPlaylist = null },
            onDismissFinished = onDismissFinished,
            onConfirm = {
                editingPlaylist = null
                onRenamePlaylist(playlist.id, it)
            }
        )
    }

    HycoAnimatedOverlaySlot(targetState = deletingPlaylist) { visible, playlist, onDismissFinished ->
        HycoAlertDialog(
            visible = visible,
            onDismissRequest = { deletingPlaylist = null },
            title = "プレイリストを削除",
            message = "「${playlist.title}」を削除しますか？この操作は元に戻せません。",
            confirmText = "削除",
            dismissText = "キャンセル",
            isDestructive = true,
            onDismissFinished = onDismissFinished,
            onConfirm = {
                if (deletingPlaylist?.id == playlist.id) {
                    deletingPlaylist = null
                    onDeletePlaylist(playlist.id)
                }
            }
        )
    }
}

@Composable
internal fun PlaylistRenameDialog(
    visible: Boolean,
    initialTitle: String,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    HycoCustomDialog(visible = visible, onDismissRequest = onDismiss, onDismissFinished = onDismissFinished) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HycoText("プレイリスト名を変更", fontWeight = FontWeight.SemiBold)
            HycoTextField(value = title, onValueChange = { title = it }, label = "プレイリスト名")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                HycoButton(text = "キャンセル", onClick = onDismiss, isOutlined = true)
                HycoButton(text = "保存", onClick = { onConfirm(title.trim()) }, enabled = title.isNotBlank())
            }
        }
    }
}

