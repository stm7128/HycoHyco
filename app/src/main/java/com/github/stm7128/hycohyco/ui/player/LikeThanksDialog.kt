package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCustomDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 投稿者からの「いいね！お礼メッセージ」ダイアログ
 *
 * @param visible 表示状態
 * @param thanksMessage 投稿者が設定したお礼メッセージ
 * @param onDismissRequest ダイアログを閉じるコールバック
 * @param ownerName 投稿者名
 * @param onDismissFinished 閉鎖アニメーション完了コールバック
 */
@Composable
fun LikeThanksDialog(
    visible: Boolean,
    thanksMessage: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    ownerName: String = "",
    onDismissFinished: () -> Unit = {}
) {
    HycoCustomDialog(
        visible = visible,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        onDismissFinished = onDismissFinished
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val ownerAccent = HycoTheme.colors.ownerAccent
            // ハートアイコンバッジ
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ownerAccent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                HycoIcon(
                    imageVector = HycoIcons.Favorite,
                    contentDescription = "いいね",
                    tint = ownerAccent,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            HycoText(
                text = "いいね！しました",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = HycoTheme.colors.onSurface
            )

            if (ownerName.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                HycoText(
                    text = "$ownerName からのメッセージ",
                    fontSize = 12.sp,
                    color = HycoTheme.colors.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // お礼メッセージ本文カード
            HycoSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = HycoTheme.colors.background.copy(alpha = 0.6f)
            ) {
                HycoText(
                    text = thanksMessage,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = HycoTheme.colors.onSurface,
                    modifier = Modifier.padding(14.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                HycoTextButton(
                    text = "閉じる",
                    onClick = onDismissRequest
                )
            }
        }
    }
}
