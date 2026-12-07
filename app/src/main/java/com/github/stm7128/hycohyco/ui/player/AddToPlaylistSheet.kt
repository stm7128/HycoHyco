package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTabRow
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 動画を公式クラウド（あとで見る・マイリスト）またはローカルプレイリストへ保存する統合ボトムシート
 */
@Composable
fun AddToPlaylistSheet(
    visible: Boolean,
    videoDetail: VideoDetail?,
    playlists: List<LocalPlaylist>,
    userMylists: List<CloudMylist> = emptyList(),
    playlistMessage: String? = null,
    onDismiss: () -> Unit,
    onAddToWatchLater: () -> Unit = {},
    onAddToMylist: (Long) -> Unit = {},
    onAddToPlaylist: (String) -> Unit = {},
    onCreateAndAdd: (String) -> Unit = {},
    onClearMessage: () -> Unit = {},
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    isLoggedIn: Boolean,
    hasTargetVideo: Boolean = videoDetail != null
) {
    var selectedTab by remember(isLoggedIn) { mutableIntStateOf(if (isLoggedIn) 0 else 1) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }

    HycoModalBottomSheet(
        visible = visible && hasTargetVideo,
        title = "動画の保存・リスト登録",
        allowPartialExpand = true,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        modifier = modifier
    ) {
        if (!hasTargetVideo) return@HycoModalBottomSheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .padding(bottom = 28.dp)
        ) {
            // メッセージ表示 (追加成功時等)
            if (playlistMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                HycoCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(HycoIcons.CloudDone, contentDescription = null, tint = HycoTheme.colors.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        HycoText(text = playlistMessage, fontSize = 13.sp, color = HycoTheme.colors.onSurface, modifier = Modifier.weight(1f))
                        HycoIconButton(onClick = onClearMessage) {
                            HycoIcon(HycoIcons.Close, contentDescription = "メッセージを閉じる", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // タブ切り替え: 公式クラウド / 端末ローカル
            if (isLoggedIn) HycoTabRow(
                tabs = listOf(
                    "公式クラウド (${userMylists.size + 1})",
                    "端末ローカル (${playlists.size})"
                ),
                selectedTabIndex = selectedTab,
                onTabSelected = { selectedTab = it },
                scrollable = false,
                contour = true
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (isLoggedIn && selectedTab == 0) {
                // 公式クラウド（あとで見る & マイリスト）
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1. あとで見るクイック追加カード
                    item {
                        HycoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onAddToWatchLater,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HycoIcon(HycoIcons.AccessTime, contentDescription = null, tint = HycoTheme.colors.primary, modifier = Modifier.size(26.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    HycoText(text = "「あとで見る」に追加", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = HycoTheme.colors.onSurface)
                                    HycoText(text = "公式クラウドアカウントのあとで見るへ保存", fontSize = 12.sp, color = HycoTheme.colors.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    // 2. 公式マイリスト一覧
                    item {
                        HycoText(
                            text = "公式マイリストに追加:",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = HycoTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    if (userMylists.isEmpty()) {
                        item {
                            HycoText(
                                text = "マイリストがありません（未ログインまたは未作成）",
                                fontSize = 12.sp,
                                color = HycoTheme.colors.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    } else {
                        items(userMylists, key = { it.id }) { mylist ->
                            HycoCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onAddToMylist(mylist.id) },
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HycoIcon(HycoIcons.Folder, contentDescription = null, tint = HycoTheme.colors.primary, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        HycoText(text = mylist.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = HycoTheme.colors.onSurface)
                                        HycoText(text = "${mylist.itemsCount} 件の動画", fontSize = 12.sp, color = HycoTheme.colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // 端末ローカルプレイリスト（新規作成フォームもスクロール追従させるため単一 LazyColumn へ統合）
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "local_create_section") {
                        if (isCreatingNew) {
                            HycoCard(modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    HycoText(text = "新しいプレイリスト", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = HycoTheme.colors.onSurface)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    HycoTextField(value = newTitle, onValueChange = { newTitle = it }, placeholder = "プレイリスト名を入力...", modifier = Modifier.fillMaxWidth())
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        HycoButton(text = "キャンセル", onClick = { isCreatingNew = false })
                                        Spacer(modifier = Modifier.width(8.dp))
                                        HycoButton(
                                            text = "作成して追加",
                                            onClick = {
                                                if (newTitle.isNotBlank()) {
                                                    onCreateAndAdd(newTitle.trim())
                                                    isCreatingNew = false
                                                    newTitle = ""
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            HycoButton(text = "＋ 新しいプレイリストを作成", onClick = { isCreatingNew = true }, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    if (playlists.isEmpty()) {
                        item(key = "local_empty") {
                            HycoText(
                                text = "まだプレイリストがありません。「新しいプレイリストを作成」から作成してください。",
                                fontSize = 13.sp,
                                color = HycoTheme.colors.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(playlists, key = { it.id }) { playlist ->
                            HycoCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onAddToPlaylist(playlist.id) },
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    HycoIcon(HycoIcons.PlaylistAdd, contentDescription = null, tint = HycoTheme.colors.primary, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        HycoText(text = playlist.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = HycoTheme.colors.onSurface)
                                        HycoText(text = "${playlist.videoCount} 件の動画", fontSize = 12.sp, color = HycoTheme.colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
