package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.common.LocalLoginLauncher
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitch
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private enum class PositionChoice(val label: String, val command: String?) {
    NAKA("通常", null), UE("上", "ue"), SHITA("下", "shita")
}

private enum class SizeChoice(val label: String, val command: String?) {
    SMALL("小", "small"), MEDIUM("標準", null), BIG("大", "big")
}

private enum class ColorChoice(val label: String, val command: String?, val color: Color) {
    WHITE("白", null, Color.White), RED("赤", "red", Color(0xFFFF0000)),
    PINK("桃", "pink", Color(0xFFFF8080)), ORANGE("橙", "orange", Color(0xFFFFC000)),
    YELLOW("黄", "yellow", Color(0xFFFFFF00)), GREEN("緑", "green", Color(0xFF00FF00)),
    CYAN("水", "cyan", Color(0xFF00FFFF)), BLUE("青", "blue", Color(0xFF4080FF)),
    PURPLE("紫", "purple", Color(0xFFC000FF)), BLACK("黒", "black", Color(0xFF1A1A1A))
}

/**
 * ニコニコ完全ネイティブ コメント投稿ボトムシート
 */
@Composable
fun CommentInputSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onSubmitComment: (body: String, commands: List<String>) -> Unit,
    isSubmitting: Boolean,
    modifier: Modifier = Modifier,
    sessionKey: Long = 0L,
    videoId: String = "",
    isLoggedIn: Boolean = true,
    draft: CommentDraft = CommentDraft(),
    onDraftChange: ((CommentDraft) -> Unit)? = null,
    onRequestLogin: (() -> Unit)? = null,
    onDismissFinished: () -> Unit = {}
) {
    val loginLauncher = onRequestLogin ?: LocalLoginLauncher.current
    var localDraft by remember(sessionKey, videoId) { mutableStateOf(draft) }
    val activeDraft = if (onDraftChange != null) draft else localDraft
    val updateDraft: (CommentDraft) -> Unit = { next ->
        if (onDraftChange != null) onDraftChange(next) else localDraft = next
    }
    // Miuix OverlayBottomSheet のポータル経由で親 StateFlow の遅延フレームが古い value を書き戻す
    // IME 競合を防ぐため、本文入力はシート内の同期 MutableState で保持・更新する
    val bodyTextState = remember(sessionKey, videoId) { mutableStateOf(activeDraft.body) }
    var prevSubmitting by remember(sessionKey, videoId) { mutableStateOf(isSubmitting) }
    LaunchedEffect(visible, sessionKey, videoId) {
        if (visible) bodyTextState.value = activeDraft.body
    }
    LaunchedEffect(isSubmitting, activeDraft.body) {
        if (prevSubmitting && !isSubmitting && activeDraft.body.isEmpty()) bodyTextState.value = ""
        prevSubmitting = isSubmitting
    }
    val is184 = activeDraft.is184
    val selectedPosition = PositionChoice.values().firstOrNull { it.command == activeDraft.positionCommand } ?: PositionChoice.NAKA
    val selectedSize = SizeChoice.values().firstOrNull { it.command == activeDraft.sizeCommand } ?: SizeChoice.MEDIUM
    val selectedColor = ColorChoice.values().firstOrNull { it.command == activeDraft.colorCommand } ?: ColorChoice.WHITE

    val handleSend = {
        val currentText = bodyTextState.value
        if (isLoggedIn && currentText.isNotBlank() && !isSubmitting) {
            onSubmitComment(currentText.trim(), activeDraft.toCommands())
        }
    }

    HycoModalBottomSheet(
        visible = visible,
        title = "コメントを投稿",
        allowPartialExpand = true,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        modifier = modifier
    ) {
        if (!isLoggedIn) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HycoText(
                    text = "コメントを投稿するにはニコニコアカウントへのログインが必要です",
                    color = HycoTheme.colors.onSurfaceVariant,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HycoTextButton(text = "閉じる", onClick = onDismissRequest)
                    if (loginLauncher != null) {
                        HycoButton(
                            text = "ログインする",
                            onClick = {
                                onDismissRequest()
                                loginLauncher()
                            },
                        )
                    }
                }
            }
            return@HycoModalBottomSheet
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                // リアルタイムプレビュー
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF202020))
                    .padding(horizontal = 16.dp),
                contentAlignment = when (selectedPosition) {
                    PositionChoice.UE -> Alignment.TopCenter
                    PositionChoice.SHITA -> Alignment.BottomCenter
                    PositionChoice.NAKA -> Alignment.Center
                }
            ) {
                val isDarkColor = selectedColor == ColorChoice.BLACK
                val previewText = bodyTextState.value
                HycoText(
                    text = if (previewText.isBlank()) "（プレビュー）" else previewText,
                    color = selectedColor.color,
                    fontSize = when (selectedSize) {
                        SizeChoice.SMALL -> 12.sp
                        SizeChoice.MEDIUM -> 15.sp
                        SizeChoice.BIG -> 20.sp
                    },
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    style = androidx.compose.ui.text.TextStyle(
                        shadow = if (isDarkColor) androidx.compose.ui.graphics.Shadow(Color.White, blurRadius = 4f) else null
                    )
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 184トグル
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    HycoText("184（匿名）で投稿", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = HycoTheme.colors.onSurface)
                    HycoText("ユーザーIDを暗号化して送信します", fontSize = 12.sp, color = HycoTheme.colors.onSurfaceVariant)
                }
                HycoSwitch(
                    checked = is184,
                    onCheckedChange = { updateDraft(activeDraft.copy(is184 = it)) }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 位置セレクター
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HycoText("位置", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HycoTheme.colors.onSurfaceVariant, modifier = Modifier.width(36.dp))
                PositionChoice.values().forEach { pos ->
                    HycoFilterChip(
                        selected = selectedPosition == pos,
                        onClick = { updateDraft(activeDraft.copy(positionCommand = pos.command)) },
                        label = pos.label,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // サイズセレクター
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HycoText("サイズ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = HycoTheme.colors.onSurfaceVariant, modifier = Modifier.width(36.dp))
                SizeChoice.values().forEach { sz ->
                    HycoFilterChip(
                        selected = selectedSize == sz,
                        onClick = { updateDraft(activeDraft.copy(sizeCommand = sz.command)) },
                        label = sz.label,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // カラーパレット
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ColorChoice.values().forEach { col ->
                    val isSelected = selectedColor == col
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(col.color)
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) HycoTheme.colors.primary else Color.Gray.copy(alpha = 0.5f),
                                shape = CircleShape
                            )
                            .clickable { updateDraft(activeDraft.copy(colorCommand = col.command)) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            HycoIcon(
                                imageVector = HycoIcons.Check,
                                contentDescription = null,
                                tint = if (col == ColorChoice.WHITE || col == ColorChoice.YELLOW) Color.Black else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // コメント入力 & 送信ボタン（下部固定フッター）
            CommentInputBar(
                text = bodyTextState.value,
                isSubmitting = isSubmitting,
                onTextChange = { next ->
                    bodyTextState.value = next
                    updateDraft(activeDraft.copy(body = next))
                },
                onSend = handleSend
            )
        }
    }
}
